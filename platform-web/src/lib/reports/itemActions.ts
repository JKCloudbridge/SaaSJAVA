/**
 * What can be done with one item of the report (B2): a measure or a dimension, in the list of fields or placed in the
 * report. Every item has a small menu built from this list, so a new action is one more entry here and a case where the
 * menu is drawn, never a new control on every screen. Pure: which actions apply is worked out from where the item is.
 */

export type ItemZone = "dimensions" | "measures";

export type ItemActionId = "rename" | "add" | "remove" | "earlier" | "later";

export interface ItemAction {
  id: ItemActionId;
  label: string;
}

/** Where an item stands: in the list of fields (not placed) or in the report at a position among `count` of its zone. */
export type ItemPlace = { placed: false; addable: boolean } | { placed: true; index: number; count: number };

/**
 * The actions an item offers, in the order its menu shows them. `ordering` is false where the order of the items cannot be
 * changed (the list of fields), so "Move earlier" and "Move later" are left out.
 */
export function actionsFor(place: ItemPlace, ordering = true): ItemAction[] {
  if (!place.placed) {
    return place.addable ? [{ id: "add", label: "Add to the report" }] : [];
  }
  const actions: ItemAction[] = [{ id: "rename", label: "Rename" }];
  if (ordering && place.index > 0) {
    actions.push({ id: "earlier", label: "Move earlier" });
  }
  if (ordering && place.index < place.count - 1) {
    actions.push({ id: "later", label: "Move later" });
  }
  actions.push({ id: "remove", label: "Remove from the report" });
  return actions;
}
