"use client";

import { useEffect, useMemo, useState } from "react";
import { ActionMenu } from "@/components/ui/ActionMenu";
import { ListPage } from "@/components/ui/lists/ListPage";
import { Tag } from "@/components/ui/lists/Tag";
import { allReports, datasetRegistry, removeReport, templatesOf } from "@/lib/reports/reportApi";
import type { ReportDefinitionView } from "@/lib/reports/types";
import { KIND_WORDS } from "./DatasetPicker";

/** When a report was last changed, in the reader's own clock; nothing when the API did not say. */
function changed(report: ReportDefinitionView): string {
  if (!report.updatedAt) {
    return "";
  }
  const at = new Date(report.updatedAt);
  return Number.isNaN(at.getTime()) ? "" : at.toLocaleString();
}

/**
 * The reports the person may open in one application, as a list in the page (B1): what each stands on, whether it is theirs
 * or shared, when it was last changed and a tag when it can no longer be drawn. A row opens the report; a removal asks first
 * and the server decides whether the person may. A report the person may not read is not listed (the server leaves it out),
 * and nothing here grants anything. New report is drawn only when the caller says the person may build.
 */
export function ReportList({
  application,
  canBuild,
  onOpen,
  onNew,
}: {
  application: string;
  canBuild: boolean;
  onOpen: (report: ReportDefinitionView) => void;
  onNew: () => void;
}) {
  const [reports, setReports] = useState<ReportDefinitionView[] | undefined>();
  const [more, setMore] = useState(false);
  const [failure, setFailure] = useState<string | undefined>();
  const [asking, setAsking] = useState<string | undefined>();
  const [names, setNames] = useState<Record<string, string>>({});

  useEffect(() => {
    let current = true;
    void (async () => {
      const [list, registry, templates] = await Promise.all([allReports(application), datasetRegistry(application), templatesOf(application)]);
      if (!current) {
        return;
      }
      if (list.ok) {
        setReports(list.data.reports);
        setMore(list.data.more);
      } else {
        setFailure(list.failure.message);
      }
      // The names the API gives for what a report stands on; a name that could not be read leaves the identifier as it is.
      const found: Record<string, string> = {};
      if (registry.ok) {
        registry.data.data.forEach((entry) => {
          if (entry.id) {
            found[`${entry.kind}:${entry.id}`] = entry.label ?? entry.id;
          }
        });
      }
      if (templates.ok) {
        templates.data.data.rows.forEach((row) => {
          found[`TEMPLATE:${row.id}`] = [row.number, row.name].filter(Boolean).join(" ") || row.id;
        });
      }
      setNames(found);
    })();
    return () => {
      current = false;
    };
  }, [application]);

  const builtOn = useMemo(
    () => (report: ReportDefinitionView) => {
      const kind = report.definition?.dataset?.kind ?? "TEMPLATE";
      const what = kind === "TEMPLATE" ? report.templateId : report.definition?.dataset?.object;
      const name = what ? (names[`${kind}:${what}`] ?? names[`OBJECT:${what}`] ?? what) : "";
      return [KIND_WORDS[kind] ?? "A dataset", name].filter(Boolean).join(": ");
    },
    [names],
  );

  async function remove(report: ReportDefinitionView) {
    const outcome = await removeReport(application, report.id ?? "", report.version ?? 0);
    setAsking(undefined);
    if (!outcome.ok) {
      setFailure(outcome.failure.message);
      return;
    }
    setFailure(undefined);
    setReports((list) => list?.filter((one) => one.id !== report.id));
  }

  return (
    <ListPage<ReportDefinitionView>
      title="Reports"
      embedded
      items={reports}
      failure={failure}
      rowKey={(report) => report.id ?? ""}
      primaryHeader="Name"
      primary={(report) => report.name ?? ""}
      sortPrimary
      onOpen={onOpen}
      searchText={(report) => `${report.name ?? ""} ${builtOn(report)}`}
      searchLabel="Search reports"
      onNew={canBuild ? onNew : undefined}
      newLabel="New report"
      emptyText="There are no reports yet."
      testId="report-list"
      rowTestId="report-row"
      columns={[
        { key: "builtOn", header: "Built on", cell: builtOn, sort: builtOn },
        {
          key: "scope",
          header: "Shared with",
          cell: (report) => (report.scope === "SHARED" ? "Everyone who may read it" : "Only you"),
          sort: (report) => (report.scope === "SHARED" ? 1 : 0),
        },
        { key: "changed", header: "Changed", kind: "muted", cell: changed, sort: (report) => report.updatedAt ?? "" },
        {
          key: "status",
          header: "Status",
          kind: "tag",
          cell: (report) => (report.status === "BROKEN" ? <Tag tone="error">Cannot be drawn</Tag> : null),
        },
        {
          key: "actions",
          header: "Actions",
          kind: "actions",
          cell: (report) =>
            !canBuild ? null : asking === report.id ? (
              <span className="inline-confirm" role="group" aria-label={`Remove ${report.name}?`}>
                Remove it for good?
                <button type="button" className="button button-danger" onClick={() => void remove(report)}>
                  Yes, remove
                </button>
                <button type="button" className="link-button" onClick={() => setAsking(undefined)}>
                  Keep it
                </button>
              </span>
            ) : (
              <ActionMenu label={`Actions for ${report.name}`} items={[{ label: "Remove", danger: true, onSelect: () => setAsking(report.id) }]} />
            ),
        },
      ]}
      below={more ? <p className="hint">Only the first reports are listed. Remove one you no longer need to see the others.</p> : null}
    />
  );
}
