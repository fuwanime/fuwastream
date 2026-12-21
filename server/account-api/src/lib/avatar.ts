/** Max decoded avatar size accepted by POST /api/v1/profile/avatar. */
export const MAX_AVATAR_BYTES = 400 * 1024;

export const ALLOWED_AVATAR_TYPES = ["image/jpeg", "image/png", "image/webp"] as const;
export type AvatarType = (typeof ALLOWED_AVATAR_TYPES)[number];

const BASE64_RE = /^[A-Za-z0-9+/]+={0,2}$/;

/** Public path for a user's avatar, cache-busted by its last update time; null when none is stored. */
export function avatarPath(userId: string, updatedAt: Date | null): string | null {
  if (!updatedAt) return null;
  return `/api/v1/avatars/${userId}?v=${updatedAt.getTime()}`;
}

function matchesMagic(type: AvatarType, buf: Buffer): boolean {
  switch (type) {
    case "image/jpeg":
      return buf.length >= 3 && buf[0] === 0xff && buf[1] === 0xd8 && buf[2] === 0xff;
    case "image/png":
      return (
        buf.length >= 8 &&
        buf[0] === 0x89 &&
        buf[1] === 0x50 &&
        buf[2] === 0x4e &&
        buf[3] === 0x47 &&
        buf[4] === 0x0d &&
        buf[5] === 0x0a &&
        buf[6] === 0x1a &&
        buf[7] === 0x0a
      );
    case "image/webp":
      return buf.length >= 12 && buf.toString("ascii", 0, 4) === "RIFF" && buf.toString("ascii", 8, 12) === "WEBP";
  }
}

export type DecodeAvatarResult =
  | { ok: true; contentType: AvatarType; bytes: Buffer }
  | { ok: false; error: "unsupported_type" | "invalid_base64" | "too_small" | "too_large" | "mime_mismatch" };

/** Validates a base64 avatar upload: allowed mime, real base64, size bounds and magic bytes matching the mime. */
export function decodeAvatar(mime: string, data: string): DecodeAvatarResult {
  if (!(ALLOWED_AVATAR_TYPES as readonly string[]).includes(mime)) return { ok: false, error: "unsupported_type" };
  const type = mime as AvatarType;
  const clean = data.trim();
  if (clean.length === 0 || clean.length % 4 !== 0 || !BASE64_RE.test(clean)) return { ok: false, error: "invalid_base64" };
  const bytes = Buffer.from(clean, "base64");
  if (bytes.length < 64) return { ok: false, error: "too_small" };
  if (bytes.length > MAX_AVATAR_BYTES) return { ok: false, error: "too_large" };
  if (!matchesMagic(type, bytes)) return { ok: false, error: "mime_mismatch" };
  return { ok: true, contentType: type, bytes };
}
