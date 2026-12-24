"use client";

import { useEffect, useMemo, useState } from "react";
import { collectPages, incompleteNote, readReport, runPage } from "@/lib/reports/reportApi";
import type { ReportDefinitionView } from "@/lib/reports/types";
import { useCollected } from "@/lib/reports/useCollected";
import { ReportChart } from "./ReportChart";

/**
 * "Run this saved report and draw it" (R2): the one call a dashboard places (R3). It reads the report, asks the server to
 * run it for the person who is looking, follows the pages up to the drawing bound and draws the chart the report keeps.
 * A report that no longer passes the server's checks shows its reasons and is never run. The numbers are the
 * viewer's own: the same report gives another person their numbers.
 *
 * @param application the application the report belongs to
 * @param reportId the saved report
 * @param titles the words for the columns, when the caller has them (a title a person typed in the report wins)
 */
export function SavedReportChart({
  application,
  reportId,
  titles,
  testId = "saved-report",
}: {
  application: string;
  reportId: string;
  titles?: Record<string, string>;
  testId?: string;
}) {
  const [report, setReport] = useState<ReportDefinitionView | undefined>();
  const [failure, setFailure] = useState<string | undefined>();

  useEffect(() => {
    let current = true;
    void readReport(application, reportId).then((outcome) => {
      if (!current) {
        return;
      }
      if (outcome.ok) {
        setReport(outcome.data.data);
        setFailure(undefined);
      } else {
        setFailure(outcome.failure.message);
      }
    });
    return () => {
      current = false;
    };
  }, [application, reportId]);

  const runnable = report !== undefined && report.status !== "BROKEN";
  const run = useCollected(
    runnable ? () => collectPages((cursor) => runPage(application, reportId, cursor)) : null,
    `${application}:${reportId}:${report?.version ?? ""}:${runnable}`,
  );
  const words = useMemo(() => {
    const own: Record<string, string> = {};
    (report?.definition?.measures ?? []).forEach((measure, at) => {
      if (measure.title) {
        own[`m${at}`] = measure.title;
      }
    });
    return { ...titles, ...own };
  }, [report, titles]);

  if (failure) {
    return (
      <p role="alert" className="form-message" data-testid={`${testId}-failure`}>
        {failure}
      </p>
    );
  }
  if (report && !runnable) {
    return (
      <div className="stack" data-testid={`${testId}-broken`}>
        <p role="alert" className="form-message">
          This report cannot be drawn now. {report.problems?.map((problem) => problem.words).join(" ")}
        </p>
      </div>
    );
  }
  if (run.failure) {
    return (
      <p role="alert" className="form-message" data-testid={`${testId}-failure`}>
        {run.failure.message}
      </p>
    );
  }
  const collected = run.collected;
  const note = collected ? incompleteNote(collected) : null;
  return (
    <ReportChart
      chart={report?.definition?.chart}
      table={collected?.table ?? { columns: [], rows: [] }}
      titles={words}
      notes={note ? [note] : []}
      missing={collected?.missing}
      loading={!collected && run.loading}
      testId={testId}
    />
  );
}
