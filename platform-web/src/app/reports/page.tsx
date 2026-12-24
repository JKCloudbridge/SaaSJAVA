import type { Metadata } from "next";
import { Suspense } from "react";
import { ReportsPage } from "@/components/reports/ReportsPage";

export const metadata: Metadata = { title: "Reports" };

/** Where a person builds, saves and opens reports (R2). The application and the open report are kept in the address. */
export default function Page() {
  return (
    <Suspense fallback={null}>
      <ReportsPage />
    </Suspense>
  );
}
