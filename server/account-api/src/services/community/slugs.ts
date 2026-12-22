import crypto from "node:crypto";

const SLUG_MAX_BASE = 48;

/** Lowercase ASCII slug base for a list title (accents stripped, non-alphanumerics collapsed to `-`). */
export function slugifyTitle(title: string): string {
  const base = title
    .normalize("NFKD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "")
    .slice(0, SLUG_MAX_BASE)
    .replace(/-+$/g, "");
  return base || "list";
}

/** Random 4-char base36 suffix that keeps slugs unique without leaking the row count. */
export function randomSlugSuffix(): string {
  return crypto.randomInt(0, 36 ** 4).toString(36).padStart(4, "0");
}

/** Stable public slug: readable title base plus a random suffix; never changes after creation. */
export function generateSlug(title: string, suffix: string = randomSlugSuffix()): string {
  return `${slugifyTitle(title)}-${suffix}`;
}
