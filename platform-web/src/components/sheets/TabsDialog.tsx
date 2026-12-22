"use client";

import { useId, useMemo, useState } from "react";
import { Modal } from "@/components/ui/Modal";
import { freezeRoom, removalSummary, suggestTitle, TITLE_MOST, type TabShape } from "@/lib/sheets/tabEdit";
import { tabNames } from "@/lib/sheets/tabs";
import type { SheetEditor } from "./useSheetEditor";

export interface TabsDialogProps {
  /** The editor of the draft: the document, its limits and the edits of its tabs. */
  editor: Pick<SheetEditor, "doc" | "limits" | "tabEditing" | "tabKey">;
  /** Every key the server says a version of this template ever stored, so that a new tab never gets one of them again. */
  usedKeys: readonly string[];
  /** Opens a tab (a new tab is opened as soon as it is added). */
  onOpen(key: string): void;
  onClose(): void;
}

/**
 * The tabs of a template, for the person who builds it (ED1, ADR-0305): add a tab, rename it, put it earlier or later, mark
 * it as information only (nothing in it is filled in), remove it, and freeze panes of the open tab. It is a popup over the
 * shared one, reached from the toolbar of the draft, so it works with the keyboard alone and every button is named after its
 * tab. Each edit is one step of the editor's history, made at once; the draft is saved with the rest, and the server is the
 * only judge of what a template may hold: it draws the editor's reason in words when an edit is refused and decides nothing.
 */
export function TabsDialog({ editor, usedKeys, onOpen, onClose }: TabsDialogProps) {
  const id = useId();
  const { doc, tabEditing, limits } = editor;
  const tabs = useMemo(() => tabNames(doc), [doc]);
  const most = limits.maxSheets ?? 8;
  const [message, setMessage] = useState<{ text: string; error: boolean } | null>(null);
  const [renaming, setRenaming] = useState<{ key: string; text: string } | null>(null);
  const [removing, setRemoving] = useState<string | null>(null);
  // What the person typed for the new sheet's name; until they type, the name is a suggestion from the document as it is.
  const [typedTitle, setTypedTitle] = useState<string | null>(null);
  const title = typedTitle ?? suggestTitle(doc);
  const [shape, setShape] = useState<TabShape>("FIXED");
  const room = freezeRoom(doc);
  const frozen = (doc.sheet.freeze ?? {}) as { rows?: unknown; columns?: unknown };
  // The numbers being typed belong to the tab that was open when they were typed; another open tab shows its own.
  const [typedFreeze, setTypedFreeze] = useState<{ key: string; rows: string; columns: string } | null>(null);
  const freezeNow =
    typedFreeze?.key === editor.tabKey
      ? typedFreeze
      : {
          key: editor.tabKey,
          rows: String(typeof frozen.rows === "number" ? frozen.rows : 0),
          columns: String(typeof frozen.columns === "number" ? frozen.columns : 0),
        };

  const say = (text: string, error = false) => setMessage({ text, error });
  const refuse = (reason: string | null, done?: string): boolean => {
    if (reason) {
      say(reason, true);
      return false;
    }
    if (done) say(done);
    return true;
  };
  const nameOf = (key: string) => tabs.find((one) => one.key === key)?.name ?? key;

  const add = () => {
    const result = tabEditing.add(title, shape, usedKeys);
    if ("error" in result) {
      say(result.error, true);
      return;
    }
    say(`Added "${title.trim()}". Save the draft to keep it.`);
    onOpen(result.key);
    // The next one starts from a name nobody has, read from the document as it is after this edit.
    setTypedTitle(null);
    setShape("FIXED");
  };

  const rename = () => {
    if (!renaming) return;
    if (refuse(tabEditing.rename(renaming.key, renaming.text), "Renamed. A formula that reads this sheet follows its new name.")) {
      setRenaming(null);
    }
  };

  const applyFreeze = () => {
    refuse(
      tabEditing.freeze(Number(freezeNow.rows), Number(freezeNow.columns)),
      `Frozen panes of "${nameOf(editor.tabKey)}" set. The server checks them again when the draft is saved.`,
    );
  };

  return (
    <Modal title="Sheets of the template" onClose={onClose} testId="tabs-dialog" wide>
      <div className="stack">
        <h2>Sheets of the template</h2>
        <p className="hint">
          Changes here are part of the draft: save the draft to keep them. A sheet an earlier revision had stays in that
          revision.
        </p>
        <table className="table">
          <caption className="visually-hidden">Sheets, in the order the template stores them</caption>
          <thead>
            <tr>
              <th scope="col">Sheet</th>
              <th scope="col">Information only</th>
              <th scope="col">Actions</th>
            </tr>
          </thead>
          <tbody>
            {tabs.map((one, index) => (
              <tr key={one.key}>
                <th scope="row">
                  {renaming?.key === one.key ? (
                    <form
                      className="split"
                      onSubmit={(event) => {
                        event.preventDefault();
                        rename();
                      }}
                    >
                      <label className="visually-hidden" htmlFor={`${id}-rename`}>
                        New name of {one.name}
                      </label>
                      <input
                        id={`${id}-rename`}
                        type="text"
                        maxLength={TITLE_MOST}
                        value={renaming.text}
                        autoFocus
                        onChange={(event) => setRenaming({ key: one.key, text: event.target.value })}
                        onKeyDown={(event) => {
                          if (event.key === "Escape") {
                            // Only the rename is left, not the whole popup.
                            event.preventDefault();
                            event.stopPropagation();
                            setRenaming(null);
                          }
                        }}
                      />
                      <button type="submit" className="button">
                        Save name
                      </button>
                      <button type="button" className="button button-secondary" onClick={() => setRenaming(null)}>
                        Cancel
                      </button>
                    </form>
                  ) : (
                    <>
                      {one.name}
                      {one.key === editor.tabKey ? <span className="badge"> open</span> : null}
                    </>
                  )}
                </th>
                <td>
                  <label>
                    <input
                      type="checkbox"
                      aria-label={`${one.name}: information only`}
                      checked={!one.fillable}
                      onChange={(event) =>
                        refuse(
                          tabEditing.setInformation(one.key, event.target.checked),
                          event.target.checked
                            ? `"${one.name}" is for information only. Saving is refused while it has input cells stated one by one, a score cell or a reportable column.`
                            : `"${one.name}" is filled in again.`,
                        )
                      }
                    />{" "}
                    Information only
                  </label>
                </td>
                <td>
                  {removing === one.key ? (
                    <div className="stack" role="group" aria-label={`Remove ${one.name}`}>
                      <p>
                        Remove &quot;{one.name}&quot; from this draft? It holds {removalSummary(doc, one.key)} Earlier
                        revisions keep it.
                      </p>
                      <div className="split">
                        <button
                          type="button"
                          className="button button-danger"
                          onClick={() => {
                            const name = one.name;
                            if (refuse(tabEditing.remove(one.key), `Removed "${name}". Save the draft to keep this.`)) {
                              setRemoving(null);
                            }
                          }}
                        >
                          Remove {one.name}
                        </button>
                        <button type="button" className="button button-secondary" onClick={() => setRemoving(null)}>
                          Keep it
                        </button>
                      </div>
                    </div>
                  ) : (
                    <div className="split">
                      <button
                        type="button"
                        className="button button-secondary"
                        onClick={() => setRenaming({ key: one.key, text: one.name })}
                      >
                        Rename<span className="visually-hidden"> {one.name}</span>
                      </button>
                      <button
                        type="button"
                        className="button button-secondary"
                        aria-label={`Move ${one.name} earlier`}
                        disabled={index === 0}
                        onClick={() => refuse(tabEditing.move(one.key, -1), `Moved "${one.name}" earlier.`)}
                      >
                        Earlier
                      </button>
                      <button
                        type="button"
                        className="button button-secondary"
                        aria-label={`Move ${one.name} later`}
                        disabled={index === tabs.length - 1}
                        onClick={() => refuse(tabEditing.move(one.key, 1), `Moved "${one.name}" later.`)}
                      >
                        Later
                      </button>
                      <button
                        type="button"
                        className="button button-danger"
                        aria-label={`Remove ${one.name}`}
                        disabled={tabs.length < 2}
                        onClick={() => {
                          setMessage(null);
                          setRemoving(one.key);
                        }}
                      >
                        Remove
                      </button>
                    </div>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        <p className="hint">
          People filling in the template do not see an information sheet as something to fill in: it takes no entry in a
          fill-in and Submit asks nothing of it.
        </p>

        <form
          className="form stack"
          aria-label="Add a sheet"
          onSubmit={(event) => {
            event.preventDefault();
            add();
          }}
        >
          <h3>Add a sheet</h3>
          <div className="field">
            <label htmlFor={`${id}-title`}>Name of the new sheet</label>
            <input
              id={`${id}-title`}
              type="text"
              maxLength={TITLE_MOST}
              value={title}
              onChange={(event) => setTypedTitle(event.target.value)}
            />
          </div>
          <fieldset className="field">
            <legend>How the new sheet is filled in</legend>
            <label>
              <input type="radio" name={`${id}-shape`} checked={shape === "FIXED"} onChange={() => setShape("FIXED")} /> A
              fixed form: the sheet names its rows
            </label>
            <label>
              <input type="radio" name={`${id}-shape`} checked={shape === "ROWS"} onChange={() => setShape("ROWS")} /> Rows
              the filler adds
            </label>
            <p className="hint">The shape is chosen now and cannot be changed once a revision has the sheet.</p>
          </fieldset>
          <div className="split">
            <button type="submit" className="button" disabled={tabs.length >= most}>
              Add sheet
            </button>
            {tabs.length >= most ? <span className="hint">A template can have at most {most} sheets.</span> : null}
          </div>
        </form>

        <form
          className="form stack"
          aria-label="Frozen panes"
          onSubmit={(event) => {
            event.preventDefault();
            applyFreeze();
          }}
        >
          <h3>Frozen panes of the open sheet ({nameOf(editor.tabKey)})</h3>
          <div className="split">
            <div className="field">
              <label htmlFor={`${id}-rows`}>Rows kept in view (0 to {room.rows})</label>
              <input
                id={`${id}-rows`}
                type="number"
                min={0}
                max={room.rows}
                step={1}
                value={freezeNow.rows}
                onChange={(event) => setTypedFreeze({ ...freezeNow, rows: event.target.value })}
              />
            </div>
            <div className="field">
              <label htmlFor={`${id}-columns`}>Columns kept in view (0 to {room.columns})</label>
              <input
                id={`${id}-columns`}
                type="number"
                min={0}
                max={room.columns}
                step={1}
                value={freezeNow.columns}
                onChange={(event) => setTypedFreeze({ ...freezeNow, columns: event.target.value })}
              />
            </div>
          </div>
          <div>
            <button type="submit" className="button button-secondary">
              Set frozen panes
            </button>
          </div>
        </form>

        {message ? (
          <p className={message.error ? "form-message" : "hint"} role={message.error ? "alert" : "status"}>
            {message.text}
          </p>
        ) : null}
        <div>
          <button type="button" className="button" onClick={onClose}>
            Done
          </button>
        </div>
      </div>
    </Modal>
  );
}
