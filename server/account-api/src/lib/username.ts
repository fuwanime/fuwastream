/** Username rules shared by the auth routes; must stay in sync with the register schema. */
export const USERNAME_COOLDOWN_DAYS = 7;
export const USERNAME_COOLDOWN_MS = USERNAME_COOLDOWN_DAYS * 86_400_000;

/** Epoch ms when a user who last renamed at [changedAt] may rename again, or null if never renamed. */
export function usernameNextChangeAt(changedAt: Date | null): number | null {
  return changedAt ? changedAt.getTime() + USERNAME_COOLDOWN_MS : null;
}
