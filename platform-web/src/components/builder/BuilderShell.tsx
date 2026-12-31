"use client";

import Link from "next/link";
import { useEffect, useState, type ReactNode } from "react";

export interface Crumb {
  label: string;
  href?: string;
}

/**
 * The frame every builder shares, in the look of the Home screens (ADR-0168): a title band with where the person is
 * (breadcrumb), what they are building, and Save and Cancel; the builder itself sits below it, unchanged. It
 * holds no draft. It only knows whether there is something unsaved: leaving then asks first (a closed tab is warned by
 * the browser), so a long layout is not lost to a stray click.
 */
export function BuilderShell({
  crumbs,
  title,
  backHref,
  dirty,
  busy,
  saveLabel,
  onSave,
  canSave = true,
  wide = false,
  actions,
  children,
  testId,
}: {
  crumbs: Crumb[];
  title: ReactNode;
  backHref: string;
  dirty: boolean;
  busy: boolean;
  saveLabel: string;
  onSave: () => void;
  /** False when the API's list of the person's abilities rules saving out: the button is not drawn (the API still decides). */
  canSave?: boolean;
  /** The builder takes the whole width of the screen, its panels too. */
  wide?: boolean;
  /** Extra buttons before Cancel and Save (for example Preview). */
  actions?: ReactNode;
  children: ReactNode;
  testId: string;
}) {
  const [leaving, setLeaving] = useState(false);

  useEffect(() => {
    if (!dirty) {
      return;
    }
    const warn = (event: BeforeUnloadEvent) => {
      event.preventDefault();
    };
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [dirty]);

  return (
    <div className={wide ? "stack builder-frame builder-wide" : "stack builder-frame"} data-testid={testId}>
      <header className="page-head page-head-bar">
        <nav aria-label="Where you are" className="breadcrumb">
          {crumbs.map((crumb, index) => (
            <span key={`${index}-${crumb.label}`}>
              {crumb.href ? (
                <Link className="breadcrumb-link" href={crumb.href}>
                  {crumb.label}
                </Link>
              ) : (
                <span aria-current="page">{crumb.label}</span>
              )}
              {index < crumbs.length - 1 ? <span aria-hidden="true"> / </span> : null}
            </span>
          ))}
        </nav>
        <div className="page-head-row">
          <h1>{title}</h1>
          {dirty ? (
            <span className="badge" data-testid="unsaved">
              Unsaved changes
            </span>
          ) : null}
          <div className="page-head-tools">
            {actions}
            {leaving ? (
              <span className="inline-confirm" role="group" aria-label="Discard the changes?">
                Discard your changes?
                <Link className="button button-danger" href={backHref}>
                  Yes, discard
                </Link>
                <button type="button" className="link-button" onClick={() => setLeaving(false)}>
                  Keep editing
                </button>
              </span>
            ) : dirty ? (
              <button type="button" className="button button-secondary" onClick={() => setLeaving(true)}>
                Cancel
              </button>
            ) : (
              <Link className="button button-secondary" href={backHref}>
                Back
              </Link>
            )}
            {canSave ? (
              <button type="button" className="button" disabled={busy} onClick={onSave}>
                {saveLabel}
              </button>
            ) : null}
          </div>
        </div>
      </header>
      {children}
    </div>
  );
}
