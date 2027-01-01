"use client";

import { useState } from "react";
import { api } from "@/lib/api/client";
import type { components } from "@/lib/api/generated/schema";
import { call } from "@/lib/records/call";
import type { FormField } from "@/lib/records/types";
import { LookupPicker } from "./LookupPicker";

type Explanation = components["schemas"]["AccessExplanationView"];
type Reason = components["schemas"]["AccessReasonView"];
type Rights = components["schemas"]["AccessRightsView"];

const DEFAULTS: Record<string, string> = {
  PRIVATE: "Private",
  PUBLIC_READ: "Public read",
  PUBLIC_READ_WRITE: "Public read and write",
};

/** What the reason is, in words. A policy, a group and a role are named by the server. */
function titleOf(reason: Reason, explanation: Explanation): string {
  switch (reason.kind) {
    case "MODIFY_ALL":
      return "Permission to change all records of the object (Modify all)";
    case "VIEW_ALL":
      return "Permission to read all records of the object (View all)";
    case "DEFAULT":
      return `Default access of the object (${DEFAULTS[explanation.defaultAccess] ?? explanation.defaultAccess})`;
    case "OWNER":
      return "Owner of the record";
    case "HIERARCHY":
      return "Above the owner in the role structure";
    case "PARENT":
      return `Can read the ${reason.name ?? "parent"} record it belongs to`;
    case "POLICY":
      return `Record level policy: ${reason.name ?? ""}`;
    case "SHARE":
      return reason.name ? `Shared by hand with ${reason.name}` : "Shared by hand";
    default:
      return reason.kind;
  }
}

/** The things a person may do with the record, in words; empty when none. */
function rightsWords(rights: Rights): string {
  const parts = [
    rights.read ? "read" : "",
    rights.change ? "change" : "",
    rights.delete ? "delete (to the recycle bin) and restore" : "",
    rights.removeForGood ? "remove for good" : "",
    rights.manage ? "share it and change its owner" : "",
  ].filter(Boolean);
  const words = parts.join(", ");
  return words.charAt(0).toUpperCase() + words.slice(1);
}

function outcomeOf(reason: Reason): string {
  switch (reason.status) {
    case "APPLIES":
      return rightsWords(reason.gives);
    case "NOT_MET":
      return "Does not cover this record";
    case "NOT_FOR_PERSON":
      return "Not meant for this person";
    case "NOT_HELD":
      return "Not held";
    case "OFF":
      return "Switched off for this object";
    default:
      return reason.status;
  }
}

function sourceWords(source: components["schemas"]["AccessSourceView"]): string {
  if (source.kind === "PROFILE") {
    return `the profile ${source.name ?? ""}`;
  }
  if (source.kind === "ACCESS_POLICY") {
    return `the access policy ${source.name ?? ""}`;
  }
  return "a grant given to this person alone";
}

/** For the two permissions that reach every record: who gives it, or what it would take. */
function originOf(reason: Reason): string | undefined {
  if (reason.kind !== "VIEW_ALL" && reason.kind !== "MODIFY_ALL") {
    return undefined;
  }
  if (reason.grantedBy.length > 0) {
    return `From ${reason.grantedBy.map(sourceWords).join(", ")}.`;
  }
  if (reason.status === "APPLIES") {
    return undefined;
  }
  const name = reason.kind === "VIEW_ALL" ? "View all" : "Modify all";
  return `It would take the permission "${name}" on this object, in an access policy.`;
}

/** What the person ends up with, after both the record and what their access policies allow on the object. */
function summaryOf(explanation: Explanation): string {
  if (!explanation.mayReadObject) {
    return "This person may not read records of this object at all, so they cannot see this record.";
  }
  if (!explanation.result.read) {
    return "This person cannot see this record. Everything below was checked.";
  }
  return `This person may: ${rightsWords(explanation.result).toLowerCase()}.`;
}

function objectWords(explanation: Explanation): string {
  const allowed = [
    "read",
    explanation.mayChangeObject ? "change" : "",
    explanation.mayDeleteObject ? "delete" : "",
  ].filter(Boolean);
  return `On records of this object their access policies allow: ${allowed.join(", ")}. A record never gives more.`;
}

/**
 * "Why can this person see this record?" (ADR-0324). The panel chooses a person and shows the server's answer; it holds
 * no rule of who sees what. Offered to people who may manage sharing; the server decides again.
 */
export function AccessExplanationPanel({
  objectApiName,
  recordId,
  ownerField,
  onClose,
}: {
  objectApiName: string;
  recordId: string;
  /** The `ownerId` field of the object's own description, reused to pick a person. */
  ownerField: FormField;
  onClose: () => void;
}) {
  const [person, setPerson] = useState({ id: "", label: "" });
  const [explanation, setExplanation] = useState<Explanation | undefined>();
  const [message, setMessage] = useState<string | undefined>();
  const [busy, setBusy] = useState(false);

  async function explain() {
    if (!person.id) {
      return;
    }
    setBusy(true);
    setMessage(undefined);
    const outcome = await call(() =>
      api.POST("/api/v1/objects/{objectApiName}/records/{id}/access-explanation", {
        params: { path: { objectApiName, id: recordId } },
        body: { userId: person.id },
      }),
    );
    setBusy(false);
    if (outcome.ok) {
      setExplanation(outcome.data.data);
    } else {
      setExplanation(undefined);
      setMessage(outcome.failure.message);
    }
  }

  return (
    <div className="card" role="dialog" aria-label="Why can this person see this record?">
      <h2>Why can this person see this record?</h2>
      {message ? (
        <p className="form-message" role="alert">
          {message}
        </p>
      ) : null}

      <div className="field">
        <label htmlFor="explain-person">Person</label>
        <LookupPicker
          objectApiName={objectApiName}
          field={ownerField}
          id="explain-person"
          value={person.id}
          label={person.label}
          onChange={(id, label) => {
            setPerson({ id, label });
            setExplanation(undefined);
          }}
          disabled={busy}
        />
        <button type="button" className="button" onClick={() => void explain()} disabled={busy || !person.id}>
          Explain
        </button>
      </div>

      {explanation ? (
        <>
          <p role="status" data-testid="explanation-summary">
            <strong>{summaryOf(explanation)}</strong>
          </p>
          {explanation.mayReadObject ? (
            <>
              <p className="hint">{objectWords(explanation)}</p>
              {explanation.truncated ? (
                <p className="hint">
                  More people are below this person than the platform follows at once, so some access through them may
                  not show.
                </p>
              ) : null}
              <table className="table">
                <thead>
                  <tr>
                    <th>Looked at</th>
                    <th>On this record</th>
                  </tr>
                </thead>
                <tbody>
                  {explanation.reasons.map((reason, index) => {
                    const origin = originOf(reason);
                    return (
                      <tr key={`${reason.kind}-${reason.name ?? ""}-${index}`}>
                        <td>
                          {titleOf(reason, explanation)}
                          {origin ? <div className="hint">{origin}</div> : null}
                        </td>
                        <td>{outcomeOf(reason)}</td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
              <p className="hint">
                An open approval task shows its record to the approver while it is open. It gives no access, so it is not
                listed here.
              </p>
            </>
          ) : null}
        </>
      ) : null}

      <p>
        <button type="button" className="link-button" onClick={onClose}>
          Close
        </button>
      </p>
    </div>
  );
}
