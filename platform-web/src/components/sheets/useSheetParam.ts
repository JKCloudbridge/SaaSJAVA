"use client";

import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { addressWithSheet } from "@/lib/sheets/tabStrip";

/**
 * The tab of a template that is open, kept in the address of the page (`?sheet=<key>`, SH7): a link opens it, the back button
 * returns to the one before, and the rest of the address (the open record, the page's own tab, the version) is kept. A page
 * that draws a sheet gives the key and `setSheet` to the workspace; whatever uses it sits under Suspense, like every page that
 * reads the address.
 */
export function useSheetParam() {
  const params = useSearchParams();
  const pathname = usePathname() ?? "";
  const router = useRouter();
  const sheet = params?.get("sheet") ?? undefined;
  return {
    sheet,
    setSheet: (key: string) => router.push(addressWithSheet(pathname, params?.toString() ?? "", key)),
  };
}
