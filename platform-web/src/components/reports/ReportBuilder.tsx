"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { BuilderShell } from "@/components/builder/BuilderShell";
import { Palette, type PaletteCategory } from "@/components/builder/Palette";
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
import type { ReportChartKinds, ReportDatasetEntry, ReportDefinitionView, SystemDataset } from "@/lib/reports/types";
import { useCollected } from "@/lib/reports/useCollected";
import { AddedTemplate } from "./AddedTemplate";
import { ChartProperties } from "./ChartProperties";
import { ChosenFields } from "./ChosenFields";
import { ConditionsEditor } from "./ConditionsEditor";
import { OpenReportDialog } from "./OpenReportDialog";
import { ReportChart } from "./ReportChart";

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

type TemplateRow = { id: string; name?: string; number?: string };

interface Sources {
  entries: ReportDatasetEntry[];
  templates: TemplateRow[];
}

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
  onOpened,
  delay = 250,
}: {
  application: string;
  /** A saved report to open at the start. */
  reportId?: string;
  /** Told when a report is opened, saved for the first time or left, so the address can follow. */
  onOpened?: (id: string | undefined) => void;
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
  const [opening, setOpening] = useState(false);
  const [removing, setRemoving] = useState(false);
  const [fieldsOpen, setFieldsOpen] = useState(true);
  const [propertiesOpen, setPropertiesOpen] = useState(true);
  // The report on screen: an address that names it does not open it again (that would drop what was chosen since).
  const openedId = useRef<string | undefined>(undefined);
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

  async function chooseDataset(ref: DatasetRef) {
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
      onOpened?.(undefined);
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
    onOpened?.(undefined);
  }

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

  const fieldCategories: PaletteCategory[] = useMemo(() => {
    if (!info) {
      return [];
    }
    return [
      {
        id: "dimensions",
        label: "Dimensions",
        empty: "This dataset has nothing to group by.",
        items: dimensionChoices(info).map((choice) => ({
          key: `d:${choice.key}`,
          label: choice.label,
          title: choice.title,
          used: state.dimensions.some((one) => one.field === choice.dimension?.field),
        })),
      },
      {
        id: "measures",
        label: "Measures",
        empty: "This dataset has nothing to total.",
        items: measureChoices(info).map((choice) => ({ key: `m:${choice.key}`, label: choice.label, title: choice.title })),
      },
    ];
  }, [info, state.dimensions]);

  function addField(zone: "dimensions" | "measures", key: string) {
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

  function fresh() {
    const blank = emptyState();
    setState(blank);
    setSnapshot(JSON.stringify(blank));
    setInfo(undefined);
    setSystem(undefined);
    setProblems([]);
    setNotice(undefined);
    openedId.current = undefined;
    onOpened?.(undefined);
  }

  const note = asked.collected ? incompleteNote(asked.collected) : null;
  const chosenOrder = columnsOf(state);

  return (
    <BuilderShell
      crumbs={[{ label: "Reports", href: "/reports" }, { label: state.name || "New report" }]}
      title={state.name || "Report builder"}
      backHref="/"
      dirty={dirty}
      busy={busy}
      saveLabel={state.id ? "Save changes" : "Save report"}
      onSave={() => void save()}
      canSave={canBuild && Boolean(state.dataset) && (!systemMode || Boolean(state.system?.table))}
      testId="report-builder"
      actions={
        <>
          {canBuild ? (
            <button type="button" className="button button-secondary" onClick={fresh}>
              New report
            </button>
          ) : null}
          <button type="button" className="button button-secondary" onClick={() => setOpening(true)}>
            Open a report
          </button>
          {canBuild && state.id ? (
            <button type="button" className="button button-danger" onClick={() => setRemoving(true)}>
              Remove
            </button>
          ) : null}
        </>
      }
    >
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
      {opening ? (
        <OpenReportDialog
          application={application}
          canBuild={canBuild}
          onClose={() => setOpening(false)}
          onOpen={(report) => {
            setOpening(false);
            void start(report);
          }}
          onRemove={remove}
        />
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
      <div className="report-panes" data-fields={fieldsOpen} data-properties={propertiesOpen}>
        <section className="report-pane report-pane-fields" aria-label="Fields">
          <button type="button" className="link-button" aria-expanded={fieldsOpen} onClick={() => setFieldsOpen((open) => !open)}>
            {fieldsOpen ? "Hide fields" : "Fields"}
          </button>
          {fieldsOpen ? (
            <>
              <DatasetPicker
                sources={sources}
                basis={basis}
                onBasis={setBasis}
                current={state.dataset}
                onChoose={(ref) => void chooseDataset(ref)}
              />
              {systemMode && system ? (
                <SystemTables dataset={system} chosen={state.system?.table} onChoose={chooseTable} />
              ) : info ? (
                <>
                  <Palette
                    label="Fields of the dataset"
                    categories={fieldCategories}
                    searchable
                    onPick={(item, category) => addField(category === "dimensions" ? "dimensions" : "measures", item.key.slice(2))}
                  />
                  {info.kind === "TEMPLATE" ? (
                    <AddedTemplate
                      application={application}
                      state={state}
                      templates={sources?.templates ?? []}
                      onChange={setState}
                      onTitles={setJoinTitles}
                    />
                  ) : null}
                </>
              ) : (
                <p className="hint">Choose what the report is built on.</p>
              )}
            </>
          ) : null}
        </section>
        <section className="report-pane report-pane-chart" aria-label="Chart">
          {info || (systemMode && system) ? (
            <>
              <div className="report-saveas">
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
              </div>
              {info ? (
                <ChosenFields
                  state={state}
                  info={info}
                  titles={titles}
                  canScale={info.kind === "TEMPLATE"}
                  onChange={setState}
                  onDropField={(zone, key) => addField(zone, key)}
                />
              ) : null}
              {!ready ? (
                <p className="hint">{systemMode ? "Choose a table to see the chart." : "Add at least one measure to see the chart."}</p>
              ) : (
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
                  <p className="hint">The numbers count only what you may read.</p>
                  {asked.failure ? (
                    <p className="hint" role="status">
                      The chart shows the last answer: {refusalLines(asked.failure).join(" ")}
                    </p>
                  ) : null}
                </>
              )}
            </>
          ) : (
            <p className="hint">Choose a dataset on the left, or open a saved report.</p>
          )}
        </section>
        <section className="report-pane report-pane-properties" aria-label="Chart properties">
          <button type="button" className="link-button" aria-expanded={propertiesOpen} onClick={() => setPropertiesOpen((open) => !open)}>
            {propertiesOpen ? "Hide properties" : "Properties"}
          </button>
          {propertiesOpen && (info || systemMode) && kinds ? (
            <>
              <ChartProperties state={shown} kinds={kinds} titles={titles} onChange={setState} />
              {info ? <ConditionsEditor state={state} info={info} onChange={setState} /> : null}
              {info && info.kind !== "APPROVAL" && chosenOrder.length > 0 ? (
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
              ) : null}
            </>
          ) : null}
        </section>
      </div>
    </BuilderShell>
  );
}

type Basis = "TEMPLATE" | "OBJECT" | "APPROVAL" | "SYSTEM";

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
      <p className="hint">These tables are worked out from what you may read. Choose one to draw.</p>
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

/** What the report stands on: the values a template's labels keep, the records of an object, its approval requests, or a system table. */
function DatasetPicker({
  sources,
  basis,
  onBasis,
  current,
  onChoose,
}: {
  sources: Sources | undefined;
  basis: Basis;
  onBasis: (basis: Basis) => void;
  current: DatasetRef | null;
  onChoose: (ref: DatasetRef) => void;
}) {
  const objects = (sources?.entries ?? []).filter((entry) => entry.kind === "OBJECT");
  const hasTemplates = (sources?.entries ?? []).some((entry) => entry.kind === "TEMPLATE");
  const hasApprovals = (sources?.entries ?? []).some((entry) => entry.kind === "APPROVAL");
  const systems = (sources?.entries ?? []).filter((entry) => entry.kind === "SYSTEM");
  const value = current ? (current.kind === "TEMPLATE" ? current.templateId : current.object) : "";
  return (
    <div className="stack report-dataset">
      <label className="field">
        Built on
        <select value={basis} onChange={(event) => onBasis(event.target.value as typeof basis)}>
          {hasTemplates ? <option value="TEMPLATE">The values the labels of a template keep</option> : null}
          <option value="OBJECT">The records of an object</option>
          {hasApprovals ? <option value="APPROVAL">The approval requests of an object</option> : null}
          {systems.length > 0 ? <option value="SYSTEM">A table the platform works out</option> : null}
        </select>
      </label>
      <label className="field">
        {basis === "TEMPLATE" ? "Template" : basis === "SYSTEM" ? "Tables of" : "Object"}
        <select
          value={current?.kind === basis ? value : ""}
          onChange={(event) => {
            const chosen = event.target.value;
            if (chosen === "") {
              return;
            }
            onChoose(basis === "TEMPLATE" ? { kind: "TEMPLATE", templateId: chosen } : { kind: basis, object: chosen });
          }}
        >
          <option value="">Choose…</option>
          {basis === "TEMPLATE"
            ? (sources?.templates ?? []).map((template) => (
                <option key={template.id} value={template.id}>
                  {[template.number, template.name].filter(Boolean).join(" ") || template.id}
                </option>
              ))
            : (basis === "SYSTEM" ? systems : objects).map((entry) => (
                <option key={entry.id} value={entry.id}>
                  {entry.label}
                </option>
              ))}
        </select>
      </label>
    </div>
  );
}
