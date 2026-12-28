"use client";

import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useCallback, useMemo, useState } from "react";
import { PageFrame } from "@/components/ui/lists/PageFrame";
import { useApplications } from "@/lib/applications/ApplicationsProvider";
import type { DatasetRef } from "@/lib/reports/builderState";
import { addressOf, routeOf } from "@/lib/reports/reportsAddress";
import { useOffers } from "@/lib/session/SessionProvider";
import { useFullScreen } from "@/lib/shell/fullScreen";
import { NewReportDialog } from "./NewReportDialog";
import { ReportBuilder } from "./ReportBuilder";
import { ReportList } from "./ReportList";

/**
 * Reports (R2, B1, B2): the one generic page where a person looks at, builds and opens reports. The application is chosen
 * first, from the person's own applications, then the reports of that application are a list in the page. A row opens a
 * report; New report (only for a person the API's list of abilities lets build) asks what it is built on and opens the
 * builder. The builder takes the whole window (no header, strip, side rail, title or application choice): its "Reports" link
 * is the way back to the list. Where the person is lives in the address (`?application=`, `?report=<id>`,
 * `?new=<kind>:<what>`), so a reload, a link and the browser's Back button go to the right place. The page names no
 * application and no object: it draws what the API answers.
 */
export function ReportsPage() {
  const router = useRouter();
  const pathname = usePathname();
  const params = useSearchParams();
  const { state } = useApplications();
  const canBuild = useOffers("reports.build");
  const applications = state.applications;
  const application = params.get("application") ?? applications[0]?.apiName ?? "";
  const route = useMemo(() => routeOf(new URLSearchParams(params.toString())), [params]);
  const [asking, setAsking] = useState(false);
  const building = Boolean(application) && route.page !== "list";
  useFullScreen(building);

  const go = useCallback((address: string, replace = false) => {
    const target = `${pathname}${address}`;
    return replace ? router.replace(target) : router.push(target);
  }, [pathname, router]);

  const opened = useCallback(
    (id: string | undefined) => go(addressOf(application, id ? { page: "open", id } : { page: "list" }), true),
    [application, go],
  );
  const built = useCallback(
    (dataset: DatasetRef) => go(addressOf(application, { page: "new", dataset }), true),
    [application, go],
  );
  const back = useCallback(() => go(addressOf(application, { page: "list" })), [application, go]);

  if (building) {
    return (
      <div className="reports-builder-page" data-testid="reports-page">
        <ReportBuilder
          key={application}
          application={application}
          reportId={route.page === "open" ? route.id : undefined}
          newOn={route.page === "new" ? route.dataset : undefined}
          onOpened={opened}
          onDataset={built}
          onBack={back}
        />
      </div>
    );
  }

  return (
    <PageFrame title="Reports" testId="reports-page">
      <label className="field report-application">
        Application
        <select value={application} disabled={applications.length === 0} onChange={(event) => go(addressOf(event.target.value, { page: "list" }))}>
          {applications.map((one) => (
            <option key={one.apiName} value={one.apiName}>
              {one.label}
            </option>
          ))}
        </select>
      </label>
      {!application ? (
        <p className="hint" role="status">
          {state.status === "loading" || state.status === "idle" ? "Loading your applications…" : "No application is available to build a report on."}
        </p>
      ) : (
        <>
          <ReportList
            key={application}
            application={application}
            canBuild={canBuild}
            onOpen={(report) => go(addressOf(application, { page: "open", id: report.id ?? "" }))}
            onNew={() => setAsking(true)}
          />
          {asking ? (
            <NewReportDialog
              application={application}
              onClose={() => setAsking(false)}
              onNext={(dataset) => {
                setAsking(false);
                go(addressOf(application, { page: "new", dataset }));
              }}
            />
          ) : null}
        </>
      )}
    </PageFrame>
  );
}
