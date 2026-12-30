# ADR-0325: Attachments as a part of a record page, and the three-pane record page builder

- **Status:** Accepted 2026-12-29; developed, focused tests pass, not seen in a browser
- **Date:** 2026-12-29
- **Sprint:** RP1
- **Related:** ADR-0131 (record pages and what a member is told), ADR-0132 (builders), ADR-0069 and ADR-0072 (definitions and
  dependencies), ADR-0120 (files of a record), ADR-0064 to ADR-0067 (change sets and releases)

## Context

A record page is a header, blocks, tabs and buttons. The files of a record are not one of its parts: the browser draws them at the
bottom of every record page, so nobody can move them or leave them out. The builder arranges tabs by drag and drop and leaves the rest
of the page to forms below. A page must name a layout, and a saved page is seen by nobody until a second step assigns it.

## Decision

### Attachments is a part

- `ATTACHMENTS` is a component type, at the top level and inside a tab. It takes `key`, `type`, `region` (top level), `visibleWhen`
  and `label` (left out: "Attachments"). At most one per page, wherever it is (a rule beside the one for the header, not the schema).
- It grants and takes away nothing. A file still inherits the record's permission (ADR-0120). Leaving the part out, or hiding it by a
  rule, changes the screen only; the files stay stored and the file endpoints answer as before.

### Old pages, and who decides where files go

"A page from before" and "a page saved without the part" both have no `ATTACHMENTS`, so the definition needs a marker.

- The definition gains `pageFormat`, an optional integer whose only value is `2`. The new builder always writes it.
- A page **places its own files** when `pageFormat` is 2 or it holds an `ATTACHMENTS` part. Otherwise the server appends that part
  at the end of `below`. The browser draws what it is told and has no files rule of its own.
- The platform's own page (no page assigned) has the tabs **Details**, **Attachments** and, when there are any, **Related Records**.
  `Content` is renamed `Details`.
- "A page whose every block was left out still shows the details" counts no `ATTACHMENTS` part.

### A layout is optional

`layout` is no longer required. The dependency edge to a layout exists only when one is named; the member's own resolution (ADR-0071)
decides, as it already does for the platform's own page.

### A custom page tab outside the tabs

`TAB` is accepted at the top level too, so every part can stand above the tabs, inside one, below them or in the side panel. The
server already draws it there.

### The side panel

On a wide screen the side region is drawn beside the main region, under the header card and the panels that belong to the record
(approval, sharing). On a narrow screen it follows the main region.

### The builder

- The whole window, three panes: all parts with one search on the left, the page as it will look (sample values) in the centre, the
  settings of the selection on the right. It remains a palette and a canvas (ADR-0132): pure models in `src/lib/builder`, the
  browser's own drag, move and remove buttons, a "Place" choice on the right so the keyboard can move a part anywhere.
- Nothing is lost that a page said before: Activity and History are kept and shown as "not drawn yet"; extra `TABS` components are
  kept and their tabs shown in the one strip, as the server draws them.
- `actions` left out means the standard buttons; `actions` present, even empty, means exactly those. The builder keeps the difference.
- The header offers no "Shown when": the server does not apply one to it. A rule already stored is kept.

### Saved means visible

When the object has no default page the builder offers "Show this page to everyone" and, with the save, makes the `default` record
page assignment through the existing endpoint or change kind. In a change set both are changes of that set. Live, they are two
releases, one after the other; if the second is refused the page stays saved and the refusal is shown.

### Choices made while building

- The builder keeps the stored list of components and reads places from it (`pageModel`), so opening a page rewrites nothing
  but the files part and `pageFormat`.
- The key of a part is the builder's own and is no longer a setting.
- A page from before the part opens with it at the bottom, where the screen draws it.
- "Show this page to everyone" starts unticked when the page is already assigned to a profile or record type, or when the
  chosen change set already holds a record page assignment of the object.
- Full screen keeps the "Where changes go" bar (`data-changebar="keep"`), because Save depends on it.
- A tab whose last part is taken out stays in the draft and the server refuses to save it; a set of tabs with no tab left is
  not sent.

## Rollback to the previous release

No migration. The stored definitions are what differ.

| Stored page | What the previous release does |
|---|---|
| has `ATTACHMENTS` | Draws it: the unknown part is skipped and files are at the bottom as before. Saving that page is refused until the part is taken out. |
| has `pageFormat` | Ignores it; its builder leaves it out when it saves. |
| has a top-level `TAB` | Draws it. Saving through the API with it is refused. |
| has **no `layout`** | Draws it. **Every publication of metadata in that organization is refused** (its dependency check asks for a layout named ""), until each such page is given a layout or removed. |

So before going back: give every record page a layout. A release rollback in the previous version that would restore a definition of
the new shape is refused. The server is deployed before the web client, and the web client is rolled back before the server: a new web
client against an old server would draw no files.

## Consequences

Additive to the API (the definition schema gains two things and drops one requirement; the block kind is a string). No new endpoint,
ability, table or module edge. The record page builder's component tests are rewritten.
