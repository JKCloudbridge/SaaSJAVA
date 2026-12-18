import type { components } from "@/lib/api/generated/schema";

export type AuthorizationRequest = components["schemas"]["AuthorizationRequestView"];
export type ConsentScope = components["schemas"]["ConsentScopeView"];
export type AuthorisedApplication = components["schemas"]["AuthorisedApplicationView"];

/** Where the consent page lives; the server sends the browser here with the request it made. */
export const CONSENT_PATH = "/oauth/authorize";

/**
 * The address to come back to after signing in: the consent page with the one-time request identifier the server made.
 * The identifier is carried in the address because the sign-in flow returns to an address and nothing else; it is only
 * a handle to the server's own record (the page shows nothing from the address) and it works once, for minutes.
 */
export function consentContinuePath(request: string): string {
  return `${CONSENT_PATH}?request=${encodeURIComponent(request)}`;
}

/**
 * The request identifier of the address, or nothing when there is none worth asking the server about. A value that is
 * not a plausible handle (empty, or far longer than the server makes one) is not sent anywhere.
 */
export function requestOf(value: string | string[] | null | undefined): string | undefined {
  const text = Array.isArray(value) ? value[0] : value;
  return typeof text === "string" && text.length > 0 && text.length <= 128 ? text : undefined;
}

/**
 * Whether the screen marks scopes as new. It does so only when some scopes were agreed to before and some are new, so
 * a first question does not mark everything. The words and the flags are the server's; this only chooses when to show
 * a mark.
 */
export function marksNewScopes(scopes: readonly ConsentScope[]): boolean {
  return scopes.some((scope) => scope.added) && scopes.some((scope) => !scope.added);
}

/** When an authorisation was last used, for a person. Interface wording only. */
export function lastUsedWords(item: { lastUsedAt?: string }): string {
  return item.lastUsedAt ? new Date(item.lastUsedAt).toLocaleString() : "Never used";
}
