import type { Metadata } from "next";
import { Suspense } from "react";
import { ApprovalProcessesPanel } from "@/components/setup/ApprovalProcessesPanel";

export const metadata: Metadata = {
  title: "Approval processes",
};

/** The approval processes: first the object is chosen, then its processes are listed (a row opens the builder). */
export default function ApprovalProcessesPage() {
  // The panel reads the query of the address, which needs a Suspense boundary on a statically built page.
  return (
    <Suspense fallback={null}>
      <ApprovalProcessesPanel />
    </Suspense>
  );
}
