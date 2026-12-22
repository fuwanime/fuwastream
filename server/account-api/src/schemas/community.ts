import { z } from "zod";

/** Validated categories for community lists; kept as a Zod enum so the list can grow without a DB migration. */
export const COMMUNITY_CATEGORIES = [
  "action",
  "adventure",
  "comedy",
  "drama",
  "fantasy",
  "romance",
  "sci-fi",
  "slice_of_life",
  "sports",
  "mystery",
  "thriller",
  "horror",
  "music",
  "isekai",
  "other",
] as const;

export const LIST_MEDIA_TYPES = ["anime", "manga", "novel"] as const;
export const LIST_VISIBILITIES = ["private", "unlisted", "public"] as const;
export const LIST_SORTS = ["trending", "newest", "most_saved"] as const;
export const REPORT_REASONS = ["spam", "harassment", "inappropriate", "misleading", "copyright", "other"] as const;
export const REPORT_STATUSES = ["pending", "reviewed", "resolved", "dismissed"] as const;

export const COMMUNITY_LIMITS = {
  titleMin: 3,
  titleMax: 80,
  descriptionMax: 500,
  itemsMin: 1,
  itemsMax: 100,
  itemTitleMax: 200,
  canonicalKeyMax: 160,
  noteMax: 240,
  posterUrlMax: 500,
  sourceMax: 80,
  clientRefMax: 80,
  queryMax: 100,
  pageDefault: 20,
  pageMax: 50,
  reportNoteMax: 500,
} as const;

export type ListMediaType = (typeof LIST_MEDIA_TYPES)[number];
export type ListVisibility = (typeof LIST_VISIBILITIES)[number];
export type ListSort = (typeof LIST_SORTS)[number];
export type ReportReason = (typeof REPORT_REASONS)[number];
export type ReportStatus = (typeof REPORT_STATUSES)[number];

/** Poster URLs are rendered by other users and by the share page, so only absolute https URLs are accepted. */
const httpsUrl = z
  .string()
  .trim()
  .max(COMMUNITY_LIMITS.posterUrlMax)
  .refine((value) => {
    try {
      return new URL(value).protocol === "https:";
    } catch {
      return false;
    }
  }, { message: "posterUrl must be an https URL" });

export const communityItemSchema = z.object({
  mediaType: z.enum(LIST_MEDIA_TYPES),
  canonicalKey: z.string().trim().min(1).max(COMMUNITY_LIMITS.canonicalKeyMax),
  title: z.string().trim().min(1).max(COMMUNITY_LIMITS.itemTitleMax),
  sourceKey: z.string().trim().max(COMMUNITY_LIMITS.sourceMax).optional().nullable(),
  sourceId: z.string().trim().max(COMMUNITY_LIMITS.sourceMax).optional().nullable(),
  posterUrl: z.union([httpsUrl, z.literal(""), z.null()]).optional(),
  note: z.string().trim().max(COMMUNITY_LIMITS.noteMax).optional().nullable(),
});

export type CommunityItemInput = z.infer<typeof communityItemSchema>;

export const createListSchema = z.object({
  title: z.string().trim().min(COMMUNITY_LIMITS.titleMin).max(COMMUNITY_LIMITS.titleMax),
  description: z.string().trim().max(COMMUNITY_LIMITS.descriptionMax).optional().default(""),
  category: z.enum(COMMUNITY_CATEGORIES),
  visibility: z.enum(LIST_VISIBILITIES).optional().default("public"),
  clientRef: z.string().trim().min(1).max(COMMUNITY_LIMITS.clientRefMax).optional(),
  items: z.array(communityItemSchema).min(COMMUNITY_LIMITS.itemsMin).max(COMMUNITY_LIMITS.itemsMax),
});

export const updateListSchema = z.object({
  title: z.string().trim().min(COMMUNITY_LIMITS.titleMin).max(COMMUNITY_LIMITS.titleMax).optional(),
  description: z.string().trim().max(COMMUNITY_LIMITS.descriptionMax).optional(),
  category: z.enum(COMMUNITY_CATEGORIES).optional(),
  visibility: z.enum(LIST_VISIBILITIES).optional(),
  version: z.number().int().min(1).optional(),
});

export const replaceItemsSchema = z.object({
  items: z.array(communityItemSchema).min(COMMUNITY_LIMITS.itemsMin).max(COMMUNITY_LIMITS.itemsMax),
  version: z.number().int().min(1).optional(),
});

export const feedQuerySchema = z.object({
  sort: z.enum(LIST_SORTS).default("trending"),
  category: z.enum(COMMUNITY_CATEGORIES).optional(),
  mediaType: z.enum(LIST_MEDIA_TYPES).optional(),
  q: z.string().trim().min(1).max(COMMUNITY_LIMITS.queryMax).optional(),
  limit: z.coerce.number().int().min(1).max(COMMUNITY_LIMITS.pageMax).default(COMMUNITY_LIMITS.pageDefault),
  cursor: z.string().max(240).optional(),
});

export const pageQuerySchema = z.object({
  limit: z.coerce.number().int().min(1).max(COMMUNITY_LIMITS.pageMax).default(COMMUNITY_LIMITS.pageDefault),
  cursor: z.string().max(240).optional(),
});

export const reportSchema = z.object({
  reason: z.enum(REPORT_REASONS),
  note: z.string().trim().max(COMMUNITY_LIMITS.reportNoteMax).optional().nullable(),
});

export const adminReportsQuerySchema = z.object({
  status: z.enum(REPORT_STATUSES).optional(),
  limit: z.coerce.number().int().min(1).max(COMMUNITY_LIMITS.pageMax).default(COMMUNITY_LIMITS.pageDefault),
  cursor: z.string().max(240).optional(),
});

export const resolveReportSchema = z.object({
  status: z.enum(["resolved", "dismissed"]),
  resolutionNote: z.string().trim().max(COMMUNITY_LIMITS.reportNoteMax).optional().nullable(),
  hideList: z.boolean().optional(),
});

export const publicProfileUpdateSchema = z
  .object({
    bio: z.string().trim().max(200).optional(),
    isPublic: z.boolean().optional(),
    showFollowers: z.boolean().optional(),
    showActivity: z.boolean().optional(),
  })
  .refine(
    (value) =>
      value.bio !== undefined ||
      value.isPublic !== undefined ||
      value.showFollowers !== undefined ||
      value.showActivity !== undefined,
    { message: "Nothing to update" }
  );

export type PublicProfileUpdateInput = z.infer<typeof publicProfileUpdateSchema>;

export const communityFeedQuerySchema = z.object({
  scope: z.enum(["global", "following"]).default("global"),
  limit: z.coerce.number().int().min(1).max(COMMUNITY_LIMITS.pageMax).default(COMMUNITY_LIMITS.pageDefault),
  cursor: z.string().max(240).optional(),
});

/** Canonical keys are compared lower-cased/trimmed; the client sends `matchKey(title)` output. */
export function normalizeCanonicalKey(key: string): string {
  return key.trim().toLowerCase();
}

export interface NormalizedCommunityItem {
  mediaType: ListMediaType;
  canonicalKey: string;
  title: string;
  sourceKey: string | null;
  sourceId: string | null;
  posterUrl: string | null;
  note: string | null;
  position: number;
}

export type NormalizeItemsResult =
  | { ok: true; items: NormalizedCommunityItem[] }
  | { ok: false; error: "duplicate_item" };

/** Normalizes item fields, drops empty optionals, assigns positions by array order and rejects duplicate keys. */
export function normalizeCommunityItems(items: CommunityItemInput[]): NormalizeItemsResult {
  const seen = new Set<string>();
  const out: NormalizedCommunityItem[] = [];
  for (let index = 0; index < items.length; index++) {
    const item = items[index];
    const canonicalKey = normalizeCanonicalKey(item.canonicalKey);
    if (seen.has(canonicalKey)) return { ok: false, error: "duplicate_item" };
    seen.add(canonicalKey);
    out.push({
      mediaType: item.mediaType,
      canonicalKey,
      title: item.title.trim(),
      sourceKey: item.sourceKey?.trim() || null,
      sourceId: item.sourceId?.trim() || null,
      posterUrl: item.posterUrl?.trim() || null,
      note: item.note?.trim() || null,
      position: index,
    });
  }
  return { ok: true, items: out };
}
