import type { components } from "@/lib/api/generated/schema";

export type ConnectedApp = components["schemas"]["ConnectedAppView"];
export type ConnectedAppDetail = components["schemas"]["ConnectedAppDetail"];
export type ConnectedAppCatalogue = components["schemas"]["ConnectedAppCatalogue"];
export type ClientSecret = components["schemas"]["ClientSecretView"];

/**
 * The two values of a state the screens must tell apart to offer Switch off or Switch on, and to end only a secret that
 * still works. They are the API's own words for its state, not a list of anything the browser decides.
 */
const SWITCHED_OFF = "DISABLED";
const SECRET_ENDED = "ENDED";

/**
 * The one reason of a stopped application that has guidance of its own in the catalogue (the member it acts as is no
 * longer active). The words of the guidance are the API's (`stoppedNote`); this only says whether to offer them.
 */
const MEMBER_STOPPED = "member_not_active";

/**
 * The two kinds of connected application, as the API names them (Sprint 31A): the organization's own software, which acts as
 * the member who registered it, and software made by someone else, which acts as each person who agrees to it. They are
 * the API's own values for its kind, not a list of anything the browser decides.
 */
export const KIND_MACHINE = "MACHINE";
export const KIND_USER_APP = "USER_APP";

/** Whether the application acts for the people who agree to it, and so has addresses and a count of people. */
export function isUserApp(app: Pick<ConnectedApp, "kind">): boolean {
  return app.kind === KIND_USER_APP;
}

/** Whom an application acts as, for a person: the member of a machine application, or the people who agree. */
export function actsAsWords(app: Pick<ConnectedApp, "kind" | "actsAs" | "actsAsYou">): string {
  if (isUserApp(app)) {
    return "Each person who agrees to it";
  }
  if (!app.actsAs) {
    return "A member who left";
  }
  return app.actsAsYou ? `${app.actsAs} (you)` : app.actsAs;
}

/** How many people have authorised an application: a count, never which people. */
export function authorisedWords(app: Pick<ConnectedApp, "authorisedBy">): string {
  const count = app.authorisedBy ?? 0;
  return count === 1 ? "1 person" : `${count} people`;
}

/** The addresses typed in a form (one or more per line, or separated by commas or spaces); an empty box means none. */
export function parseAddresses(text: string): string[] {
  const addresses = text
    .split(/[\s,;]+/)
    .map((address) => address.trim())
    .filter((address) => address.length > 0);
  return Array.from(new Set(addresses));
}

/** Addresses for the box of a form. */
export function addressesText(addresses: readonly string[] | undefined): string {
  return (addresses ?? []).join("\n");
}

/** Whether the administrator switched the application off. */
export function isSwitchedOff(app: Pick<ConnectedApp, "state">): boolean {
  return app.state === SWITCHED_OFF;
}

/** Whether the application stopped because the member it acts as can no longer act. */
export function stoppedForMember(app: Pick<ConnectedApp, "stoppedReason">): boolean {
  return app.stoppedReason === MEMBER_STOPPED;
}

/** Whether a secret has ended and so offers nothing more to do. */
export function secretEnded(secret: Pick<ClientSecret, "state">): boolean {
  return secret.state === SECRET_ENDED;
}

/** A state as the API sent it, for a person: "ACTIVE" is shown as "Active". */
export function stateWords(state: string): string {
  return state.charAt(0).toUpperCase() + state.slice(1).toLowerCase();
}

/** When an application was last used, for a person. Interface wording only. */
export function lastUsedWords(item: { lastUsedAt?: string }): string {
  return item.lastUsedAt ? new Date(item.lastUsedAt).toLocaleString() : "Never used";
}

/** The objects an application is limited to, or the sentence that says it is not. */
export function objectsWords(app: Pick<ConnectedApp, "objects">): string {
  return app.objects && app.objects.length > 0 ? app.objects.join(", ") : "Every object its member may reach";
}

/** The objects typed in a form (one or more per line, or separated by commas); an empty box means no list. */
export function parseObjects(text: string): string[] | undefined {
  const names = text
    .split(/[\s,;]+/)
    .map((name) => name.trim())
    .filter((name) => name.length > 0);
  return names.length === 0 ? undefined : Array.from(new Set(names));
}

/** Objects for the box of a form. */
export function objectsText(objects: readonly string[] | undefined): string {
  return (objects ?? []).join("\n");
}
