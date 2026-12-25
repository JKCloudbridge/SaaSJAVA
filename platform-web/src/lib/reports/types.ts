import type { components } from "@/lib/api/generated/schema";

/** The shapes the report endpoints speak, named once for the screens (the generated client is never edited by hand). */
export type ReportChartDescription = components["schemas"]["ReportDefinitionChart"];
export type ReportDefinitionBody = components["schemas"]["ReportDefinitionBody"];
export type ReportDefinitionView = components["schemas"]["ReportDefinitionView"];
export type ReportDefinitionRequest = components["schemas"]["ReportDefinitionRequest"];
export type ReportResult = components["schemas"]["ReportResultView"];
export type ReportColumn = components["schemas"]["DatasetColumnView"];
export type ReportFilters = components["schemas"]["ReportFilters"];
export type ReportChartKind = components["schemas"]["ReportChartKindView"];
export type ReportChartKinds = components["schemas"]["ReportChartKindsView"];
export type ReportDatasetEntry = components["schemas"]["ReportDatasetEntryView"];
export type TemplateDataset = components["schemas"]["ReportDatasetView"];
export type ObjectDataset = components["schemas"]["ObjectReportDatasetView"];
export type ObjectField = components["schemas"]["ObjectReportFieldView"];
export type ApprovalDataset = components["schemas"]["ApprovalReportDatasetView"];
export type SystemDataset = components["schemas"]["SystemReportDatasetView"];
export type SystemTable = components["schemas"]["SystemReportTableView"];
export type ReportNarrowing = components["schemas"]["ReportNarrowing"];
export type ReportNarrowed = components["schemas"]["ReportNarrowed"];
export type QueryFilterNode = components["schemas"]["QueryFilterNode"];

/** The table a report gives: the columns as the server names them and the rows as the digits the server sent. */
export interface ReportTable {
  columns: readonly ReportColumn[];
  rows: readonly (readonly (string | null)[])[];
}

/** The kinds of dataset a saved report can stand on; a system one is a table the platform works out itself. */
export type DatasetKind = "TEMPLATE" | "OBJECT" | "APPROVAL" | "SYSTEM";
