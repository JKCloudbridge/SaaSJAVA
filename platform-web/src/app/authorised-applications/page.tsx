import type { Metadata } from "next";
import { AuthorisedApplications } from "@/components/account/AuthorisedApplications";

export const metadata: Metadata = {
  title: "Authorised applications",
};

/** The applications the signed-in person has authorised, and taking that back (Sprint 31A, ADR-0299). */
export default function AuthorisedApplicationsPage() {
  return <AuthorisedApplications />;
}
