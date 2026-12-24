import type { Metadata } from "next";
import { Suspense } from "react";
import { DashboardsPage } from "@/components/dashboards/DashboardsPage";

export const metadata: Metadata = { title: "Dashboards" };

/** Where a person opens, builds, shares and copies dashboards of saved reports (R3). Everything is kept in the address. */
export default function Page() {
  return (
    <Suspense fallback={null}>
      <DashboardsPage />
    </Suspense>
  );
}
