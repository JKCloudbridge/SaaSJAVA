import { overlapText } from "@/lib/approvals/words";
import type { ApprovalOverlap } from "./approvalOverview";

/** The warnings about processes that can fit the same record. Nothing is said when there is none: that is no promise. */
export function OverlapWarnings({ overlaps }: { overlaps: readonly ApprovalOverlap[] }) {
  return (
    <>
      {overlaps.map((overlap) => (
        <p key={overlap.label} className="hint" role="note" data-testid="approval-overlap">
          {overlapText(overlap.label, overlap.certain)}
        </p>
      ))}
    </>
  );
}
