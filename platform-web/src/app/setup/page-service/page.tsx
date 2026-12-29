import type { Metadata } from "next";
import { Suspense } from "react";
import { PageServicePanel } from "@/components/setup/PageServicePanel";

export const metadata: Metadata = { title: "Page service" };

/** The organization's page service: the one address its custom pages call through the platform (CP1). */
export default function PageServicePage() {
  return (
    <Suspense fallback={null}>
      <PageServicePanel />
    </Suspense>
  );
}
