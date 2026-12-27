"use client";

import { createContext, useContext } from "react";
import type { ExternalLookup } from "@/lib/sheets/formula/externals";

/**
 * How the author's editor asks the server about another template's tabs, rows and columns (X1, ADR-0322). The editor is
 * generic and knows no template: whoever shows it for a template provides the question, and without one a formula cannot
 * name another template. The provider decides nothing: the server judges every reference when the draft is saved.
 */
const Lookup = createContext<ExternalLookup | null>(null);

export const ExternalLookupProvider = Lookup.Provider;

export function useExternalLookup(): ExternalLookup | null {
  return useContext(Lookup);
}
