"use client";

import Link from "next/link";
import { useState } from "react";
import { Tag } from "@/components/ui/lists/Tag";
import { useOffers } from "@/lib/session/SessionProvider";
import { useApprovalOverview, type ApprovalSection } from "./approvalOverview";
import { OverlapWarnings } from "./OverlapWarnings";

/** Which sections the person closed, remembered in this browser. */
const CLOSED_KEY = "approval-sections-closed";

function readClosed(): string[] {
  try {
    const stored: unknown = JSON.parse(window.localStorage.getItem(CLOSED_KEY) ?? "[]");
    return Array.isArray(stored) ? stored.filter((one): one is string => typeof one === "string") : [];
  } catch {
    return [];
  }
}

const builderHref = (object: string, process: string) =>
  `/setup/approvals/${encodeURIComponent(object)}/${encodeURIComponent(process)}`;

const newHref = (object: string, criteria: string | null | undefined) =>
  `${builderHref(object, "new")}${criteria ? `?criteria=${encodeURIComponent(criteria)}` : ""}`;

/**
 * The approval processes in one section for each application (ADR-0336): which section a process stands in, the order of
 * the sections and the warnings are the API's. A section opens and closes, and the search box filters by name.
 */
export function ApprovalSections() {
  const sections = useApprovalOverview();
  const [closed, setClosed] = useState<string[]>(() => (typeof window === "undefined" ? [] : readClosed()));
  const [text, setText] = useState("");
  const offersManage = useOffers("approvals.manage");

  if (sections.length === 0) {
    return null;
  }
  const wanted = text.trim().toLowerCase();
  const matching = (section: ApprovalSection) =>
    section.processes.filter((one) => wanted === "" || one.label.toLowerCase().includes(wanted));
  const shown = sections.filter((section) => matching(section).length > 0);

  function toggle(key: string) {
    setClosed((now) => {
      const next = now.includes(key) ? now.filter((one) => one !== key) : [...now, key];
      window.localStorage.setItem(CLOSED_KEY, JSON.stringify(next));
      return next;
    });
  }

  return (
    <div className="stack" data-testid="approval-sections">
      <h2>By application</h2>
      <div className="field">
        <label htmlFor="approval-section-search">Search by name</label>
        <input id="approval-section-search" type="search" value={text} onChange={(event) => setText(event.target.value)} />
      </div>
      {shown.length === 0 ? <p className="hint">No process has this name.</p> : null}
      {shown.map((section) => {
        const open = !closed.includes(section.key);
        return (
          <section key={section.key} className="card stack" aria-label={section.label} data-testid="approval-section">
            <h3>
              <button type="button" className="link-button" aria-expanded={open} onClick={() => toggle(section.key)}>
                {section.label} ({section.processes.length})
              </button>
            </h3>
            {open ? (
              <>
                <table className="table">
                  <thead>
                    <tr>
                      <th>Process</th>
                      <th>Object</th>
                      <th>Entry criteria</th>
                      <th>Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {matching(section).map((one) => (
                      <tr key={`${one.objectApiName}.${one.apiName}`}>
                        <td>
                          <Link href={builderHref(one.objectApiName, one.apiName)}>{one.label}</Link>
                          <OverlapWarnings overlaps={one.overlaps} />
                        </td>
                        <td>{one.objectLabel}</td>
                        <td>{one.criteria ? <code>{one.criteria}</code> : "Any record"}</td>
                        <td>
                          <Tag tone={one.active ? "ok" : "quiet"}>{one.active ? "On" : "Off"}</Tag>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
                {offersManage && section.starts.length > 0 ? (
                  <div className="filters-actions">
                    {section.starts.map((start) => (
                      <Link
                        key={start.objectApiName}
                        className="button button-secondary"
                        href={newHref(start.objectApiName, start.criteria)}
                      >
                        New on {start.label}
                      </Link>
                    ))}
                  </div>
                ) : null}
              </>
            ) : null}
          </section>
        );
      })}
    </div>
  );
}
