"use client";

import { useState, type FormEvent, type ReactNode } from "react";
import { DetailGrid, DetailPage, DetailSection } from "@/components/ui/lists/DetailPage";
import type { PageService, PageServiceCatalogue } from "@/lib/pageService/model";

interface FormProps {
  title: string;
  submitLabel: string;
  catalogue: PageServiceCatalogue;
  /** The service being changed; without it the form registers the first one. */
  initial?: PageService;
  busy: boolean;
  messages: ReactNode;
  onCancel: () => void;
  onSubmit: (address: string) => void;
}

/**
 * The form of the page service (CP1, ADR-0323): the one https address of the organization's own software. What the
 * organization needs, how the service reads records and what it must check come from the API's catalogue; the form holds
 * no text of its own about them and decides nothing. The server checks the address and says why one is refused.
 */
export function PageServiceForm({ title, submitLabel, catalogue, initial, busy, messages, onCancel, onSubmit }: FormProps) {
  const [address, setAddress] = useState(initial?.address ?? "");

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    onSubmit(address.trim());
  };

  return (
    <DetailPage
      listLabel="Page service"
      onBack={onCancel}
      title={title}
      notices={messages}
      actions={
        <>
          <button type="button" className="button button-secondary" onClick={onCancel}>
            Cancel
          </button>
          <button type="submit" form="page-service-form" className="button" disabled={busy}>
            {submitLabel}
          </button>
        </>
      }
    >
      <form id="page-service-form" onSubmit={submit} noValidate autoComplete="off">
        <p className="hint" data-testid="page-service-needs">
          {catalogue.needs}
        </p>
        <p className="hint" data-testid="page-service-acts-as">
          {catalogue.actsAs}
        </p>
        <DetailSection title="Detail">
          <DetailGrid>
            <div className="field">
              <label htmlFor="page-service-address">Address</label>
              <input
                id="page-service-address"
                type="url"
                inputMode="url"
                value={address}
                onChange={(event) => setAddress(event.target.value)}
              />
              <span className="hint">The https address of your own software that your custom pages call through the platform.</span>
            </div>
          </DetailGrid>
        </DetailSection>
      </form>
    </DetailPage>
  );
}
