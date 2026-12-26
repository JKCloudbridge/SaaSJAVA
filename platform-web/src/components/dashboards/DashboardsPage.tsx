"use client";

import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useMemo, useState } from "react";
import { PageFrame } from "@/components/ui/lists/PageFrame";
import { Tag } from "@/components/ui/lists/Tag";
import { useApplications } from "@/lib/applications/ApplicationsProvider";
import { allDashboards, chooseHome, createDashboard, homeDashboard, removeDashboard } from "@/lib/dashboards/dashboardApi";
import { copyOf, fromOpenView, toRequest } from "@/lib/dashboards/dashboardState";
import { fromParams, toParams, type FilterValues } from "@/lib/dashboards/filterModel";
import type { DashboardHome, DashboardListView, DashboardOpenView } from "@/lib/dashboards/shape";
import { refusalLines } from "@/lib/dashboards/words";
import { useOffers } from "@/lib/session/SessionProvider";
import { Dashboard } from "./Dashboard";
import { DashboardBuilder } from "./DashboardBuilder";

/**
 * Dashboards (R3, ADR-0316): the one generic page where a person opens, builds, shares, copies and removes dashboards of
 * saved reports. The application is chosen from the person's own applications; the open dashboard, whether it is being
 * edited and a viewer's filter choice live in the address, so a filtered dashboard can be linked to. Open to everyone who
 * can read; the buttons that change something are drawn only when the API's list of abilities does not rule them out and
 * when the server says the person may change this dashboard, and the server decides anyway.
 */
export function DashboardsPage() {
  const router = useRouter();
  const pathname = usePathname();
  const params = useSearchParams();
  const { state } = useApplications();
  const applications = state.applications;
  const application = params.get("application") ?? applications[0]?.apiName ?? "";
  const dashboard = params.get("dashboard") ?? undefined;
  const mode = params.get("mode") ?? undefined;
  const canBuild = useOffers("dashboards.build");

  const go = useCallback(
    (next: Record<string, string | undefined>) => {
      const target = new URLSearchParams();
      const merged = { application, ...next };
      Object.entries(merged).forEach(([name, value]) => {
        if (value) {
          target.set(name, value);
        }
      });
      router.replace(`${pathname}?${target.toString()}`);
    },
    [application, pathname, router],
  );

  const initial = useMemo(() => fromParams(params), [params]);

  return (
    <PageFrame title="Dashboards" testId="dashboards-page">
      {applications.length > 1 ? (
        <label className="field report-application">
          Application
          <select value={application} onChange={(event) => router.push(`${pathname}?application=${encodeURIComponent(event.target.value)}`)}>
            {applications.map((one) => (
              <option key={one.apiName} value={one.apiName}>
                {one.label}
              </option>
            ))}
          </select>
        </label>
      ) : null}
      {!application ? (
        <p className="hint" role="status">
          {state.status === "loading" || state.status === "idle" ? "Loading your applications…" : "No application is available for a dashboard."}
        </p>
      ) : mode === "edit" || mode === "new" ? (
        <DashboardBuilder
          key={`${application}:${dashboard ?? "new"}`}
          application={application}
          dashboardId={mode === "edit" ? dashboard : undefined}
          onSaved={(id) => go({ dashboard: id, mode: "edit" })}
        />
      ) : dashboard ? (
        <OpenDashboard
          key={`${application}:${dashboard}`}
          application={application}
          dashboardId={dashboard}
          canBuild={canBuild}
          initial={initial}
          onFilters={(values) => syncFilters(router, pathname, application, dashboard, values)}
          onEdit={() => go({ dashboard, mode: "edit" })}
          onLeave={() => go({})}
          onOpen={(id) => go({ dashboard: id })}
        />
      ) : (
        <DashboardList key={application} application={application} canBuild={canBuild} onOpen={(id) => go({ dashboard: id })} onNew={() => go({ mode: "new" })} />
      )}
    </PageFrame>
  );
}

function syncFilters(router: ReturnType<typeof useRouter>, pathname: string, application: string, dashboard: string, values: FilterValues) {
  const target = toParams(values);
  target.set("application", application);
  target.set("dashboard", dashboard);
  router.replace(`${pathname}?${target.toString()}`);
}

function DashboardList({
  application,
  canBuild,
  onOpen,
  onNew,
}: {
  application: string;
  canBuild: boolean;
  onOpen: (id: string) => void;
  onNew: () => void;
}) {
  const [rows, setRows] = useState<DashboardListView[] | undefined>();
  const [more, setMore] = useState(false);
  const [failure, setFailure] = useState<string[]>([]);
  const [homeId, setHomeId] = useState<string | undefined>();

  useEffect(() => {
    let current = true;
    void homeDashboard(application).then((outcome) => {
      if (current && outcome.ok) {
        setHomeId(outcome.data.data.dashboardId ?? undefined);
      }
    });
    void allDashboards(application).then((outcome) => {
      if (!current) {
        return;
      }
      if (outcome.ok) {
        setRows(outcome.data.dashboards);
        setMore(outcome.data.more);
      } else {
        setFailure(refusalLines(outcome.failure));
      }
    });
    return () => {
      current = false;
    };
  }, [application]);

  return (
    <div className="stack" data-testid="dashboard-list">
      {canBuild ? (
        <p>
          <button type="button" className="button" onClick={onNew}>
            New dashboard
          </button>
        </p>
      ) : null}
      {failure.length > 0 ? (
        <ul className="form-message" role="alert">
          {failure.map((line) => (
            <li key={line}>{line}</li>
          ))}
        </ul>
      ) : null}
      {rows && rows.length === 0 ? <p className="empty-state">No dashboard yet.</p> : null}
      {rows && rows.length > 0 ? (
        <table className="table table-list">
          <thead>
            <tr>
              <th scope="col">Name</th>
              <th scope="col">Who can open it</th>
              <th scope="col">Tiles</th>
              <th scope="col">Changed</th>
            </tr>
          </thead>
          <tbody>
            {rows.map((row) => (
              <tr key={row.id}>
                <td>
                  <button type="button" className="link-button" onClick={() => onOpen(row.id ?? "")}>
                    {row.name}
                  </button>
                </td>
                <td>
                  <Tag>{row.shipped ? "Shipped with the application" : row.scope === "SHARED" ? "Shared" : "Only me"}</Tag>
                  {row.id === homeId ? <Tag>Home page</Tag> : null}
                </td>
                <td>{row.tiles}</td>
                <td>{row.shipped ? "" : row.updatedAt ? new Date(row.updatedAt).toLocaleDateString() : ""}</td>
              </tr>
            ))}
          </tbody>
        </table>
      ) : null}
      {more ? <p className="hint">Only the first dashboards are listed.</p> : null}
    </div>
  );
}

function OpenDashboard({
  application,
  dashboardId,
  canBuild,
  initial,
  onFilters,
  onEdit,
  onLeave,
  onOpen,
}: {
  application: string;
  dashboardId: string;
  canBuild: boolean;
  initial?: FilterValues;
  onFilters: (values: FilterValues) => void;
  onEdit: () => void;
  onLeave: () => void;
  onOpen: (id: string) => void;
}) {
  const [opened, setOpened] = useState<DashboardOpenView | undefined>();
  const [removing, setRemoving] = useState(false);
  const [problems, setProblems] = useState<string[]>([]);
  const [home, setHome] = useState<DashboardHome | undefined>();

  useEffect(() => {
    let current = true;
    void homeDashboard(application).then((outcome) => {
      if (current && outcome.ok) {
        setHome(outcome.data.data);
      }
    });
    return () => {
      current = false;
    };
  }, [application]);

  async function placeHome(choice: string | undefined) {
    const outcome = await chooseHome(application, choice, home?.version ?? undefined);
    if (outcome.ok) {
      setHome(outcome.data.data);
      setProblems([]);
    } else {
      setProblems(refusalLines(outcome.failure));
    }
  }

  async function duplicate() {
    if (!opened) {
      return;
    }
    const outcome = await createDashboard(application, toRequest(copyOf(fromOpenView(opened))));
    if (outcome.ok) {
      onOpen(outcome.data.data.id ?? "");
    } else {
      setProblems(refusalLines(outcome.failure));
    }
  }

  async function remove() {
    if (!opened) {
      return;
    }
    const outcome = await removeDashboard(application, dashboardId, opened.version ?? 0);
    if (outcome.ok) {
      onLeave();
    } else {
      setRemoving(false);
      setProblems(refusalLines(outcome.failure));
    }
  }

  return (
    <div className="stack">
      <p className="dashboard-bar">
        <button type="button" className="link-button" onClick={onLeave}>
          All dashboards
        </button>
        {opened ? <strong>{opened.name}</strong> : null}
        {opened?.editable && canBuild ? (
          <button type="button" className="button button-secondary" onClick={onEdit}>
            Edit
          </button>
        ) : null}
        {opened && canBuild ? (
          <button type="button" className="button button-secondary" onClick={() => void duplicate()}>
            Make a copy
          </button>
        ) : null}
        {opened && home?.canChoose && opened.scope === "SHARED" && home.dashboardId !== dashboardId ? (
          <button type="button" className="button button-secondary" onClick={() => void placeHome(dashboardId)}>
            Use as the Home page
          </button>
        ) : null}
        {opened && home?.canChoose && home.chosen && home.dashboardId === dashboardId ? (
          <button type="button" className="button button-secondary" onClick={() => void placeHome(undefined)}>
            Back to the usual Home page
          </button>
        ) : null}
        {opened?.editable && canBuild ? (
          <button type="button" className="button button-danger" onClick={() => setRemoving(true)}>
            Remove
          </button>
        ) : null}
      </p>
      {removing ? (
        <p className="inline-confirm" role="group" aria-label="Remove this dashboard?">
          Remove this dashboard for good? Its reports are not touched.
          <button type="button" className="button button-danger" onClick={() => void remove()}>
            Yes, remove
          </button>
          <button type="button" className="link-button" onClick={() => setRemoving(false)}>
            Keep it
          </button>
        </p>
      ) : null}
      {problems.length > 0 ? (
        <ul className="form-message" role="alert">
          {problems.map((line) => (
            <li key={line}>{line}</li>
          ))}
        </ul>
      ) : null}
      <Dashboard application={application} dashboardId={dashboardId} initial={initial} onFilters={onFilters} onLoaded={setOpened} />
    </div>
  );
}
