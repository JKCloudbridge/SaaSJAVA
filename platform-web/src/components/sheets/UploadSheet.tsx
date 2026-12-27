"use client";

import { useId, useRef, useState } from "react";
import { Modal } from "@/components/ui/Modal";
import { importSpreadsheet, type ImportReport, type SheetOwner, type VersionSummary } from "@/lib/sheets/api";
import {
  changedOnTheWay,
  chartLines,
  embeddedGroups,
  hasWorksheetChoice,
  kindOfFile,
  leftOut,
  placeCount,
  placesWords,
  refusalBeforeSending,
  reportSummary,
  severalTabs,
  tabName,
  tabWords,
  unplacedGroups,
  worksheetWords,
  type FileKind,
} from "@/lib/sheets/upload";
import { sizeWords } from "./VersionList";

export interface UploadSheetProps {
  /** The record the sheet belongs to. */
  owner: SheetOwner;
  /** The words of the button that opens the file chooser. */
  label: string;
  /** True for a sheet that has no version yet: the first version names its rows, which the person is told. */
  firstVersion?: boolean;
  /** The size a file may have, as the API says (the server checks again). */
  maxBytes?: number;
  /** Called with the new draft once it is saved. */
  onSaved(version: VersionSummary): void;
  disabled?: boolean;
  /**
   * True to put the grid of the file in the draft that is held for a change request, in place (FA8): there is still only
   * one draft and it keeps its number.
   */
  replace?: boolean;
}

type Phase =
  | { step: "reading" }
  | { step: "ready"; report: ImportReport }
  | { step: "saving"; report: ImportReport }
  | { step: "failed"; message: string };

/**
 * How many things the person is asked to look at: what was left out, what changed on the way in, and the cells where an
 * embedded file or a check box stood and could not be placed. It only counts what the server's report already says.
 */
function toCheck(report: ImportReport): number {
  return (
    leftOut(report).length +
    changedOnTheWay(report).length +
    placeCount(embeddedGroups(report)) +
    placeCount(unplacedGroups(report))
  );
}

/**
 * Starts a new draft version from a spreadsheet file (UI3B, ADR-0195). The person chooses a file, the server reads it and
 * says what it would give (columns, rows, merged areas, what is left out) without saving anything, and only the person's
 * Save makes the draft. The file is sent as it is and kept nowhere. It draws the server's own words, in the place the
 * server names, and decides nothing: the kind of file and the size are checked here only to spare a long upload; the
 * server checks the bytes again and a refusal is shown as it is.
 */
export function UploadSheet({
  owner,
  label,
  firstVersion = false,
  maxBytes,
  onSaved,
  disabled = false,
  replace = false,
}: UploadSheetProps) {
  const inputId = useId();
  const input = useRef<HTMLInputElement>(null);
  const latest = useRef(0);
  const [file, setFile] = useState<{ blob: File; kind: FileKind } | null>(null);
  const [firstRowLabels, setFirstRowLabels] = useState(true);
  // undefined takes every visible worksheet (SH7); a number takes that one only.
  const [worksheet, setWorksheet] = useState<number | undefined>(undefined);
  // The worksheets whose sheet is made so that the person who fills it in adds the rows (a new sheet only).
  const [addsRows, setAddsRows] = useState<number[]>([]);
  const [phase, setPhase] = useState<Phase>({ step: "reading" });
  // The report is read on request (SH_UI); a new file starts closed.
  const [moreOpen, setMoreOpen] = useState(false);
  const reportId = useId();

  /**
   * `labels` undefined is the first look at a file, or a new choice of worksheets: the server says whether the first row
   * names the columns. `sheet` undefined takes every visible worksheet (SH7); a number takes that worksheet only (SH1B).
   */
  const preview = async (
    blob: File,
    kind: FileKind,
    labels: boolean | undefined,
    sheet: number | undefined,
    adds: number[],
  ) => {
    const ticket = ++latest.current;
    setPhase({ step: "reading" });
    const outcome = await importSpreadsheet(owner, blob, {
      format: kind,
      firstRowLabels: labels,
      preview: true,
      replace,
      worksheet: sheet,
      fillerAddsRows: adds.length > 0 ? adds : undefined,
    });
    if (ticket !== latest.current) {
      return;
    }
    if (outcome.ok && labels === undefined) {
      setFirstRowLabels(outcome.data.report.firstRowLabels ?? true);
    }
    setPhase(
      outcome.ok
        ? { step: "ready", report: outcome.data.report }
        : { step: "failed", message: outcome.failure.fields?.file?.[0] ?? outcome.failure.message },
    );
  };

  const choose = (blob: File | undefined) => {
    if (input.current) {
      input.current.value = "";
    }
    if (!blob) {
      return;
    }
    const problem = refusalBeforeSending(blob, maxBytes);
    const kind = kindOfFile(blob.name);
    setFirstRowLabels(true);
    setWorksheet(undefined);
    setAddsRows([]);
    setMoreOpen(false);
    if (problem || kind === null) {
      setFile({ blob, kind: kind ?? "csv" });
      setPhase({ step: "failed", message: problem ?? "Choose a spreadsheet saved as .xlsx, or a text file saved as .csv." });
      return;
    }
    setFile({ blob, kind });
    void preview(blob, kind, undefined, undefined, []);
  };

  /**
   * Every worksheet, or one: a different choice is different tables, so the server decides again whether the first row
   * of each names the columns.
   */
  const chooseWorksheet = (index: number | undefined) => {
    if (!file) {
      return;
    }
    setWorksheet(index);
    setAddsRows([]);
    void preview(file.blob, file.kind, undefined, index, []);
  };

  /** Who adds the rows of one sheet: the server makes the sheet again in the shape asked. */
  const chooseShape = (index: number, adds: boolean) => {
    if (!file) {
      return;
    }
    const next = adds ? [...addsRows, index] : addsRows.filter((one) => one !== index);
    setAddsRows(next);
    void preview(file.blob, file.kind, firstRowLabels, worksheet, next);
  };

  const close = () => {
    latest.current++;
    setFile(null);
  };

  const save = async () => {
    if (!file || phase.step !== "ready") {
      return;
    }
    const ticket = ++latest.current;
    setPhase({ step: "saving", report: phase.report });
    const outcome = await importSpreadsheet(owner, file.blob, {
      format: file.kind,
      firstRowLabels,
      preview: false,
      replace,
      worksheet,
      fillerAddsRows: addsRows.length > 0 ? addsRows : undefined,
    });
    if (ticket !== latest.current) {
      return;
    }
    if (outcome.ok && outcome.data.version) {
      setFile(null);
      onSaved(outcome.data.version);
      return;
    }
    setPhase({
      step: "failed",
      message: outcome.ok
        ? "The server saved nothing. Try again."
        : (outcome.failure.fields?.file?.[0] ?? outcome.failure.message),
    });
  };

  const busy = phase.step === "reading" || phase.step === "saving";
  const report = phase.step === "ready" || phase.step === "saving" ? phase.report : null;

  return (
    <>
      <button type="button" className="button button-secondary" disabled={disabled} onClick={() => input.current?.click()}>
        {label}
      </button>
      <input
        ref={input}
        id={inputId}
        type="file"
        accept=".xlsx,.csv,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet,text/csv"
        className="visually-hidden"
        tabIndex={-1}
        aria-label="Choose a spreadsheet file"
        onChange={(event) => choose(event.target.files?.[0])}
      />
      {file ? (
        <Modal title="Make a revision from a spreadsheet" onClose={close} testId="upload-sheet">
          <div className="stack">
            <p>
              <strong>{file.blob.name}</strong> ({sizeWords(file.blob.size)})
            </p>
            <label className="sheet-check">
              <input
                type="checkbox"
                checked={firstRowLabels}
                disabled={busy}
                onChange={(event) => {
                  setFirstRowLabels(event.target.checked);
                  if (phase.step !== "failed" || refusalBeforeSending(file.blob, maxBytes) === null) {
                    void preview(file.blob, file.kind, event.target.checked, worksheet, addsRows);
                  }
                }}
              />
              <span>The first row holds the names of the columns</span>
            </label>
            {report && hasWorksheetChoice(report) ? (
              <label className="field" data-testid="upload-worksheet">
                <span>Worksheets to make the sheets from</span>
                <select
                  value={worksheet === undefined ? "all" : String(worksheet)}
                  disabled={busy}
                  onChange={(event) =>
                    chooseWorksheet(event.target.value === "all" ? undefined : Number(event.target.value))
                  }
                >
                  <option value="all">Every visible worksheet</option>
                  {(report.worksheets ?? []).map((one) => (
                    <option key={one.index} value={one.index}>
                      Only {worksheetWords(one)}
                    </option>
                  ))}
                </select>
                <span className="hint">
                  Each worksheet becomes a tab of the template, in the order of the file. Hidden worksheets are skipped.
                </span>
              </label>
            ) : null}
            {report && severalTabs(report) ? (
              <ul className="stack" data-testid="upload-tabs">
                {(report.tabs ?? []).map((tab) => (
                  <li key={tab.key}>
                    <span>{tabWords(tab)}</span>
                    <label className="sheet-check">
                      <input
                        type="checkbox"
                        checked={tab.dimension === 1}
                        disabled={busy}
                        aria-label={`The person who fills in ${tabName(tab)} adds the rows`}
                        onChange={(event) => chooseShape(tab.worksheet, event.target.checked)}
                      />
                      <span>The person who fills it in adds the rows</span>
                    </label>
                  </li>
                ))}
              </ul>
            ) : null}
            {report?.firstRowIsTitle ? (
              <p className="hint" data-testid="upload-title-note">
                The first row looks like a title.{" "}
                {firstRowLabels
                  ? "Because the box is ticked it will name the first column."
                  : "It is kept as the first row of the sheet and does not name a column. Tick the box to use it as the names of the columns instead."}
              </p>
            ) : null}
            {phase.step === "reading" ? (
              <p role="status" className="hint">
                Reading the file…
              </p>
            ) : null}
            {phase.step === "failed" ? (
              <p role="alert" className="form-message">
                {phase.message}
              </p>
            ) : null}
            {report ? (
              <div className="split" data-testid="upload-more">
                <button
                  type="button"
                  className="link-button"
                  aria-expanded={moreOpen}
                  aria-controls={reportId}
                  onClick={() => setMoreOpen((now) => !now)}
                >
                  More information
                </button>
                {toCheck(report) > 0 ? (
                  <span className="hint" role="status" data-testid="upload-to-check">
                    {toCheck(report) === 1 ? "1 thing to check" : `${toCheck(report)} things to check`}
                  </span>
                ) : null}
              </div>
            ) : null}
            {report ? (
              <div className="stack" id={reportId} hidden={!moreOpen} data-testid="upload-report">
                <p role="status">
                  The file gives {reportSummary(report)}.{" "}
                  {firstVersion
                    ? "A sheet names its rows unless you choose that the person who fills it in adds them: the text in the file is the sheet's own text and the cells with no text are for the person who fills it in."
                    : "The text in the file is the sheet's own text and the cells with no text are for the person who fills it in."}
                </p>
                {leftOut(report).length > 0 ? (
                  <div>
                    <p>
                      <strong>Left out</strong>
                    </p>
                    <ul>
                      {leftOut(report).map((note) => (
                        <li key={note.code}>{note.words}</li>
                      ))}
                      {chartLines(report).map((line) => (
                        <li key={line} data-testid="upload-chart-line">
                          {line}
                        </li>
                      ))}
                    </ul>
                  </div>
                ) : null}
                {changedOnTheWay(report).length > 0 ? (
                  <div>
                    <p>
                      <strong>Changed on the way in</strong>
                    </p>
                    <ul>
                      {changedOnTheWay(report).map((note) => (
                        <li key={note.code}>{note.words}</li>
                      ))}
                    </ul>
                  </div>
                ) : null}
                {embeddedGroups(report).length > 0 ? (
                  <div data-testid="upload-embedded-places">
                    <p>
                      Embedded files stood in these cells and could not become attachment cells (the cell holds text or a
                      formula, or is not on the sheet). If one of them should take files, choose the cell and set its kind to
                      Attachment with Input cell when you edit the sheet.
                    </p>
                    {embeddedGroups(report).map((group) => (
                      <p key={group.name ?? "one"}>
                        {group.name ? `${group.name}: ` : ""}
                        {placesWords(group.places)}.
                      </p>
                    ))}
                  </div>
                ) : null}
                {unplacedGroups(report).length > 0 ? (
                  <div data-testid="upload-unplaced-boxes">
                    <p>
                      Check boxes stood in these cells of the worksheet and could not be made part of a cell. Set those cells by
                      hand with Input cell when you edit the sheet.
                    </p>
                    {unplacedGroups(report).map((group) => (
                      <p key={group.name ?? "one"}>
                        {group.name ? `${group.name}: ` : ""}
                        {placesWords(group.places)}.
                      </p>
                    ))}
                  </div>
                ) : null}
                <p className="hint">Nothing is saved until you choose Save. The file itself is not kept.</p>
              </div>
            ) : null}
            <div className="split">
              <button type="button" className="button" disabled={phase.step !== "ready"} onClick={() => void save()}>
                {phase.step === "saving" ? "Saving…" : replace ? "Replace the revised copy" : "Save as a new draft"}
              </button>
              <button type="button" className="button button-secondary" onClick={close}>
                Cancel
              </button>
            </div>
          </div>
        </Modal>
      ) : null}
    </>
  );
}
