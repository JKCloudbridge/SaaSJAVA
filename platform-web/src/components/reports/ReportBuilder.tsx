"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useOffers } from "@/lib/session/SessionProvider";
import {
  addDimension,
  addMeasure,
  chartOf,
  columnsOf,
  emptyState,
  fromView,
  PLAN_COLUMN,
  reconcileKind,
  toBody,
  type BuilderState,
  type DatasetRef,
} from "@/lib/reports/builderState";
import { newParam } from "@/lib/reports/reportsAddress";
import {
  dimensionChoices,
  limitsOf,
  measureChoices,
  titlesOf,
  type DatasetInfo,
} from "@/lib/reports/datasetFields";
import {
  approvalDataset,
  changeReport,
  chartKinds,
  collectPages,
  createReport,
  datasetRegistry,
  incompleteNote,
  objectDataset,
  previewPage,
  readReport,
  removeReport,
  systemDataset,
  templateDataset,
  templatesOf,
} from "@/lib/reports/reportApi";
import type { ApiFailure } from "@/lib/api/errors";
import type { Outcome } from "@/lib/records/call";
import type { ReportChartKinds, ReportDefinitionView, SystemDataset } from "@/lib/reports/types";
import { useCollected } from "@/lib/reports/useCollected";
import type { ItemZone } from "@/lib/reports/itemActions";
import { ChartGallery } from "./ChartGallery";
import { ChartProperties } from "./ChartProperties";
import type { Basis, Sources } from "./DatasetPicker";
import { FieldsPane } from "./FieldsPane";
import { ReportChart } from "./ReportChart";
import { SelectionStrip } from "./SelectionStrip";

/**
 * The report builder (R2, ADR-0314, ADR-0315): three panes as the owner described them. The fields of a dataset on the
 * left (dimensions and measures, with the roles the server gave them), the chart in the middle with its table view, the
 * gallery of chart kinds and the properties on the right; the two side panes fold away.
 *
 * <p><strong>The browser decides nothing.</strong> Every question goes to the server (the preview runs the choices that
 * are not saved by the same code as a saved report), every refusal is shown in the server's words with its place, and the
 * person's work is kept on a refusal. Anyone who may read can explore: saving, making a new report and removing one are
 * offered only when the API's list of the person's abilities does not rule them out, and the server decides anyway.
 * The kind of chart can be changed at any time without losing the choices, because what is saved is our description of the
 * chart and never the drawing.
 */

/** The description of a dataset, asked for by what it stands on. */
async function loadInfo(application: string, ref: DatasetRef): Promise<Outcome<DatasetInfo>> {
  if (ref.kind === "TEMPLATE") {
    const outcome = await templateDataset(application, ref.templateId);
    return outcome.ok ? { ok: true, data: { kind: "TEMPLATE", description: outcome.data.data } } : outcome;
  }
  if (ref.kind === "OBJECT") {
    const outcome = await objectDataset(application, ref.object);
    return outcome.ok ? { ok: true, data: { kind: "OBJECT", description: outcome.data.data } } : outcome;
  }
  const outcome = await approvalDataset(application);
  return outcome.ok ? { ok: true, data: { kind: "APPROVAL", description: outcome.data.data } } : outcome;
}

function datasetOf(view: ReportDefinitionView): DatasetRef {
  const kind = view.definition?.dataset?.kind ?? "TEMPLATE";
  const object = view.definition?.dataset?.object ?? "";
  if (kind === "OBJECT" || kind === "APPROVAL" || kind === "SYSTEM") {
    return { kind, object };
  }
  return { kind: "TEMPLATE", templateId: view.templateId ?? "" };
}

/** The words a person reads for a column of a system table: the description's own, else the name. */
function systemTitles(dataset: SystemDataset | undefined, table: string | undefined): Record<string, string> {
  const columns = dataset?.tables?.find((one) => one.name === table)?.columns ?? [];
  return Object.fromEntries(columns.map((column) => [column.name ?? "", column.label ?? column.name ?? ""]));
}

/** The columns of a table of a system dataset as the builder names them. */
function systemColumns(dataset: SystemDataset | undefined, table: string | undefined) {
  return (dataset?.tables?.find((one) => one.name === table)?.columns ?? []).map((column) => ({
    name: column.name ?? "",
    dimension: column.role === "DIMENSION",
  }));
}

/** The problems of a refusal as lines a person reads: where, then the server's words. */
export function refusalLines(failure: ApiFailure): string[] {
  const fields = Object.entries(failure.fields ?? {}).filter(([place]) => place !== "code");
  if (fields.length === 0) {
    return [failure.message];
  }
  return fields.flatMap(([place, words]) => words.map((word) => `${place.replace(/^definition\./, "")}: ${word}`));
}

export function ReportBuilder({
  application,
  reportId,
  newOn,
  onOpened,
  onDataset,
  onBack,
  onDirty,
  delay = 250,
}: {
  application: string;
  /** A saved report to open at the start. */
  reportId?: string;
  /** What a new report is built on, from the address; the builder starts an empty report on it. */
  newOn?: DatasetRef;
  /** Told when a report is opened or saved for the first time (its id), or removed (no id), so the address can follow. */
  onOpened?: (id: string | undefined) => void;
  /** Told when the person builds the report on something else, so the address names it. */
  onDataset?: (ref: DatasetRef) => void;
  /** The quiet way back to the list of reports. */
  onBack?: () => void;
  /** Told whether there are choices not saved yet, so the page can ask before it leaves them. */
  onDirty?: (dirty: boolean) => void;
  /** The pause before the chart is asked for again after a choice, in milliseconds. */
  delay?: number;
}) {
  const canBuild = useOffers("reports.build");
  const canShare = useOffers("reports.share");
  const [kinds, setKinds] = useState<ReportChartKinds | undefined>();
  const [sources, setSources] = useState<Sources | undefined>();
  const [state, setState] = useState<BuilderState>(() => emptyState());
  const [snapshot, setSnapshot] = useState(() => JSON.stringify(emptyState()));
  const [info, setInfo] = useState<DatasetInfo | undefined>();
  const [system, setSystem] = useState<SystemDataset | undefined>();
  const [problems, setProblems] = useState<string[]>([]);
  const [notice, setNotice] = useState<string | undefined>();
  const [busy, setBusy] = useState(false);
  const [removing, setRemoving] = useState(false);
  const [leaving, setLeaving] = useState(false);
  // The report on screen: an address that names it does not open it again (that would drop what was chosen since).
  const openedId = useRef<string | undefined>(undefined);
  // What a new report from the address was started on, so a re-draw never starts it again.
  const startedFor = useRef<string | undefined>(undefined);
  const [basis, setBasis] = useState<Basis>("OBJECT");
  // The words of the totals an added template brings (j0, j1...), told by the "Add template" part once it has read it.
  const [joinTitles, setJoinTitles] = useState<Record<string, string>>({});

  // What the person can build on: the registry of datasets and the templates they may see.
  useEffect(() => {
    let current = true;
    void (async () => {
      const [registry, templates, kindList] = await Promise.all([datasetRegistry(application), templatesOf(application), chartKinds(application)]);
      if (!current) {
        return;
      }
      if (kindList.ok) {
        setKinds(kindList.data.data);
      } else {
        setProblems(refusalLines(kindList.failure));
      }
      setSources({
        entries: registry.ok ? registry.data.data : [],
        templates: templates.ok ? templates.data.data.rows.map((row) => ({ id: row.id, name: row.name, number: row.number })) : [],
      });
      if (!registry.ok) {
        setProblems(refusalLines(registry.failure));
      }
    })();
    return () => {
      current = false;
    };
  }, [application]);

  const kindList = useMemo(() => kinds?.kinds ?? [], [kinds]);

  const start = useCallback(
    async (view: ReportDefinitionView) => {
      const ref = datasetOf(view);
      let next: BuilderState;
      if (ref.kind === "SYSTEM") {
        const loadedSystem = await systemDataset(application, ref.object);
        if (!loadedSystem.ok) {
          setProblems(refusalLines(loadedSystem.failure));
          return;
        }
        setSystem(loadedSystem.data.data);
        setInfo(undefined);
        next = fromView(view, [], systemColumns(loadedSystem.data.data, view.definition?.systemQuestion?.table));
      } else {
        const loaded = await loadInfo(application, ref);
        if (!loaded.ok) {
          setProblems(refusalLines(loaded.failure));
          return;
        }
        setSystem(undefined);
        setInfo(loaded.data);
        next = fromView(view, loaded.data.kind === "OBJECT" ? (loaded.data.description.fields ?? []) : []);
      }
      setState(next);
      setSnapshot(JSON.stringify(next));
      setBasis(ref.kind);
      setProblems(view.status === "BROKEN" ? (view.problems ?? []).map((problem) => `${(problem.place ?? "").replace(/^definition\./, "")}: ${problem.words}`) : []);
      setNotice(undefined);
      openedId.current = view.id;
      onOpened?.(view.id);
    },
    [application, onOpened],
  );

  useEffect(() => {
    if (!reportId || reportId === openedId.current) {
      return;
    }
    let current = true;
    void readReport(application, reportId).then((outcome) => {
      if (!current) {
        return;
      }
      if (outcome.ok) {
        void start(outcome.data.data);
      } else {
        setProblems(refusalLines(outcome.failure));
      }
    });
    return () => {
      current = false;
    };
    // Open once for the address that asked; `start` changes only with the application.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [application, reportId]);

  async function chooseDataset(ref: DatasetRef, fromAddress = false) {
    startedFor.current = newParam(ref);
    setBasis(ref.kind);
    if (ref.kind === "SYSTEM") {
      const loadedSystem = await systemDataset(application, ref.object);
      if (!loadedSystem.ok) {
        setProblems(refusalLines(loadedSystem.failure));
        return;
      }
      setSystem(loadedSystem.data.data);
      setInfo(undefined);
      setState({ ...emptyState(ref) });
      setSnapshot(JSON.stringify(emptyState(ref)));
      setProblems([]);
      setNotice(undefined);
      openedId.current = undefined;
      if (!fromAddress) {
        onDataset?.(ref);
      }
      return;
    }
    const loaded = await loadInfo(application, ref);
    if (!loaded.ok) {
      setProblems(refusalLines(loaded.failure));
      return;
    }
    setSystem(undefined);
    setInfo(loaded.data);
    setState({ ...emptyState(ref) });
    setSnapshot(JSON.stringify(emptyState(ref)));
    setProblems([]);
    setNotice(undefined);
    openedId.current = undefined;
    if (!fromAddress) {
      onDataset?.(ref);
    }
  }

  useEffect(() => {
    if (!newOn || reportId || startedFor.current === newParam(newOn)) {
      return;
    }
    void chooseDataset(newOn, true);
    // Start once for the address that asked; `chooseDataset` changes with every draw.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [newOn, reportId]);

  // The kind follows what is chosen: one that no longer fits gives way to the first that does. It is worked out here and not
  // stored, so changing what is grouped never marks the report as changed by itself.
  const kind = useMemo(
    () => (kindList.length > 0 && state.dataset ? reconcileKind(state, kindList) : state.chart.kind),
    [state, kindList],
  );
  const shown = useMemo(() => (kind === state.chart.kind ? state : { ...state, chart: { ...state.chart, kind } }), [state, kind]);

  const body = useMemo(() => (shown.dataset && kindList.length > 0 ? toBody(shown, kindList) : undefined), [shown, kindList]);
  const templateId = state.dataset?.kind === "TEMPLATE" ? state.dataset.templateId : undefined;
  const systemMode = state.dataset?.kind === "SYSTEM";
  const ready = Boolean(body) && (systemMode ? Boolean(state.system?.table) && Boolean(system) : state.measures.length > 0 && Boolean(info));
  const asked = useCollected(
    ready && body ? () => collectPages((cursor) => previewPage(application, body, templateId, cursor)) : null,
    ready ? JSON.stringify({ body, templateId }) : "",
    delay,
  );
  const titles = useMemo(
    () =>
      systemMode
        ? systemTitles(system, state.system?.table)
        : { ...titlesOf(state, info), ...(state.join ? { ...joinTitles, [PLAN_COLUMN]: "Action plan" } : {}) },
    [state, info, system, systemMode, joinTitles],
  );
  const chart = useMemo(() => (kindList.length > 0 ? chartOf(shown, kindList) : undefined), [shown, kindList]);
  const dirty = JSON.stringify(state) !== snapshot;

  function addField(zone: ItemZone, key: string) {
    if (!info) {
      return;
    }
    const limits = limitsOf(info);
    if (zone === "dimensions") {
      const choice = dimensionChoices(info).find((one) => one.key === key);
      if (choice?.dimension) {
        setState((before) => addDimension(before, choice.dimension!, limits.dimensions));
      }
    } else {
      const choice = measureChoices(info).find((one) => one.key === key);
      if (choice?.measure) {
        setState((before) => addMeasure(before, choice.measure!, limits.measures));
      }
    }
  }

  function chooseTable(table: string) {
    setState((before) => ({
      ...before,
      system: { table, columns: systemColumns(system, table) },
      order: null,
      chart: { ...before.chart, axis: "", colours: {} },
    }));
  }

  async function save() {
    if (!body || !state.dataset) {
      return;
    }
    setBusy(true);
    setProblems([]);
    setNotice(undefined);
    const request = { name: state.name, scope: state.scope, definition: body, version: state.version };
    const outcome = state.id
      ? await changeReport(application, state.id, request)
      : await createReport(application, request, templateId);
    setBusy(false);
    if (!outcome.ok) {
      // The person's work stays exactly as it is; only the words are added.
      setProblems(refusalLines(outcome.failure));
      return;
    }
    const saved = outcome.data.data;
    const next = fromView(
      saved,
      info?.kind === "OBJECT" ? (info.description.fields ?? []) : [],
      systemColumns(system, saved.definition?.systemQuestion?.table),
    );
    setState(next);
    setSnapshot(JSON.stringify(next));
    setNotice("Saved.");
    openedId.current = saved.id;
    onOpened?.(saved.id);
  }

  async function remove(report: ReportDefinitionView): Promise<string | undefined> {
    const outcome = await removeReport(application, report.id ?? "", report.version ?? 0);
    if (!outcome.ok) {
      return outcome.failure.message;
    }
    if (report.id === state.id) {
      setState(emptyState());
      setSnapshot(JSON.stringify(emptyState()));
      setInfo(undefined);
      setSystem(undefined);
      openedId.current = undefined;
      onOpened?.(undefined);
    }
    return undefined;
  }

  const note = asked.collected ? incompleteNote(asked.collected) : null;
  const chosenOrder = columnsOf(state);

  // A closed tab or a reload is warned about while there are choices that are not saved.
  useEffect(() => {
    onDirty?.(dirty);
  }, [dirty, onDirty]);
  useEffect(() => {
    if (!dirty) {
      return;
    }
    const warn = (event: BeforeUnloadEvent) => event.preventDefault();
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [dirty]);

  // The order of the answer belongs to the question and not the chart; it is drawn with the chart's properties.
  const orderBy =
    info && info.kind !== "APPROVAL" && chosenOrder.length > 0 ? (
      <label className="field">
        Order by
        <select
          value={state.order?.column ?? ""}
          onChange={(event) =>
            setState({ ...state, order: event.target.value === "" ? null : { column: event.target.value, descending: state.order?.descending ?? false } })
          }
        >
          <option value="">As the server orders them</option>
          {chosenOrder.map((column) => (
            <option key={column.name} value={column.name}>
              {titles[column.name] ?? column.name}
            </option>
          ))}
        </select>
        {state.order ? (
          <label className="report-inline">
            <input
              type="checkbox"
              checked={state.order.descending}
              onChange={(event) => setState({ ...state, order: { column: state.order!.column, descending: event.target.checked } })}
            />
            <span>Largest first</span>
          </label>
        ) : null}
      </label>
    ) : undefined;

  const saveLabel = state.id ? "Save changes" : "Save report";
  const canSave = canBuild && Boolean(state.dataset) && (!systemMode || Boolean(state.system?.table));

  return (
    <div className="stack builder-frame" data-testid="report-builder">
      <div className="report-bar">
        {onBack ? (
          leaving ? (
            <span className="inline-confirm" role="group" aria-label="Discard the changes?">
              Discard your changes?
              <button type="button" className="button button-danger" onClick={onBack}>
                Yes, discard
              </button>
              <button type="button" className="link-button" onClick={() => setLeaving(false)}>
                Keep editing
              </button>
            </span>
          ) : (
            <button type="button" className="link-button report-back" onClick={() => (dirty ? setLeaving(true) : onBack())}>
              <span aria-hidden="true">‹ </span>Reports
            </button>
          )
        ) : null}
        {state.dataset ? (
          <>
            <label className="field">
              Name
              <input type="text" value={state.name} maxLength={80} onChange={(event) => setState({ ...state, name: event.target.value })} />
            </label>
            <label className="field">
              Who sees it
              <select value={state.scope} onChange={(event) => setState({ ...state, scope: event.target.value === "SHARED" ? "SHARED" : "PERSONAL" })}>
                <option value="PERSONAL">Only me</option>
                <option value="SHARED" disabled={!canShare}>
                  Everyone who may read it
                </option>
              </select>
            </label>
          </>
        ) : null}
        <div className="report-bar-tools">
          {dirty ? (
            <span className="badge" data-testid="unsaved">
              Unsaved changes
            </span>
          ) : null}
          {canBuild && state.id ? (
            <button type="button" className="button button-danger" onClick={() => setRemoving(true)}>
              Remove
            </button>
          ) : null}
          {canSave ? (
            <button type="button" className="button" disabled={busy} onClick={() => void save()}>
              {saveLabel}
            </button>
          ) : null}
        </div>
      </div>
      {removing && state.id ? (
        <p className="inline-confirm" role="group" aria-label="Remove this report?">
          Remove this report for good?
          <button
            type="button"
            className="button button-danger"
            onClick={async () => {
              const words = await remove({ id: state.id, version: state.version, name: state.name });
              setRemoving(false);
              if (words) {
                setProblems([words]);
              }
            }}
          >
            Yes, remove
          </button>
          <button type="button" className="link-button" onClick={() => setRemoving(false)}>
            Keep it
          </button>
        </p>
      ) : null}
      {problems.length > 0 ? (
        <ul className="form-message" role="alert" data-testid="report-problems">
          {problems.map((line) => (
            <li key={line}>{line}</li>
          ))}
        </ul>
      ) : null}
      {notice ? (
        <p role="status" className="hint">
          {notice}
        </p>
      ) : null}
      <div className="report-panes">
        <section className="report-pane report-pane-fields" aria-label="Fields">
          <FieldsPane
            application={application}
            state={state}
            info={info}
            system={systemMode ? system : undefined}
            sources={sources}
            basis={basis}
            titles={titles}
            most={kinds?.maxTextChars ?? 120}
            onBasis={setBasis}
            onChoose={(ref) => void chooseDataset(ref)}
            onAdd={addField}
            onChange={setState}
            onJoinTitles={setJoinTitles}
            systemTables={system ? <SystemTables dataset={system} chosen={state.system?.table} onChoose={chooseTable} /> : null}
          />
        </section>
        <section className="report-pane report-pane-chart" aria-label="Chart">
          {info || (systemMode && system) ? (
            <>
              {info ? (
                <SelectionStrip
                  state={state}
                  info={info}
                  titles={titles}
                  canScale={info.kind === "TEMPLATE"}
                  onChange={setState}
                  onDropField={addField}
                  most={kinds?.maxTextChars ?? 120}
                />
              ) : null}
              {ready ? (
                <>
                  <ReportChart
                    chart={chart}
                    table={asked.collected?.table ?? { columns: [], rows: [] }}
                    titles={titles}
                    notes={note ? [note] : []}
                    missing={asked.collected?.missing}
                    loading={asked.loading && !asked.collected}
                    seriesColours={kinds?.seriesColours}
                  />
                  {asked.failure ? (
                    <p className="hint" role="status">
                      The chart shows the last answer: {refusalLines(asked.failure).join(" ")}
                    </p>
                  ) : null}
                </>
              ) : null}
            </>
          ) : null}
        </section>
        <section className="report-pane report-pane-properties" aria-label="Chart list and properties">
          {(info || systemMode) && kinds ? (
            <>
              <ChartGallery state={shown} kinds={kinds} onChange={setState} />
              <ChartProperties state={shown} kinds={kinds} titles={titles} onChange={setState} order={orderBy} />
            </>
          ) : null}
        </section>
      </div>
    </div>
  );
}

/** The tables of a system dataset: the platform works each one out of what the person may read. A table is chosen, not built. */
function SystemTables({
  dataset,
  chosen,
  onChoose,
}: {
  dataset: SystemDataset;
  chosen: string | undefined;
  onChoose: (table: string) => void;
}) {
  return (
    <section className="stack" aria-label="Tables of the dataset">
      <ul className="report-items" data-testid="system-tables">
        {(dataset.tables ?? []).map((table) => (
          <li key={table.name} className="report-item">
            <button
              type="button"
              className="link-button"
              aria-pressed={chosen === table.name}
              onClick={() => onChoose(table.name ?? "")}
            >
              {table.label ?? table.name}
            </button>
          </li>
        ))}
      </ul>
    </section>
  );
}
