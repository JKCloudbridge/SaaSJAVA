"use client";

import { HomeDashboard } from "@/components/dashboards/HomeDashboard";
import { ApplicationOverview } from "@/components/apps/ApplicationOverview";
import { useApplication, useApplicationLabel } from "./application";

/**
 * The Home page of an application of the kind: the dashboard an administrator chose, or the one the solution file flags
 * as Home (R4, ADR-0318); when there is none, the generic overview of the application's tabs. The hand-coded Quality
 * and plant pages that stood here were removed once the shipped dashboards were proved equal to them. No application is
 * named here.
 */
export function HomePage() {
  const application = useApplication();
  const label = useApplicationLabel(application);
  return (
    <HomeDashboard
      application={application}
      heading={label}
      fallback={<ApplicationOverview applicationApiName={application} />}
    />
  );
}
