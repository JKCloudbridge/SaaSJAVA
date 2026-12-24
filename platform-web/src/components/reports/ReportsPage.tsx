"use client";

import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useCallback } from "react";
import { PageFrame } from "@/components/ui/lists/PageFrame";
import { useApplications } from "@/lib/applications/ApplicationsProvider";
import { ReportBuilder } from "./ReportBuilder";

/**
 * Reports (R2): the one generic page where a person builds, saves and opens reports. The application is chosen from the
 * person's own applications and kept in the address, with the report that is open, so a report can be linked to. Open to
 * everyone who may read; saving is offered by the builder only to those the API's list of abilities allows. The page
 * names no application and no object: it draws what the API answers.
 */
export function ReportsPage() {
  const router = useRouter();
  const pathname = usePathname();
  const params = useSearchParams();
  const { state } = useApplications();
  const applications = state.applications;
  const application = params.get("application") ?? applications[0]?.apiName ?? "";
  const report = params.get("report") ?? undefined;

  const follow = useCallback(
    (id: string | undefined) => {
      const next = new URLSearchParams(params.toString());
      if (application) {
        next.set("application", application);
      }
      if (id) {
        next.set("report", id);
      } else {
        next.delete("report");
      }
      router.replace(`${pathname}?${next.toString()}`);
    },
    [application, params, pathname, router],
  );

  return (
    <PageFrame title="Reports" testId="reports-page">
      {applications.length > 1 ? (
        <label className="field report-application">
          Application
          <select
            value={application}
            onChange={(event) => router.push(`${pathname}?application=${encodeURIComponent(event.target.value)}`)}
          >
            {applications.map((one) => (
              <option key={one.apiName} value={one.apiName}>
                {one.label}
              </option>
            ))}
          </select>
        </label>
      ) : null}
      {application ? (
        <ReportBuilder key={application} application={application} reportId={report} onOpened={follow} />
      ) : (
        <p className="hint" role="status">
          {state.status === "loading" || state.status === "idle" ? "Loading your applications…" : "No application is available to build a report on."}
        </p>
      )}
    </PageFrame>
  );
}
