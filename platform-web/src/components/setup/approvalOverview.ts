"use client";

import { useEffect, useState } from "react";
import { api } from "@/lib/api/client";
import type { components } from "@/lib/api/generated/schema";

export type ApprovalSection = components["schemas"]["ApprovalSectionView"];
export type ApprovalOverlap = components["schemas"]["ApprovalOverlapView"];

/**
 * The processes by application with their warnings (ADR-0336), as the API works them out. It only adds to what a screen
 * shows, so an answer that cannot be read leaves the screen as it is.
 *
 * @param changed anything that is new after a process was changed, so the warnings are asked for again
 */
export function useApprovalOverview(changed?: unknown): ApprovalSection[] {
  const [sections, setSections] = useState<ApprovalSection[]>([]);
  useEffect(() => {
    let live = true;
    void (async () => {
      try {
        const { data } = await api.GET("/api/v1/metadata/approvals/overview");
        if (live) {
          setSections(data?.data?.sections ?? []);
        }
      } catch {
        // The screen works without the overview.
      }
    })();
    return () => {
      live = false;
    };
  }, [changed]);
  return sections;
}

/** The warnings of one process. */
export function overlapsOf(sections: readonly ApprovalSection[], object: string, process: string): ApprovalOverlap[] {
  return (
    sections.flatMap((section) => section.processes).find((one) => one.objectApiName === object && one.apiName === process)
      ?.overlaps ?? []
  );
}
