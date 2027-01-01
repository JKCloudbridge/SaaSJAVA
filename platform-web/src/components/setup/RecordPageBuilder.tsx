"use client";

import { useParams, useRouter } from "next/navigation";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { COMMON_TEXT } from "@/components/account/messages";
import { BuilderShell } from "@/components/builder/BuilderShell";
import { Palette, type PaletteItem } from "@/components/builder/Palette";
import { ActionMessages, failureText, useAction, type ActionResult } from "@/components/console/useAction";
import { api } from "@/lib/api/client";
import type { components } from "@/lib/api/generated/schema";
import type { DragPayload } from "@/lib/builder/dragPayload";
import {
  addStripTab,
  attachmentsComponent,
  fillComponent,
  forBuilder,
  hasPart,
  headerComponent,
  insertPart,
  movePart,
  moveStripTab,
  newRecordPage,
  nudgePart,
  partsAt,
  placeKey,
  placeOfKey,
  placesOf,
  removePart,
  stripOf,
  type Place,
} from "@/lib/builder/pageModel";
import { detailsComponent, relatedListComponent, tabComponent, tabForPage, type TabTarget } from "@/lib/builder/pageTabs";
import {
  allComponents,
  emptyRecordPage,
  recordPageDefinitionOf,
  recordPageDraftOf,
  showable,
  type ComponentDraft,
  type RecordPageDraft,
} from "@/lib/builder/recordPageDraft";
import { useFullScreen } from "@/lib/shell/fullScreen";
import { usePublishOpenObject } from "@/lib/shell/objectContext";
import { problemText } from "./objectText";
import { RecordPageCanvas, TABS_GROUP, type Selection } from "./RecordPageCanvas";
import type { Knowledge } from "./RecordPageEditors";
import { PageSettings, SelectedPartSettings, TabsSettings } from "./RecordPageSettings";
import { addToSet, DRAFTED_TEXT, useWorkingSet } from "./workingSet";

type ObjectView = components["schemas"]["ObjectView"];
type FieldView = components["schemas"]["FieldView"];
type LayoutView = components["schemas"]["LayoutView"];
type RecordPageView = components["schemas"]["RecordPageView"];
type AssignmentView = components["schemas"]["RecordPageAssignmentView"];
type ObjectSummary = components["schemas"]["ObjectSummaryView"];
type AbilityInfo = components["schemas"]["AbilityInfo"];
type TabView = components["schemas"]["TabView"];
type CustomPageView = components["schemas"]["CustomPageView"];
type RelationshipView = components["schemas"]["RelationshipView"];

const COLUMNS_ON_A_NEW_LIST = 3;
const NOT_SHARED = "The page was saved, but it is not shown to everyone yet:";

/** A part to place: how to make it once the page's other keys are known, and what to call a tab made for it. */
interface Part {
  make: (page: readonly ComponentDraft[]) => ComponentDraft;
  label: string;
}

/**
 * The record page builder (ADR-0325), over the whole window: every part that can be placed on the left, the page as it
 * will look in the middle, the settings of what is selected on the right. It stays a palette and a canvas (ADR-0132):
 * what a drag or a button means is a pure change of the draft in `pageModel`, and everything a drag does can be done
 * with the keyboard. Save sends one change: the record page (and any tab it needs first), live or into the chosen change
 * set; "Show this page to everyone" adds the object's default assignment to the same save.
 */
export function RecordPageBuilder() {
  const params = useParams<{ objectApiName: string; pageApiName: string }>();
  const objectApiName = params.objectApiName;
  const pageApiName = params.pageApiName;
  const creating = pageApiName === "new";
  const router = useRouter();
  const { id: workingSet } = useWorkingSet();

  const [object, setObject] = useState<ObjectView | undefined>();
  usePublishOpenObject(objectApiName, object?.label);
  const [page, setPage] = useState<RecordPageView | undefined>();
  const [layouts, setLayouts] = useState<LayoutView[]>([]);
  const [objects, setObjects] = useState<ObjectSummary[]>([]);
  const [abilities, setAbilities] = useState<AbilityInfo[]>([]);
  const [tabs, setTabs] = useState<TabView[]>([]);
  const [customPages, setCustomPages] = useState<CustomPageView[]>([]);
  const [children, setChildren] = useState<RelationshipView[]>([]);
  const [others, setOthers] = useState<Record<string, FieldView[]>>({});
  const [failure, setFailure] = useState<string | undefined>();
  const [draft, setDraft] = useState<RecordPageDraft>(emptyRecordPage);
  const [pending, setPending] = useState<Record<string, TabTarget & { page: string }>>({});
  const [baseline, setBaseline] = useState("");
  const [selection, setSelection] = useState<Selection>({ kind: "page" });
  const [target, setTarget] = useState("");
  const [openTab, setOpenTab] = useState(0);
  const [assignments, setAssignments] = useState<AssignmentView[] | undefined>();
  const [draftedChoice, setDraftedChoice] = useState<{ set: string; found: boolean } | undefined>();
  const [everyoneChoice, setEveryoneChoice] = useState<boolean | undefined>();
  const fetching = useRef<Record<string, Promise<FieldView[]>>>({});

  const snapshot = useCallback(
    (what: RecordPageDraft, tabsToMake: Record<string, unknown>) =>
      JSON.stringify([what.name, what.label, what.description, recordPageDefinitionOf(what), Object.keys(tabsToMake)]),
    [],
  );

  const fieldsOfObject = useCallback((name: string): Promise<FieldView[]> => {
    const known = fetching.current[name];
    if (known) {
      return known;
    }
    const request = (async () => {
      try {
        const { data } = await api.GET("/api/v1/metadata/objects/{objectApiName}", {
          params: { path: { objectApiName: name } },
        });
        if (data) {
          setOthers((current) => ({ ...current, [name]: data.data.fields }));
          return data.data.fields;
        }
      } catch {
        // The related list then offers no columns; choosing the object again tries once more.
      }
      delete fetching.current[name];
      return [];
    })();
    fetching.current[name] = request;
    return request;
  }, []);

  const load = useCallback(async () => {
    try {
      const path = { objectApiName };
      const [one, layoutList, objectList, abilityList, tabList, pageList, related, assigned] = await Promise.all([
        api.GET("/api/v1/metadata/objects/{objectApiName}", { params: { path } }),
        api.GET("/api/v1/metadata/objects/{objectApiName}/layouts", { params: { path } }),
        api.GET("/api/v1/metadata/objects"),
        api.GET("/api/v1/abilities"),
        api.GET("/api/v1/metadata/tabs"),
        api.GET("/api/v1/metadata/custom-pages"),
        api.GET("/api/v1/metadata/objects/{objectApiName}/relationships", { params: { path } }),
        api.GET("/api/v1/metadata/objects/{objectApiName}/record-page-assignments", { params: { path } }),
      ]);
      if (!one.data || !layoutList.data) {
        const first = one.data ? layoutList : one;
        setFailure(await failureText(first.error, first.response));
        return;
      }
      setObject(one.data.data);
      setLayouts(layoutList.data.data);
      setObjects(objectList.data?.data ?? []);
      setAbilities(abilityList.data?.data ?? []);
      setTabs(tabList.data?.data ?? []);
      setCustomPages(pageList.data?.data ?? []);
      setChildren(related.data?.data.children ?? []);
      // Not readable: the builder then offers nothing about who sees the page.
      setAssignments(assigned.data?.data);
      if (creating) {
        const fresh = newRecordPage();
        setDraft(fresh);
        setPending({});
        setBaseline(snapshot(fresh, {}));
        return;
      }
      const found = await api.GET("/api/v1/metadata/objects/{objectApiName}/record-pages/{pageApiName}", {
        params: { path: { objectApiName, pageApiName } },
      });
      if (!found.data) {
        setFailure(await failureText(found.error, found.response));
        return;
      }
      const view = found.data.data;
      const built = forBuilder(recordPageDraftOf(view));
      setPage(view);
      setDraft(built);
      setPending({});
      setBaseline(snapshot(built, {}));
      setFailure(undefined);
      allComponents(built.components)
        .filter((component) => component.object)
        .forEach((component) => void fieldsOfObject(component.object));
    } catch {
      setFailure(COMMON_TEXT.network);
    }
  }, [objectApiName, pageApiName, creating, snapshot, fieldsOfObject]);

  useEffect(() => {
    void Promise.resolve().then(load);
  }, [load]);

  // A change set may already say who sees which page; the builder then does not add that on its own.
  useEffect(() => {
    if (!workingSet) {
      return;
    }
    let current = true;
    void (async () => {
      try {
        const { data } = await api.GET("/api/v1/metadata/change-sets/{id}", { params: { path: { id: workingSet } } });
        if (current) {
          const found = (data?.data.changes ?? []).some(
            (change) => change.objectApiName === objectApiName && change.kind.endsWith("_RECORD_PAGE_ASSIGNMENT"),
          );
          setDraftedChoice({ set: workingSet, found });
        }
      } catch {
        // Not readable: the server still refuses a second default when the set is checked.
      }
    })();
    return () => {
      current = false;
    };
  }, [workingSet, objectApiName]);

  const reload = useCallback(async () => {
    if (!creating) {
      await load();
    }
  }, [creating, load]);
  const { busy, notice, problem, act } = useAction(reload);

  useFullScreen(Boolean(object && !object.managedBy && !failure), true);

  const fields = useMemo(() => (object ? showable(object) : []), [object]);
  const tabLabels = useMemo(() => new Map(tabs.map((tab) => [tab.apiName, tab.label])), [tabs]);
  const labelOfTab = useCallback(
    (apiName: string) =>
      tabLabels.get(apiName) ?? Object.values(pending).find((one) => one.apiName === apiName)?.label,
    [tabLabels, pending],
  );
  const dirty = baseline !== "" && snapshot(draft, pending) !== baseline;
  const listHref = `/setup/objects/${encodeURIComponent(objectApiName)}?section=record-pages`;
  const addressOf = (apiName: string) =>
    `/setup/objects/${encodeURIComponent(objectApiName)}/record-pages/${encodeURIComponent(apiName)}`;

  if (failure) {
    return (
      <p className="form-message" role="alert" data-testid="record-page-builder-failed">
        {failure}
      </p>
    );
  }
  if (!object) {
    return <p aria-live="polite">Loading…</p>;
  }
  if (object.managedBy) {
    return <p className="hint">The records of this object belong to the platform, so it has no record pages.</p>;
  }

  const strip = stripOf(draft);
  const shownTab = Math.min(openTab, Math.max(strip.length - 1, 0));
  // Where a part from the list goes: a place outside the tabs when one was chosen and the page still has it, else the
  // open tab, so that it is never a tab that is not on the screen.
  const chosen = placesOf(draft).find((one) => one.area !== "tab" && placeKey(one) === target);
  const targetPlace: Place = chosen ?? (strip.length > 0 ? { area: "tab", tab: shownTab } : { area: "above" });

  const everyoneNow = assignments?.find((one) => one.profileId == null && one.recordType == null);
  const ownChoice = page !== undefined && (assignments ?? []).some((one) => one.recordPage === page.apiName);
  const inSet = workingSet !== undefined && draftedChoice?.set === workingSet && draftedChoice.found;
  const mayShowToEveryone = assignments !== undefined && everyoneNow === undefined;
  const showToEveryone = mayShowToEveryone && (everyoneChoice ?? (!ownChoice && !inSet));

  const know: Knowledge = {
    fields,
    abilities,
    objects,
    // The TAB part picks from custom page tabs only; object tabs open lists and belong in an application.
    tabs: tabs.filter((tab) => tab.definition.kind !== "OBJECT"),
    fieldsOf: (name) => (name === objectApiName ? object.fields : (others[name] ?? [])),
    ensure: (name) => void fieldsOfObject(name),
  };

  /** The part a chip of the list stands for. A related list reads the fields of the other object for its columns. */
  async function partFor(key: string): Promise<Part | undefined> {
    const rest = key.slice(key.indexOf(":") + 1);
    if (key === "std:header") {
      return { make: headerComponent, label: "Header" };
    }
    if (key === "std:details") {
      return { make: detailsComponent, label: "Details" };
    }
    if (key === "std:attachments") {
      return { make: attachmentsComponent, label: "Attachments" };
    }
    if (key.startsWith("fill:")) {
      const label = object?.fillTabs?.find((one) => one.key === rest)?.label ?? rest;
      return { make: (page) => fillComponent(page, rest), label };
    }
    if (key.startsWith("related:")) {
      const relationship = children[Number(rest)];
      if (!relationship) {
        return undefined;
      }
      const known = await fieldsOfObject(relationship.childObject);
      const columns = showable({ fields: known })
        .filter((field) => field.apiName !== relationship.field)
        .slice(0, COLUMNS_ON_A_NEW_LIST)
        .map((field) => field.apiName);
      return { make: (page) => relatedListComponent(page, relationship, columns), label: relationship.listLabel };
    }
    if (key.startsWith("tab:")) {
      return { make: (page) => tabComponent(page, rest), label: labelOfTab(rest) ?? rest };
    }
    if (key.startsWith("page:")) {
      const custom = customPages.find((one) => one.apiName === rest);
      if (!custom) {
        return undefined;
      }
      const shown = tabForPage(custom, tabs);
      if (!shown.existing) {
        setPending((current) => ({ ...current, [shown.apiName]: { ...shown, page: custom.apiName } }));
      }
      return { make: (page) => tabComponent(page, shown.apiName), label: shown.label };
    }
    return undefined;
  }

  /** A chip placed: into a place (before the part at `at`), or into a tab of its own. */
  async function addFromList(key: string, place: Place | "new-tab", at?: number) {
    const part = await partFor(key);
    if (!part) {
      return;
    }
    if (place === "new-tab" && key !== "std:header") {
      setDraft((current) => {
        const made = addStripTab(current, part.label);
        return insertPart(made, { area: "tab", tab: stripOf(made).length - 1 }, part.make(made.components));
      });
      setOpenTab(strip.length);
      return;
    }
    // The header has one place of its own, whatever the list is aimed at.
    const to: Place = key === "std:header" ? { area: "header" } : (place as Place);
    setDraft((current) => insertPart(current, to, part.make(current.components), at));
  }

  /** The key of the part a drag from the canvas carries. */
  function draggedKey(payload: DragPayload): string | undefined {
    if (payload.origin !== "canvas") {
      return undefined;
    }
    const from = placeOfKey(payload.group);
    return from ? partsAt(draft, from)[payload.index]?.key : undefined;
  }

  function dropAt(place: Place, payload: DragPayload, at?: number) {
    if (payload.origin === "palette") {
      void addFromList(payload.key, place, at);
      return;
    }
    const key = draggedKey(payload);
    if (key) {
      setDraft((current) => movePart(current, key, place, at));
    }
  }

  function dropOnTab(tab: number, payload: DragPayload) {
    if (payload.origin === "canvas" && payload.group === TABS_GROUP) {
      setDraft((current) => moveStripTab(current, payload.index, tab));
      setOpenTab(tab);
      return;
    }
    setOpenTab(tab);
    dropAt({ area: "tab", tab }, payload);
  }

  function dropOnNewTab(payload: DragPayload) {
    if (payload.origin === "palette") {
      void addFromList(payload.key, "new-tab");
      return;
    }
    const key = draggedKey(payload);
    if (key) {
      setDraft((current) => {
        const made = addStripTab(current);
        return movePart(made, key, { area: "tab", tab: stripOf(made).length - 1 });
      });
      setOpenTab(strip.length);
    }
  }

  function save() {
    const neededTabs = new Set(
      allComponents(draft.components)
        .filter((component) => component.type === "TAB")
        .map((component) => component.tab),
    );
    const toMake = Object.values(pending).filter((one) => neededTabs.has(one.apiName));
    const definition = recordPageDefinitionOf(draft);
    const saved = snapshot(draft, {});

    async function assign(recordPage: string) {
      const request = { recordPage };
      const result = workingSet
        ? await addToSet(workingSet, {
            kind: "CREATE_RECORD_PAGE_ASSIGNMENT",
            objectApiName,
            createRecordPageAssignment: request,
          })
        : await api.POST("/api/v1/metadata/objects/{objectApiName}/record-page-assignments", {
            params: { path: { objectApiName } },
            body: request,
          });
      if (result.response.ok && workingSet) {
        setDraftedChoice({ set: workingSet, found: true });
        setEveryoneChoice(undefined);
      }
      return result;
    }

    function refused(error: unknown, response: Response): ActionResult {
      return { error, response, problem: problemText(error, response) };
    }

    function notShared(error: unknown, response: Response): ActionResult {
      return { error, response, problem: `${NOT_SHARED} ${problemText(error, response)}` };
    }

    void act(async (): Promise<ActionResult> => {
      for (const made of toMake) {
        const request = {
          name: made.name,
          label: made.label,
          description: "",
          definition: { kind: "CUSTOM" as const, customPage: made.page },
        };
        const result = workingSet
          ? await addToSet(workingSet, { kind: "CREATE_TAB", createTab: request })
          : await api.POST("/api/v1/metadata/tabs", { body: request });
        if (!result.response.ok) {
          return refused(result.error, result.response);
        }
        setPending((current) => {
          const { [made.apiName]: _made, ...rest } = current;
          void _made;
          return rest;
        });
      }

      if (page) {
        const update = { label: draft.label, description: draft.description, definition, version: page.version };
        if (workingSet) {
          const drafted = await addToSet(workingSet, {
            kind: "UPDATE_RECORD_PAGE",
            objectApiName,
            itemApiName: page.apiName,
            updateRecordPage: update,
          });
          if (!drafted.response.ok) {
            return refused(drafted.error, drafted.response);
          }
          if (showToEveryone) {
            const shared = await assign(page.apiName);
            if (!shared.response.ok) {
              return notShared(shared.error, shared.response);
            }
          }
          setBaseline(saved);
          return { response: drafted.response, text: DRAFTED_TEXT };
        }
        const result = await api.PUT("/api/v1/metadata/objects/{objectApiName}/record-pages/{pageApiName}", {
          params: { path: { objectApiName, pageApiName: page.apiName } },
          body: update,
        });
        if (!result.response.ok || !result.data) {
          return refused(result.error, result.response);
        }
        // The next save must carry the new version, also when what follows is refused.
        setPage(result.data.data);
        setBaseline(saved);
        if (showToEveryone) {
          const shared = await assign(page.apiName);
          if (!shared.response.ok) {
            return notShared(shared.error, shared.response);
          }
        }
        if (creating) {
          router.replace(addressOf(page.apiName));
        }
        return { response: result.response, text: "The record page was saved." };
      }

      const request = { name: draft.name, label: draft.label, description: draft.description, definition };
      if (workingSet) {
        const drafted = await addToSet(workingSet, {
          kind: "CREATE_RECORD_PAGE",
          objectApiName,
          createRecordPage: request,
        });
        if (!drafted.response.ok) {
          return refused(drafted.error, drafted.response);
        }
        setBaseline(saved);
        if (showToEveryone) {
          // The platform adds the ending to a name an organization chose.
          const shared = await assign(`${draft.name}__c`);
          if (!shared.response.ok) {
            return notShared(shared.error, shared.response);
          }
        }
        router.replace(listHref);
        return { response: drafted.response, text: DRAFTED_TEXT };
      }
      const result = await api.POST("/api/v1/metadata/objects/{objectApiName}/record-pages", {
        params: { path: { objectApiName } },
        body: request,
      });
      if (!result.response.ok || !result.data) {
        return refused(result.error, result.response);
      }
      setBaseline(saved);
      if (showToEveryone) {
        const shared = await assign(result.data.data.apiName);
        if (!shared.response.ok) {
          // The page exists now: saving again changes it, it does not make a second one.
          setPage(result.data.data);
          return notShared(shared.error, shared.response);
        }
      }
      router.replace(addressOf(result.data.data.apiName));
      return { response: result.response, text: "The record page was added." };
    });
  }

  const categories = [
    {
      id: "parts",
      label: "Parts",
      empty: "Nothing to add.",
      items: [
        {
          key: "std:header",
          label: "Header",
          title: "The title and highlighted fields",
          used: hasPart(draft, "HEADER"),
        },
        { key: "std:details", label: "Details", title: "The details of the layout" },
        {
          key: "std:attachments",
          label: "Attachments",
          title: "The files of the record",
          used: hasPart(draft, "ATTACHMENTS"),
        },
        ...(object.fillTabs ?? []).map((one) => ({ key: `fill:${one.key}`, label: one.label, title: `The form filled in under ${one.label}` })),
      ] satisfies PaletteItem[],
    },
    {
      id: "related",
      label: "Related lists",
      empty: "No other object links to this one.",
      items: children.map((relationship, index) => ({
        key: `related:${index}`,
        label: relationship.listLabel,
        title: `${relationship.listLabel}: ${relationship.childObject} records linked through ${relationship.field}`,
      })),
    },
    {
      id: "tabs",
      label: "Tabs of the organization",
      empty: "The organization has made no tab yet.",
      // A record page shows custom page tabs only; an object tab opens a list, so it belongs in an application.
      items: know.tabs.map((tab) => ({ key: `tab:${tab.apiName}`, label: tab.label, title: tab.apiName })),
    },
    {
      id: "pages",
      label: "Custom pages",
      empty: "The organization has no custom page yet.",
      items: customPages.map((custom) => {
        const shown = tabForPage(custom, tabs);
        return {
          key: `page:${custom.apiName}`,
          label: custom.label,
          title: shown.existing
            ? `${custom.label}: shown through the tab ${shown.label}`
            : `${custom.label}: a tab is made for it when you save`,
        };
      }),
    },
  ];

  const selected = selection.kind === "part" && allComponents(draft.components).some((one) => one.key === selection.key);

  return (
    <BuilderShell
      testId="record-page-builder"
      crumbs={[
        { label: "Object settings", href: "/setup/objects" },
        { label: object.label, href: `/setup/objects/${encodeURIComponent(objectApiName)}?section=fields` },
        { label: "Record pages", href: listHref },
        { label: creating ? "New record page" : (draft.label || pageApiName) },
      ]}
      title={creating ? "New record page" : draft.label || pageApiName}
      backHref={listHref}
      dirty={dirty}
      busy={busy}
      saveLabel={creating && !page ? "Add the record page" : "Save the record page"}
      onSave={save}
    >
      <ActionMessages notice={notice} problem={problem} testId="record-page-builder" />
      <div className="report-bar" data-testid="page-audience">
        {mayShowToEveryone ? (
          <label>
            <input
              type="checkbox"
              checked={showToEveryone}
              onChange={(event) => setEveryoneChoice(event.target.checked)}
            />{" "}
            Show this page to everyone
          </label>
        ) : null}
        {everyoneNow && page?.apiName === everyoneNow.recordPage ? (
          <span>Everyone sees this page: it is the default page of the object.</span>
        ) : null}
        {everyoneNow && page?.apiName !== everyoneNow.recordPage ? (
          <span>
            Everyone sees the page <code>{everyoneNow.recordPage}</code>. Who sees which page is chosen under Record pages.
          </span>
        ) : null}
        {mayShowToEveryone && !showToEveryone ? (
          <span className="hint">
            {inSet
              ? "The change set already says who sees pages of this object."
              : "Otherwise only the people you choose under Record pages see it."}
          </span>
        ) : null}
        {hasPart(draft, "ATTACHMENTS") ? null : (
          <p className="form-message" role="status" data-testid="page-no-attachments">
            This page has no Attachments part, so it will show no files. The files stay stored.
          </p>
        )}
      </div>

      <div className="report-panes page-panes">
        <Palette
          label="All parts"
          categories={categories}
          searchable
          grouped
          onPick={(item) => void addFromList(item.key, targetPlace)}
        />
        <RecordPageCanvas
          draft={draft}
          objectLabel={object.label}
          fields={object.fields}
          layouts={layouts}
          fieldsOf={know.fieldsOf}
          labelOfTab={labelOfTab}
          madeOnSave={new Set(Object.keys(pending))}
          selection={selection}
          target={placeKey(targetPlace)}
          openTab={shownTab}
          onSelect={setSelection}
          onTarget={(place) => setTarget(placeKey(place))}
          onOpenTab={(tab) => {
            setOpenTab(tab);
            setTarget("");
          }}
          onAddTab={() => {
            setDraft((current) => addStripTab(current));
            setOpenTab(strip.length);
            setTarget("");
            setSelection({ kind: "tabs" });
          }}
          onDropAt={dropAt}
          onDropOnTab={dropOnTab}
          onDropOnNewTab={dropOnNewTab}
          onNudge={(key, delta) => setDraft((current) => nudgePart(current, key, delta))}
          onRemove={(key) => {
            setDraft((current) => removePart(current, key));
            if (selection.kind === "part" && selection.key === key) {
              setSelection({ kind: "page" });
            }
          }}
        />
        <aside className="report-pane card page-settings" aria-label="Settings" data-testid="page-settings">
          {selection.kind === "page" || (selection.kind === "part" && !selected) ? null : (
            <button type="button" className="link-button" onClick={() => setSelection({ kind: "page" })}>
              Back to the page&apos;s settings
            </button>
          )}
          {selection.kind === "tabs" ? (
            <TabsSettings draft={draft} onDraft={setDraft} know={know} onOpenTab={setOpenTab} />
          ) : selection.kind === "part" && selected ? (
            <SelectedPartSettings
              draft={draft}
              onDraft={setDraft}
              know={know}
              partKey={selection.key}
              labelOfTab={labelOfTab}
              onMoved={(key) => {
                setTarget(key);
                const place = placeOfKey(key);
                if (place?.area === "tab") {
                  setOpenTab(place.tab);
                }
              }}
              onRemove={() => setSelection({ kind: "page" })}
            />
          ) : (
            <PageSettings
              draft={draft}
              onDraft={setDraft}
              know={know}
              layouts={layouts}
              apiName={page?.apiName}
            />
          )}
        </aside>
      </div>
    </BuilderShell>
  );
}
