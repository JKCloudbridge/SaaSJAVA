"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useState } from "react";
import { COMMON_TEXT } from "@/components/account/messages";
import { ActionMessages, failureText, useAction } from "@/components/console/useAction";
import { ListPage } from "@/components/ui/lists/ListPage";
import { PageFrame } from "@/components/ui/lists/PageFrame";
import { Tag } from "@/components/ui/lists/Tag";
import { api } from "@/lib/api/client";
import type { components } from "@/lib/api/generated/schema";
import { useOffers } from "@/lib/session/SessionProvider";
import { problemText } from "./objectText";
import { overlapsOf, useApprovalOverview } from "./approvalOverview";
import { ApprovalSections } from "./ApprovalSections";
import { OverlapWarnings } from "./OverlapWarnings";
import { addToSet, DRAFTED_TEXT, useWorkingSet } from "./workingSet";

type ProcessView = components["schemas"]["ApprovalProcessView"];
type ObjectSummary = components["schemas"]["ObjectSummaryView"];

const LIST_HREF = "/setup/approvals";

const hrefOf = (process: ProcessView) =>
  `/setup/approvals/${encodeURIComponent(process.objectApiName)}/${encodeURIComponent(process.apiName)}`;

/**
 * Setup, Approval processes, in two places told apart by the address. Without a query the person only chooses the object
 * (or asks for every process); `?object=` lists that object's processes and starts a new one on it; `?view=all` lists
 * them all.
 */
export function ApprovalProcessesPanel() {
  const search = useSearchParams();
  const object = search.get("object") ?? "";
  if (object === "" && search.get("view") !== "all") {
    return <ObjectChooser />;
  }
  // Keyed, so the notice of an action on one list is not carried to another.
  return <ProcessList key={object} objectApiName={object} />;
}

/** The first screen: the object, and nothing else but the way to every process. */
function ObjectChooser() {
  const router = useRouter();
  const [objects, setObjects] = useState<ObjectSummary[] | undefined>();
  const [failure, setFailure] = useState<string | undefined>();
  const [chosen, setChosen] = useState("");

  const load = useCallback(async () => {
    try {
      const { data, error, response } = await api.GET("/api/v1/metadata/objects");
      if (!data) {
        setFailure(await failureText(error, response));
        return;
      }
      setObjects(data.data);
    } catch {
      setFailure(COMMON_TEXT.network);
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(load);
  }, [load]);

  return (
    <PageFrame
      title="Approval processes"
      testId="approval-object-step"
      tools={
        <Link className="button button-secondary" href={`${LIST_HREF}?view=all`}>
          All approval processes
        </Link>
      }
    >
      {failure ? (
        <p className="form-message" role="alert" data-testid="approval-objects-failed">
          {failure}
        </p>
      ) : null}
      {!failure && !objects ? <p aria-live="polite">Loading…</p> : null}
      {objects ? (
        <form
          className="form"
          aria-label="Choose the object"
          onSubmit={(event) => {
            event.preventDefault();
            if (chosen) {
              router.push(`${LIST_HREF}?object=${encodeURIComponent(chosen)}`);
            }
          }}
        >
          <div className="field">
            <label htmlFor="approval-object">Object</label>
            <select id="approval-object" value={chosen} onChange={(event) => setChosen(event.target.value)}>
              <option value="">Choose an object</option>
              {objects.map((one) => (
                <option key={one.apiName} value={one.apiName}>
                  {one.label}
                </option>
              ))}
            </select>
          </div>
          <div>
            <button type="submit" className="button" disabled={chosen === ""}>
              Next
            </button>
          </div>
        </form>
      ) : null}
      <ApprovalSections />
    </PageFrame>
  );
}

/**
 * The approval processes of one object, or of the whole organization (no object): the list, with the way into the builder
 * where a process is made and changed (a row opens it) and the way to the requests under each. Switching on or off and
 * removing are done here, live or, when a change set is chosen, as a draft. A new process is started from the list of an
 * object. The page shows what the API answers and in its words; a process that cannot be switched on or removed says why
 * (the plan has no approvals, requests are waiting for a decision).
 */
function ProcessList({ objectApiName }: { objectApiName: string }) {
  const { id: workingSet } = useWorkingSet();
  const [processes, setProcesses] = useState<ProcessView[] | undefined>();
  const [objects, setObjects] = useState<ObjectSummary[]>([]);
  const [failure, setFailure] = useState<string | undefined>();
  const offersManage = useOffers("approvals.manage");
  // Asked again whenever the list was read again, so the warnings follow a process switched on or removed.
  const overview = useApprovalOverview(processes);

  const reload = useCallback(async () => {
    try {
      const [list, objectList] = await Promise.all([
        api.GET("/api/v1/metadata/approvals"),
        api.GET("/api/v1/metadata/objects"),
      ]);
      if (!list.data) {
        setFailure(await failureText(list.error, list.response));
        return;
      }
      setFailure(undefined);
      setProcesses(list.data.data);
      setObjects(objectList.data?.data ?? []);
    } catch {
      setFailure(COMMON_TEXT.network);
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(reload);
  }, [reload]);

  const { busy, notice, problem, act } = useAction(reload);

  function switchTo(process: ProcessView, active: boolean) {
    void act(async () => {
      if (workingSet) {
        const result = await addToSet(workingSet, {
          kind: "UPDATE_APPROVAL_PROCESS",
          objectApiName: process.objectApiName,
          itemApiName: process.apiName,
          updateApprovalProcess: {
            label: process.label,
            description: process.description,
            active,
            entryCriteria: process.entryCriteria,
            allowSelfApproval: process.allowSelfApproval,
            steps: process.steps,
            outcomes: process.outcomes,
            fallback: process.fallback,
            remindAfterHours: process.remindAfterHours,
            escalateAfterHours: process.escalateAfterHours,
            version: process.version,
          },
        });
        return {
          error: result.error,
          response: result.response,
          text: DRAFTED_TEXT,
          problem: problemText(result.error, result.response),
        };
      }
      const result = await api.POST("/api/v1/metadata/approvals/{objectApiName}/{processApiName}/activation", {
        params: { path: { objectApiName: process.objectApiName, processApiName: process.apiName } },
        body: { active, version: process.version },
      });
      return {
        error: result.error,
        response: result.response,
        text: active ? "The process is switched on." : "The process is switched off.",
        problem: problemText(result.error, result.response),
      };
    });
  }

  function remove(process: ProcessView) {
    void act(async () => {
      const result = workingSet
        ? await addToSet(workingSet, {
            kind: "DELETE_APPROVAL_PROCESS",
            objectApiName: process.objectApiName,
            itemApiName: process.apiName,
          })
        : await api.DELETE("/api/v1/metadata/approvals/{objectApiName}/{processApiName}", {
            params: { path: { objectApiName: process.objectApiName, processApiName: process.apiName } },
          });
      return {
        error: result.error,
        response: result.response,
        text: workingSet ? DRAFTED_TEXT : "The process was removed.",
        problem: problemText(result.error, result.response),
      };
    });
  }

  const labelOfObject = (name: string) => objects.find((one) => one.apiName === name)?.label ?? name;

  const ofOne = objectApiName !== "";
  const objectLabel = labelOfObject(objectApiName);
  const title = ofOne ? `Approval processes: ${objectLabel}` : "All approval processes";

  return (
    <ListPage<ProcessView>
      title={title}
      crumbs={[{ label: "Approval processes", href: LIST_HREF }, { label: ofOne ? objectLabel : "All" }]}
      items={ofOne ? processes?.filter((one) => one.objectApiName === objectApiName) : processes}
      failure={failure}
      rowKey={(row) => `${row.objectApiName}.${row.apiName}`}
      primaryHeader="Process"
      primary={(row) => row.label}
      primaryExtra={(row) => (
        <>
          <code>{row.apiName}</code>
          <OverlapWarnings overlaps={overlapsOf(overview, row.objectApiName, row.apiName)} />
        </>
      )}
      openHref={hrefOf}
      columns={[
        ...(ofOne
          ? []
          : [
              {
                key: "object",
                header: "Object",
                kind: "muted" as const,
                cell: (row: ProcessView) => labelOfObject(row.objectApiName),
              },
            ]),
        {
          key: "criteria",
          header: "Entry criteria",
          kind: "muted",
          cell: (row) => (row.entryCriteria ? "Those that meet the criteria" : "Any record"),
        },
        { key: "steps", header: "Steps", kind: "muted", cell: (row) => row.steps.map((step) => step.label).join(" → ") },
        {
          key: "state",
          header: "Status",
          kind: "tag",
          cell: (row) => <Tag tone={row.active ? "ok" : "quiet"}>{row.active ? "On" : "Off"}</Tag>,
        },
        {
          key: "row-actions",
          header: "Row actions",
          kind: "actions",
          cell: (row) => (
            <>
              <Link
                className="link-button"
                href={`/approvals?object=${encodeURIComponent(row.objectApiName)}&process=${encodeURIComponent(row.apiName)}`}
              >
                Requests
              </Link>{" "}
              <button type="button" className="link-button" disabled={busy} onClick={() => switchTo(row, !row.active)}>
                {row.active ? "Switch off" : "Switch on"}
              </button>{" "}
              <button type="button" className="link-button" disabled={busy} onClick={() => remove(row)}>
                Remove
              </button>
            </>
          ),
        },
      ]}
      searchText={(row) => `${row.label} ${row.apiName} ${labelOfObject(row.objectApiName)}`}
      searchLabel="Search approval processes"
      newHref={ofOne && offersManage ? `${LIST_HREF}/${encodeURIComponent(objectApiName)}/new` : undefined}
      newLabel="New approval process"
      tools={
        <Link className="button button-secondary" href="/approvals">
          Approvals inbox
        </Link>
      }
      notices={<ActionMessages notice={notice} problem={problem} testId="approval-processes" />}
      emptyText={ofOne ? `No approval processes on ${objectLabel} yet.` : "No approval processes yet."}
      testId="approvals"
      rowTestId="approval-process-row"
    />
  );
}
