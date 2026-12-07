import type { Metadata } from "next";
import { ConsentPage } from "@/components/oauth/ConsentPage";
import { requestOf } from "@/lib/oauth/model";

export const metadata: Metadata = {
  title: "Allow access",
  robots: { index: false, follow: false },
};

type SearchParams = Promise<Record<string, string | string[] | undefined>>;

/**
 * Where a person answers an application that asks to act for them (Sprint 31A, ADR-0300). The only thing taken from the
 * address is the one-time identifier of the request the server made; what is shown comes from the server's record of it.
 * Served with {@code frame-ancestors 'none'}, no cache and no referrer (see next.config.ts).
 */
export default async function AuthorizePage({ searchParams }: { searchParams: SearchParams }) {
  const query = await searchParams;
  return <ConsentPage request={requestOf(query.request)} />;
}
