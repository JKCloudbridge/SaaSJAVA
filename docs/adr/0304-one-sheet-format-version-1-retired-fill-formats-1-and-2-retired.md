# ADR-0304: One sheet format: format version 1 retired, fill formats 1 and 2 retired (RV1)

- **Status:** Accepted by the product owner on 2026-12-21 ("I only want version 2 and never version 1, for existing documents are just test and demo, not production"; "all the functionality we currently have in format version 2 must continue, and become more robust")
- **Date:** 2026-12-21
- **Track:** Functional track, sheet engine, first step of the enhanced spreadsheet roadmap (`docs/enhanced_spreadsheet.md`, "Build order"). Not a numbered sprint. One migration (V099, expand only).
- **Related:** [ADR-0251](0251-sheets-format-version-2-and-the-engine.md) (format version 2 and its switch), [ADR-0258](0258-fill-format-three-the-reviewers-window-and-the-calculation-of-a-fill-in.md) (fill format 3), [ADR-0186](0186-the-sheets-module-versions-the-owner-seam-and-the-request-size.md) (versions, the canonical text and hash), [ADR-0192](0192-fill-ins-the-header-record-the-cell-table-and-review-by-the-approval-engine.md) and [ADR-0193](0193-fill-ins-the-rest-attachments-reportable-columns-the-report-and-the-archive.md) (fill-ins and the archive), [ADR-0253](0253-workbook-files-through-a-library-reading-by-stream-guards-first-and-what-it-reverses.md), [ADR-0257](0257-management-core-shared-counters-places-only-publishing-the-footer-day-and-the-owners-of-the-new-format.md), [ADR-0012](0012-observability.md) (what is never logged)

## Context

Since SH1A the platform had two sheet formats. **Format version 1** is one grid (columns, rows with permanent identifiers, merges,
a few named styles). **Format version 2** is a list of sheets, each the body of a version 1 grid plus a look, formulas, conditional
colours, frozen panes, a page set-up, cell kinds and classes. A switch (`platform.sheets.format-two.enabled`, and a list of owners)
decided which one an upload made. A fill-in had three formats: 1 and 2 for a sheet in version 1 (format 2 added the filler's own
formatting of a cell) and 3 for a sheet in version 2.

Everything built since SH1A (the look, formulas, the score cell, the reviewer class, Yes/No with a reason, attachment cells) exists
only in version 2. On 2026-11-14 the owner decided to keep version 2 only before production, and nothing is in production. On
2026-12-21 it was decided to do this **before** the tabs (SH7), so that SH7 does not have to keep a one-tab document identical to
version 1 (the 605-of-605 proof), keep 123 golden hashes and keep three fill formats byte for byte.

## Decision

1. **Every sheet is a document of format version 2 and every fill-in is in fill format 3.** The platform makes, stores, reads and
   sends no other. The grid *model* stays: a version 2 sheet is that body (columns, rows, cells, merges) plus the extras, and its rules
   stay in one place, `SheetGridValidator.bodyProblems`, which every sheet goes through. What goes is the version 1 *document*: its
   validator path (`checkVersionOne`), its schema (`SheetGrid`, `SheetColumn`, `SheetRowDefinition`, `SheetCell` in the contract and the
   generated client), its writer (`SheetGridWriter.write`; the body writer and the hash helpers stay, version 2 uses them),
   `SheetFormats.copyRefused`, every `isFormatTwo` branch, fill formats 1 and 2 and their code, and the filler's own formatting of a
   cell (fill format 2), which a format 3 fill-in never carried.
2. **The switch and its owners list are gone.** `platform.sheets.format-two.enabled`, `PLATFORM_SHEET_FORMAT_TWO_ENABLED`,
   `platform.sheets.format-two.owners`, the field `formatTwoEnabled` of the limits the screen reads and the field `formatTwo` of the
   upload report are removed from the code, the configuration files, the deployment files (`deploy/infra`) and the documented list of
   variables (kept complete by `ConfigurationDocumentedTest`, which now refuses the name).
3. **A retired format is refused when offered, with one fixed sentence.** A sheet that states format version 1 is refused by the
   validator with the code `format_retired` and the words "This sheet is in a format that is no longer used.", before its shape is
   looked at. Cells that state fill format 1 or 2 are refused with `fill_format_retired` ("This fill-in is in a format that is no longer
   used."). A format number that is neither is the wrong shape, as before. Each code has lines in the hostile corpora
   (`hostile-grids.txt`, `hostile-fills.txt`).
4. **A retired format that is still stored is met in one place and answered in the same words.** Only `SheetVersionStore.findGrid`
   reads a grid and only `SheetFillStore.findCells` reads cells, so the rule is in the text accessor of what they return
   (`WithGrid.grid()`, `WithCells.cells()`): taken, a stored grid or cells of a retired format answer `409 CONFLICT` with the fixed
   sentence and write one log line by identifier (`SheetFormats`); never a 500, never content. The list of versions reads no grid and
   keeps working. The rule is asked after the rule of who may see a version, so a person who may not see it is never told of its format.
   Copying a retired version as a new draft (which the database does without handing the grid to the application) asks its format
   first (`SheetVersionStore.formatOf`). Nothing is converted: a version that has left draft never changes (V064) and fill-ins pin it.
5. **A database backstop (V099).** Two triggers, `sheet_version_format_guard` and `sheet_fill_format_guard`, refuse a new row, and a
   changed document, that is not format version 2 or fill format 3. They are triggers and not `NOT VALID` check constraints because a
   check constraint, valid or not, is evaluated again on every update of an old row (a status move of a retired Revision would be
   refused) and these must keep every move their guard allows. The archive move, which leaves the empty object in the row (V071), is
   let through. A laptop or a test database that still holds old rows starts and runs; the application does not read them.
6. **Everything the platform makes itself is version 2.** A blank sheet is a one-sheet document with the key `main` (`BlankGrids.document`).
   A text file becomes one sheet of its rows and columns with no look and is never a title (FA14). An uploaded workbook always comes in
   as it looks. The register's page, built in memory for the screen and the Excel file, is one sheet in which every cell states thin
   borders, wrapping and vertical centring, so it looks as it did. A new fill-in starts as the empty document of its sheet (it used to
   start as an empty format 1 document and be shown as format 3).
7. **The filler's formatting is not offered.** Fill format 2 held bold, italic, underline, size, alignment and colour that a filler gave
   an input cell. A format 3 fill-in cannot carry it (the validator refused it), so the buttons ended in a refusal on a version 2 sheet.
   They are removed from the fill-in's toolbar (undo, redo and the rows the filler may add stay). Giving a filler formatting is a feature
   of its own for a later session if it is wanted.
8. **The standing rule of FA6C becomes "fill format 3 canonical bytes stay stable for archive hashes".** Fill format 3 may add closed,
   sparse parts later (SH7 adds the tabs) only so that a document without them keeps its bytes and its hash.
9. **The proof that nothing moved is a new golden file.** `sheets/golden-format-two.txt` holds 61 documents (one-sheet version 2 sheets
   with every part: plain, look, every font key, border style and number format, formulas, a calculated column, conditional colours,
   frozen panes, a page set-up, stated input cells of every kind, the reviewer class, the score marker, an information tab; and
   fill-ins in format 3 of each kind of cell) with the SHA-256 and length of the canonical text, **written by the code as it was before
   this change**. `SheetFormatTwoGoldenTest` reads the documents from the file (not from a helper) and compares, and checks that each
   canonical text is a fixed point. **It is never regenerated to pass**; SH7 keeps it, so that a document of one tab keeps its bytes when
   a template may hold several. It replaces the 123 hashes of version 1 and the 605-of-605 proof, which are deleted.
10. **Tests that built a version 1 grid as plain data were moved, not deleted.** `GridDocs` makes bodies, `TwoDocs.wrap` and
    `TwoDocs.bytesOf` make the document of one sheet in one line, `SheetSupport` and `TemplateSupport` read and write the first sheet,
    and `FillSupport` builds a format 3 fill-in.

## Consequences

- **Local data must be reset** (a laptop or a test database that holds a retired Revision or fill-in): the manual steps say how, and
  the demo is made again by its scripts. Archived fill-ins of format 3 keep their hashes; a retired archive document is refused in the
  same words.
- **Behaviour that changes on purpose.** A fixed text of a sheet made by an upload may hold up to 5,000 characters (it was 1,000 for the
  sheets that were made without the switch), column widths come in as seven pixels a character, and a formula in an uploaded workbook
  becomes a formula where the sheet can hold it. An upload report no longer says which format it made.
- **A defect the corpus caught while this was built:** the text file reader cut a cell off at the 1,000 characters of a typed text, so
  under the new limit a longer text would have been shortened and accepted; it now cuts at one character past the longest fixed text,
  so the builder refuses it (`SheetCsvReader`).
- **Not changed:** how a version 2 document or a format 3 fill-in is written or hashed (the golden file holds that), the 40 formula
  functions and their case file, the look and its case file, the approval, publish and fill-in rules, and every endpoint path.
- **The generated contract changes:** the schema `SheetGrid` and its three definitions leave the OpenAPI document and the TypeScript
  client; the grid of a version and of a fill-in is a `SheetDocument`; `SheetImportReportView.formatTwo` and
  `SheetLimitsView.formatTwoEnabled` leave.

## Left out on purpose

Tabs (SH7), labels and the template context (L1), a converter from version 1 (nothing is in production), the author editor (SH6),
formatting by a filler, and any change to how a version 2 document is written or hashed.
