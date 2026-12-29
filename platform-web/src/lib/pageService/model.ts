import type { components } from "@/lib/api/generated/schema";

export type PageService = components["schemas"]["PageServiceView"];
export type PageServiceCatalogue = components["schemas"]["PageServiceCatalogue"];
export type PageServicePage = components["schemas"]["PageServicePageView"];

/**
 * The values of a state that the screen must tell apart to offer a button that fits (Switch on or Switch off). They are
 * the API's own words for its state, not a list of anything the browser decides: the sentences, the bounds, the words
 * about what the organization needs and the custom pages all come from the API's catalogue and answers.
 */
const SWITCHED_OFF = "DISABLED";
const FAILING = "FAILING";

/** Whether the service is switched off (new, changed, or switched off by an administrator). */
export function isSwitchedOff(service: Pick<PageService, "state">): boolean {
  return service.state === SWITCHED_OFF;
}

/** Whether the latest calls failed while it is still on. */
export function isFailing(service: Pick<PageService, "state">): boolean {
  return service.state === FAILING;
}

/** Which custom pages may use the service, for a person: the sentence for every page, else the names the API listed. */
export function pagesWords(service: Pick<PageService, "allPages" | "pages">): string {
  if (service.allPages) {
    return "All custom pages, those made later too";
  }
  return service.pages.length === 0 ? "No custom page" : service.pages.map((page) => page.label).join(", ");
}

/** The API names of the pages that are ticked, for the request, in the order the catalogue lists them. */
export function chosenPages(pages: readonly PageServicePage[], ticked: ReadonlySet<string>): string[] {
  return pages.filter((page) => ticked.has(page.apiName)).map((page) => page.apiName);
}
