"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { Modal } from "@/components/ui/Modal";
import type { components } from "@/lib/api/generated/schema";
import { RecordFormPage } from "./RecordFormPage";

type Start = components["schemas"]["RecordStartView"];

/**
 * A new record offered from another record (ADR-0337), such as "New NCR" on an audit: the ordinary form of a new record
 * in a popup, starting with the values the server gave. Saving opens the new record; the server judges the save.
 */
export function NewFromRecord({ start, recordHref }: {
  start: Start;
  recordHref: (objectApiName: string, id: string) => string;
}) {
  const router = useRouter();
  const [open, setOpen] = useState(false);
  return (
    <div>
      <button type="button" className="button button-secondary" onClick={() => setOpen(true)}>
        {start.label}
      </button>
      {open ? (
        <Modal title={start.label} onClose={() => setOpen(false)}>
          <RecordFormPage
            objectApiName={start.object}
            listHref={recordHref(start.object, "")}
            recordHref={recordHref}
            starting={start.values}
            dialog={{
              onSaved: (id) => {
                setOpen(false);
                router.push(recordHref(start.object, id));
              },
              onCancel: () => setOpen(false),
            }}
          />
        </Modal>
      ) : null}
    </div>
  );
}
