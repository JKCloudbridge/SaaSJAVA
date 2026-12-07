"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { SignInLayout } from "@/components/auth/SignInLayout";
import { Tag } from "@/components/ui/lists/Tag";
import { api } from "@/lib/api/client";
import { failureFromResponse } from "@/lib/api/errors";
import { navigate } from "@/lib/navigation";
import { consentContinuePath, marksNewScopes, type AuthorizationRequest } from "@/lib/oauth/model";
import { ensureForgeryCookie, useSession } from "@/lib/session/SessionProvider";

type Stage =
  | { kind: "loading" }
  | { kind: "ask"; view: AuthorizationRequest }
  | { kind: "continuing"; view: AuthorizationRequest }
  | { kind: "closed"; message: string };

const NO_REQUEST = "This page needs a request from an application. Go back to the application and start again.";
const NETWORK = "The platform could not be reached. Try again in a moment.";

/**
 * The page where a person answers an application that asks to act for them (Sprint 31A, ADR-0299, ADR-0300).
 *
 * <p><strong>It shows what the server says and nothing else.</strong> Everything on it (the application's name and
 * description, the host the person will be sent back to, what is asked, in plain words, and the sentence that says the
 * application acts as the person) comes from the server's own record of the request, found by the one-time identifier the
 * server made. Nothing is taken from the address except that identifier, and nothing the application sent is drawn:
 * a name, a scope or a link in the address would change nothing. The page holds no list of scopes and decides no
 * permission; the answer is posted with the person's own session and the forgery token, and the server decides again.
 *
 * <p>It is a plain page: no navigation of the application is offered on it that could be mistaken for the platform's own
 * doing, and the platform serves it with {@code frame-ancestors 'none'} so that no site can put it in a frame and
 * click for the person. A person who is not signed in is sent to sign in and brought back here. When the person has
 * agreed to everything asked before, the page does not ask again: it continues, which is silent, and it says so.
 */
export function ConsentPage({ request }: { request: string | undefined }) {
  const { state } = useSession();
  const [stage, setStage] = useState<Stage>({ kind: "loading" });
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | undefined>();
  const asked = useRef(false);
  const decided = useRef(false);

  const decide = useCallback(
    async (allow: boolean, view?: AuthorizationRequest) => {
      if (!request || decided.current) {
        return;
      }
      decided.current = true;
      setBusy(true);
      setProblem(undefined);
      if (view && allow) {
        setStage({ kind: "continuing", view });
      }
      try {
        await ensureForgeryCookie();
        const answer = await api.POST("/api/v1/oauth-requests/decide", { body: { request, allow } });
        if (answer.data) {
          // The server built the address from the one the administrator registered; the page only follows it.
          navigate(answer.data.data.redirectTo);
          return;
        }
        decided.current = false;
        setBusy(false);
        const failure = failureFromResponse(answer.error, answer.response);
        if (failure.status === 404) {
          setStage({ kind: "closed", message: failure.message });
        } else {
          setProblem(failure.message);
          if (view) {
            setStage({ kind: "ask", view });
          }
        }
      } catch {
        decided.current = false;
        setBusy(false);
        setProblem(NETWORK);
        if (view) {
          setStage({ kind: "ask", view });
        }
      }
    },
    [request],
  );

  // Not signed in: sign in, then come back here with the same request.
  useEffect(() => {
    if (state.status === "signedOut" && request) {
      navigate(`/sign-in?continue=${encodeURIComponent(consentContinuePath(request))}`);
    }
  }, [state.status, request]);

  // Signed in: ask the server what is being asked, once.
  useEffect(() => {
    if (state.status !== "signedIn" || !request || asked.current) {
      return;
    }
    asked.current = true;
    void Promise.resolve().then(async () => {
      try {
        await ensureForgeryCookie();
        const answer = await api.POST("/api/v1/oauth-requests/read", { body: { request } });
        if (!answer.data) {
          setStage({ kind: "closed", message: failureFromResponse(answer.error, answer.response).message });
          return;
        }
        const view = answer.data.data;
        if (view.alreadyAllowed) {
          void decide(true, view);
          return;
        }
        setStage({ kind: "ask", view });
      } catch {
        setStage({ kind: "closed", message: NETWORK });
      }
    });
  }, [state.status, request, decide]);

  const body = () => {
    if (!request) {
      return (
        <p className="form-message" role="alert" data-testid="consent-closed">
          {NO_REQUEST}
        </p>
      );
    }
    if (state.status === "signedOut") {
      return <p role="status">Taking you to sign in…</p>;
    }
    if (state.status === "unavailable") {
      return (
        <p className="form-message" role="alert">
          {NETWORK}
        </p>
      );
    }
    if (state.status === "loading" || stage.kind === "loading") {
      return <p role="status">Checking the request…</p>;
    }
    if (stage.kind === "closed") {
      return (
        <p className="form-message" role="alert" data-testid="consent-closed">
          {stage.message}
        </p>
      );
    }
    if (stage.kind === "continuing") {
      return (
        <p role="status" data-testid="consent-continuing">
          {`You have already allowed this. Taking you back to ${stage.view.redirectHost}…`}
        </p>
      );
    }
    return <Question view={stage.view} busy={busy} problem={problem} onDecide={(allow) => void decide(allow, stage.view)} />;
  };

  return (
    <SignInLayout title="Allow access?">
      <div className="card" data-testid="consent">
        {body()}
      </div>
    </SignInLayout>
  );
}

function Question({
  view,
  busy,
  problem,
  onDecide,
}: {
  view: AuthorizationRequest;
  busy: boolean;
  problem: string | undefined;
  onDecide: (allow: boolean) => void;
}) {
  const marks = marksNewScopes(view.scopes);
  return (
    <div className="stack">
      <p>
        <strong data-testid="consent-name">{view.applicationName}</strong> asks to act for you.
      </p>
      {view.applicationDescription ? (
        <p className="hint" data-testid="consent-description">
          {view.applicationDescription}
        </p>
      ) : null}
      <section aria-labelledby="consent-scopes">
        <h2 id="consent-scopes">It asks to be able to</h2>
        <ul data-testid="consent-scopes">
          {view.scopes.map((scope) => (
            <li key={scope.key}>
              <strong>{scope.title}</strong>
              {marks && scope.added ? (
                <>
                  {" "}
                  <Tag tone="quiet">New</Tag>
                </>
              ) : null}
              <div className="hint">{scope.description}</div>
            </li>
          ))}
        </ul>
      </section>
      <p data-testid="consent-acting">{view.actingNote}</p>
      <p className="hint" data-testid="consent-host">
        {view.redirectNote} <code>{view.redirectHost}</code>
      </p>
      {problem ? (
        <p className="form-message" role="alert">
          {problem}
        </p>
      ) : null}
      <div className="form-actions">
        <button type="button" className="button button-secondary" disabled={busy} onClick={() => onDecide(false)}>
          Deny
        </button>
        <button type="button" className="button" disabled={busy} onClick={() => onDecide(true)}>
          Allow
        </button>
      </div>
    </div>
  );
}
