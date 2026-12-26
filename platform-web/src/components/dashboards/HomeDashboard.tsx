"use client";

import { useEffect, useState, type ReactNode } from "react";
import { homeDashboard } from "@/lib/dashboards/dashboardApi";
import { Dashboard } from "./Dashboard";

/**
 * The Home page of an application when a dashboard is its Home (R4 follow-up, ADR-0318). It asks the server which
 * dashboard that is and draws it with the dashboard component; when none is, or the question cannot be answered, it draws
 * what the application always drew (`fallback`), so a Home never ends up blank because of a choice. Nothing is decided
 * here: the server names the dashboard and judges every tile for the person who looks.
 */
export function HomeDashboard({
  application,
  fallback,
  heading,
}: {
  application: string;
  fallback: ReactNode;
  /** The name of the application, as a heading only a screen reader reads, above the dashboard. */
  heading?: string;
}) {
  const [home, setHome] = useState<{ id: string | undefined } | undefined>();
  useEffect(() => {
    let current = true;
    void homeDashboard(application).then((outcome) => {
      if (current) {
        setHome({ id: outcome.ok ? (outcome.data.data.dashboardId ?? undefined) : undefined });
      }
    });
    return () => {
      current = false;
    };
  }, [application]);

  if (!home) {
    return <p className="hint" role="status" aria-busy="true">Loading the Home page…</p>;
  }
  return home.id ? (
    <div className="home-dashboard">
      {heading ? <h1 className="visually-hidden">{heading}</h1> : null}
      <Dashboard application={application} dashboardId={home.id} testId="home-dashboard" />
    </div>
  ) : (
    <>{fallback}</>
  );
}
