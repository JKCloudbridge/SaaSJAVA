import type { components } from "@/lib/api/generated/schema";

/**
 * The shapes the dashboard endpoints speak (R3, ADR-0316), and the few words of the closed shape of a saved dashboard
 * that the screen has to write: the two kinds of tile, the two styles of a text, and the two kinds of filter the server
 * describes. They are the shape of the saved description, not a list of what the server offers: which filters a
 * dashboard may have, their names, their values and every reason come from the server's answers. This is the only file of
 * the dashboard screens that holds these words (a scan test keeps it so).
 */
export type DashboardTile = components["schemas"]["ReportDashboardTile"];
export type DashboardTileView = components["schemas"]["ReportDashboardTileView"];
export type DashboardOpenView = components["schemas"]["ReportDashboardOpenView"];
export type DashboardListView = components["schemas"]["ReportDashboardListView"];
export type DashboardBody = components["schemas"]["ReportDashboardBody"];
export type DashboardRequest = components["schemas"]["ReportDashboardRequest"];
export type DashboardFilterStart = components["schemas"]["ReportDashboardFilter"];
export type DashboardFiltersView = components["schemas"]["ReportDashboardFiltersView"];
export type DashboardFilterView = components["schemas"]["ReportDashboardFilterView"];
/** Which dashboard is the Home page of an application, and whether the person may choose it (R4 follow-up, ADR-0318). */
export type DashboardHome = components["schemas"]["ReportDashboardHomeView"];

export const REPORT_TILE = "REPORT";
export const TEXT_TILE = "TEXT";
export const HEADING_STYLE = "HEADING";
export const NOTE_STYLE = "NOTE";
/** A filter that picks values from a list the server gives, and one that picks a first and a last month. */
export const CHOICE_FILTER = "CHOICE";
export const RANGE_FILTER = "MONTH_RANGE";
/** A filter that picks one value from a list the server gives, or none (R4): a period of days, a location, a department. */
export const PICK_FILTER = "PICK";
/** The unavailable state of a tile the person may mend but not read. */
export const UNAVAILABLE_STATE = "UNAVAILABLE";

/** The columns of the page a filter may take, and the width it has when none was chosen. */
export const FILTER_COLUMNS = 12;
export const FILTER_DEFAULT_SPAN = 3;

/** The size a new tile starts with (columns, rows); the server judges the result. */
export const REPORT_TILE_SIZE = { w: 6, h: 4 } as const;
export const HEADING_SIZE = { w: 12, h: 1 } as const;
export const NOTE_SIZE = { w: 12, h: 1 } as const;

/** The keys of the choice filters the server describes: the plants, and the documents whose fill-ins count (R4). */
export const PLANT_FILTER = "PLANT";
export const FORM_FILTER = "FORM";
