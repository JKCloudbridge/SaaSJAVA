"use client";

import { useRecordObjects } from "./objects";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useEffect, useMemo, useState } from "react";
import { Modal } from "@/components/ui/Modal";
import { StartFillIn } from "./StartFillIn";
import { ListPage, type ListColumn } from "@/components/ui/lists/ListPage";
import { useListViews } from "@/components/ui/lists/useListViews";
import { Tag } from "@/components/ui/lists/Tag";
import { useListRoute } from "@/components/ui/lists/useListRoute";
import { fillStatusTag } from "@/lib/sheets/fillTags";
import { AddressFilterNote } from "./AddressFilterNote";
import { addressSlice, SLICE_KEYS, sliceKey } from "./addressSlice";
import { FillInDetail } from "./FillInDetail";
import {
  fillInsHref,
  fillStatusParam,
  fillStatusParamWords,
  queryFillIns,
  startFillIn,
  useFillInOptions,
  type FillInRow,
} from "./fillIns";
import { revisionNumber } from "@/lib/sheets/revision";
import { useApplication } from "./application";

const TONES = { active: "ok", draft: "on", review: "on", done: "quiet", stopped: "error" } as const;

/**
 * The page of the "Fill-ins" entry (Functional track FF1, ADR-0192): the fill-ins the member may see, newest first, with
 * the status of each, one search box, a click on a header to order the whole result, a view menu, and one fill-in opened
 * in the same pane. A person sees their own; a person who
 * may view every fill-in sees all of them. The list never carries the cells, and "Show more" continues from the last
 * fill-in seen, never from a count, so it is as quick at the thousandth as at the first. A fill-in is started from its
 * template, not here.
 *
 * <p>It asks the API for everything and decides nothing. A link from a template narrows the list to that template
 * (`?template=`); the narrowing is the API's filter, not a rule of the screen. The search, the order, the filter and the
 * columns belong to the view in use (`useListViews`, UI3A) and are answered by the server for the whole result.
 */
export function FillInsPage() {
  return (
    <Suspense fallback={null}>
      <FillInsList />
    </Suspense>
  );
}

type Loaded =
  | { status: "loading" }
  | { status: "ready"; rows: FillInRow[]; next?: string }
  | { status: "failed"; message: string };

function when(iso: string | null | undefined): string {
  return iso ? new Date(iso).toLocaleString() : "";
}

/**
 * The list of fill-ins. As a page it opens a row in the same pane; as the "Fill-ins" tab of one template (`embedded`) it
 * has no title band, links each row to the fill-in's own address, and puts "Start a fill-in" where New is when the API
 * says a fill-in can be started on the version in use.
 */
export function FillInsList({ templateId: given, embedded = false }: { templateId?: string; embedded?: boolean }) {
  const application = useApplication();
  const objects = useRecordObjects();
  const route = useListRoute({ keep: ["template", "status", ...SLICE_KEYS] });
  const params = useSearchParams();
  const router = useRouter();
  const templateId = given ?? params?.get("template") ?? "";
  // A tile of the home page opens the list narrowed to one status (FA9); only the statuses the server knows count.
  const status = embedded ? "" : fillStatusParam(params?.get("status"));
  // The tiles of the Management Core home page narrow the list by month, plant, result and step (MC3, ADR-0262).
  const sliceText = params?.toString() ?? "";
  const slice = useMemo(() => (embedded ? addressSlice(null) : addressSlice(new URLSearchParams(sliceText))), [embedded, sliceText]);
  const sliceId = sliceKey(slice);
  const options = useFillInOptions(embedded ? templateId : "", 0);
  const [startMessage, setStartMessage] = useState<string | undefined>();
  const [starting, setStarting] = useState(false);
  const [result, setResult] = useState<{ key: string; loaded: Loaded } | null>(null);
  const [more, setMore] = useState(false);

  const views = useListViews({
    objectApiName: objects.fill,
    displayable: ["status"],
    defaults: ["status"],
    primaryField: "name",
    allLabel: "All fill-ins",
  });
  const request = views.request;
  const key = `${templateId}|${status}|${sliceId}|${views.requestKey}`;
  const loaded: Loaded = result && result.key === key ? result.loaded : { status: "loading" };

  useEffect(() => {
    if ((!embedded && route.openId) || !views.ready) {
      return;
    }
    let live = true;
    void queryFillIns(request, templateId, undefined, status, slice).then((outcome) => {
      if (live) {
        setResult({
          key,
          loaded: outcome.ok
            ? { status: "ready", rows: outcome.data.rows, next: outcome.data.nextCursor ?? undefined }
            : { status: "failed", message: outcome.failure.message },
        });
      }
    });
    return () => {
      live = false;
    };
  }, [request, templateId, status, slice, key, route.openId, embedded, views.ready]);

  const showMore = async () => {
    if (loaded.status !== "ready" || !loaded.next) {
      return;
    }
    setMore(true);
    const outcome = await queryFillIns(request, templateId, loaded.next, status, slice);
    setMore(false);
    setResult({
      key,
      loaded: outcome.ok
        ? { status: "ready", rows: [...loaded.rows, ...outcome.data.rows], next: outcome.data.nextCursor ?? undefined }
        : { status: "failed", message: outcome.failure.message },
    });
  };

  const [startOpen, setStartOpen] = useState(false);
  // An application that asks for one fill-in each month for each plant asks which plant and month first (MC2A).
  const monthly = options.status === "ready" && options.options.monthly;
  const start = async () => {
    if (monthly) {
      setStartMessage(undefined);
      setStartOpen(true);
      return;
    }
    setStarting(true);
    setStartMessage(undefined);
    const outcome = await startFillIn(templateId);
    setStarting(false);
    if (outcome.ok) {
      router.push(fillInsHref(outcome.data.fillId, application));
      return;
    }
    setStartMessage(outcome.failure.message);
  };
  const canStart = embedded && options.status === "ready" && options.options.canStart;
  // The server says why a fill-in cannot be started (for example the template is view only): the button stays, greyed out.
  const cannotStart =
    embedded && options.status === "ready" && !options.options.canStart ? options.options.reason : undefined;

  if (!embedded && route.openId) {
    return <FillInDetail id={route.openId} onBack={() => route.close()} />;
  }

  const statusColumn: ListColumn<FillInRow> = {
    key: "status",
    header: "Status",
    cell: (row) => {
      const tag = fillStatusTag(row.status);
      return (
        <>
          <Tag tone={TONES[tag.tone]}>{tag.text}</Tag>
          {row.archivedAt ? <Tag tone="quiet">Archived</Tag> : null}
        </>
      );
    },
    kind: "tag",
    sort: (row) => row.status,
  };
  const ready = loaded.status === "ready" ? loaded : undefined;
  return (
    <>
    <ListPage<FillInRow>
      title="Record Control"
      titleControl={views.titleControl}
      remote={views.remote}
      items={ready?.rows}
      failure={loaded.status === "failed" ? loaded.message : undefined}
      rowKey={(row) => row.fillId}
      primaryHeader="Name"
      sortPrimary
      searchLabel="Search fill-ins by name or status"
      primary={(row) => row.name || "Fill-in"}
      primaryExtra={(row) => (row.filledBy ? <span className="hint">{row.filledBy}</span> : null)}
      menu={views.menu}
      columns={[
        { key: "number", header: "Template number", cell: (row) => row.templateNumber || "—" },
        {
          key: "version",
          header: "Revision",
          cell: (row) =>
            row.versionInUse
              ? `Rev ${revisionNumber(row.versionNo)}`
              : `Rev ${revisionNumber(row.versionNo)} (a newer revision is in use)`,
          kind: "muted",
        },
        ...(ready?.rows.some((row) => row.plant || row.period)
          ? [
              { key: "plant", header: "Plant", cell: (row: FillInRow) => row.plantLabel || row.plant || "—" },
              {
                key: "period",
                header: ready?.rows.some((row) => row.period?.startsWith("FY")) ? "Period" : "Month",
                cell: (row: FillInRow) => row.periodLabel || row.period || "—",
                sort: (row: FillInRow) => row.period ?? "",
              },
            ]
          : []),
        { key: "rows", header: "Rows", cell: (row) => String(row.rowCount), kind: "muted" },
        {
          key: "createdAt",
          header: "Started",
          cell: (row) => when(row.createdAt),
          kind: "muted",
          sort: (row) => row.createdAt ?? "",
        },
        {
          key: "sent",
          header: "Sent",
          cell: (row) => when(row.submittedAt) || "Not sent",
          kind: "muted",
        },
        ...(views.columns.includes("status") ? [statusColumn] : []),
      ]}
      embedded={embedded}
      onOpen={embedded ? undefined : (row) => route.open(row.fillId)}
      openHref={embedded ? (row) => fillInsHref(row.fillId, application) : undefined}
      onNew={canStart && !starting ? () => void start() : undefined}
      newLabel="Start a fill-in"
      newAfterSearch
      newDisabledReason={cannotStart}
      notices={
        startMessage ? (
          <p className="form-message" role="alert">
            {startMessage}
          </p>
        ) : status || slice.words.length > 0 ? (
          <AddressFilterNote
            what={[...(status ? [fillStatusParamWords(status)] : []), ...slice.words].join(", ")}
          />
        ) : undefined
      }
      below={
        ready?.next ? (
          <div>
            <button type="button" className="button button-secondary" onClick={() => void showMore()} disabled={more}>
              {more ? "Loading…" : "Show more"}
            </button>
          </div>
        ) : undefined
      }
      emptyText={
        embedded
          ? "No fill-ins on this template yet."
          : templateId
          ? "No fill-in matches."
          : "There are no fill-ins you can see yet. Open a template that is published to you and start one."
      }
      testId="fill-ins-list"
    />
    {views.dialogs}
    {startOpen && options.status === "ready" ? (
      <Modal title="Start a fill-in" onClose={() => setStartOpen(false)}>
        <StartFillIn
          templateId={templateId}
          options={options.options}
          onClose={() => setStartOpen(false)}
          onStarted={(started) => {
            setStartOpen(false);
            router.push(fillInsHref(started.fillId, application));
          }}
        />
      </Modal>
    ) : null}
    </>
  );
}
