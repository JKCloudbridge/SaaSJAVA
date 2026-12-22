"use client";

import type { FillEditor } from "./useFillEditor";

/**
 * One line of tools for a fill-in: undo, redo and the rows the filler may add. A filler does not format a cell: the look
 * of the sheet is the published template's own (the filler's formatting was fill format 2, retired in RV1, ADR-0304),
 * and merges, cell kinds, columns and sizes are the template's too, so the tools for them are not drawn here at all.
 */
export function FillToolbar({ editor, readOnly }: { editor: FillEditor; readOnly: boolean }) {
  const row = editor.rows[editor.selection.fr];
  const structure = "The published template fixes this structure.";
  const adds = !readOnly && editor.grid.rowsMode !== "FIXED";
  return <>
    <div className="sheet-toolbar" role="toolbar" aria-label="Fill-in tools">
      <button type="button" className="button button-secondary" disabled={readOnly || !editor.canUndo} onClick={editor.undo}>Undo</button>
      <button type="button" className="button button-secondary" disabled={readOnly || !editor.canRedo} onClick={editor.redo}>Redo</button>
      <button type="button" className="button button-secondary" disabled={!adds}
        title={!adds ? structure : "Add a fill-in row"} onClick={editor.addRow}>Add row</button>
      <button type="button" className="button button-secondary" disabled={!adds || !row || row.zone !== "body" || editor.grid.rows.some((line) => line.id === row.id)}
        title={structure} onClick={() => row && editor.removeRow(row.id)}>Remove row</button>
    </div>
  </>;
}
