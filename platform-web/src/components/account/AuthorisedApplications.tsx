"use client";

import { useCallback, useEffect, useState } from "react";
import { COMMON_TEXT } from "@/components/account/messages";
import { Modal } from "@/components/ui/Modal";
import { PageFrame } from "@/components/ui/lists/PageFrame";
import { api } from "@/lib/api/client";
import { failureFromResponse } from "@/lib/api/errors";
import { lastUsedWords, type AuthorisedApplication } from "@/lib/oauth/model";
import { ensureForgeryCookie, useSession } from "@/lib/session/SessionProvider";

/**
 * The person's own list of the applications they have authorised (Sprint 31A, ADR-0299): the name and what it is for, the
 * hosts it sends the person back to, what was agreed to, when, and when it was last used. Taking an authorisation back ends
 * it and every token the application holds for the person, at once; the server decides, and the page says what it answered.
 * It needs no ability: it is the person's own, shown only to the signed-in person on the host of their organization. The
 * words of every scope come from the server.
 */
export function AuthorisedApplications() {
  const { state } = useSession();
  const [items, setItems] = useState<AuthorisedApplication[] | undefined>();
  const [failure, setFailure] = useState<string | undefined>();
  const [notice, setNotice] = useState<string | undefined>();
  const [revoking, setRevoking] = useState<AuthorisedApplication | undefined>();
  const [busy, setBusy] = useState(false);

  const reload = useCallback(async () => {
    try {
      const list = await api.GET("/api/v1/authorised-applications");
      if (!list.data) {
        setFailure(failureFromResponse(list.error, list.response).message);
        return;
      }
      setFailure(undefined);
      setItems(list.data.data);
    } catch {
      setFailure(COMMON_TEXT.network);
    }
  }, []);

  useEffect(() => {
    if (state.status === "signedIn") {
      void Promise.resolve().then(reload);
    }
  }, [state.status, reload]);

  const revoke = async (item: AuthorisedApplication) => {
    setBusy(true);
    setNotice(undefined);
    setFailure(undefined);
    try {
      await ensureForgeryCookie();
      const answer = await api.POST("/api/v1/authorised-applications/{id}/revoke", {
        params: { path: { id: item.id } },
      });
      setRevoking(undefined);
      if (answer.response.ok) {
        setNotice(`${item.name} can no longer act for you.`);
        await reload();
      } else {
        // The refusal stays on the screen: reading the list again would clear it.
        setFailure(failureFromResponse(answer.error, answer.response).message);
      }
    } catch {
      setFailure(COMMON_TEXT.network);
    } finally {
      setBusy(false);
    }
  };

  if (state.status === "signedOut") {
    return (
      <PageFrame title="Authorised applications">
        <p role="status">Sign in to see the applications you have authorised.</p>
      </PageFrame>
    );
  }

  return (
    <PageFrame title="Authorised applications">
      {notice ? (
        <p role="status" data-testid="authorised-notice">
          {notice}
        </p>
      ) : null}
      {failure ? (
        <p className="form-message" role="alert" data-testid="authorised-failure">
          {failure}
        </p>
      ) : null}
      {items === undefined && !failure ? <p role="status">Loading…</p> : null}
      {items && items.length === 0 ? (
        <p className="empty-state" data-testid="authorised-empty">
          You have not authorised any application. When an application asks to act for you, you will be asked here first.
        </p>
      ) : null}
      {items && items.length > 0 ? (
        <table className="table" data-testid="authorised-list">
          <thead>
            <tr>
              <th scope="col">Application</th>
              <th scope="col">It may</th>
              <th scope="col">Sends you back to</th>
              <th scope="col">Allowed</th>
              <th scope="col">Last used</th>
              <th scope="col">
                <span className="visually-hidden">Actions</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {items.map((item) => (
              <tr key={item.id} data-testid="authorised-row">
                <td>
                  <strong>{item.name}</strong>
                  {item.description ? <div className="hint">{item.description}</div> : null}
                </td>
                <td>{item.scopes.map((scope) => scope.title).join(", ")}</td>
                <td>{item.redirectHosts.join(", ")}</td>
                <td>{new Date(item.allowedAt).toLocaleString()}</td>
                <td>{lastUsedWords(item)}</td>
                <td>
                  <button type="button" className="button button-danger" disabled={busy} onClick={() => setRevoking(item)}>
                    Revoke
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      ) : null}
      {revoking ? (
        <Modal title={`Take back ${revoking.name}?`} onClose={() => setRevoking(undefined)} testId="authorised-revoke">
          <p>
            It can no longer act for you, and everything it holds for you stops working now. It has to ask you again
            before it can act for you.
          </p>
          <div className="form-actions">
            <button type="button" className="button button-secondary" onClick={() => setRevoking(undefined)}>
              Cancel
            </button>
            <button type="button" className="button button-danger" disabled={busy} onClick={() => void revoke(revoking)}>
              Revoke
            </button>
          </div>
        </Modal>
      ) : null}
    </PageFrame>
  );
}
