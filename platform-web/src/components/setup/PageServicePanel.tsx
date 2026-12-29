"use client";

import { useCallback, useEffect, useState, type FormEvent } from "react";
import { COMMON_TEXT } from "@/components/account/messages";
import { ActionMessages, failureText, type ActionResult } from "@/components/console/useAction";
import { PageServiceForm } from "@/components/setup/PageServiceForm";
import { SecretDialog } from "@/components/setup/SecretDialog";
import { Modal } from "@/components/ui/Modal";
import { DetailGrid, DetailItem, DetailPage, DetailSection, MissingDetail } from "@/components/ui/lists/DetailPage";
import { ListPage } from "@/components/ui/lists/ListPage";
import { Tag } from "@/components/ui/lists/Tag";
import { useListScreen } from "@/components/ui/lists/useListScreen";
import { api } from "@/lib/api/client";
import { failureFromResponse } from "@/lib/api/errors";
import {
  chosenPages,
  isFailing,
  isSwitchedOff,
  pagesWords,
  type PageService,
  type PageServiceCatalogue,
} from "@/lib/pageService/model";
import { useOffers } from "@/lib/session/SessionProvider";
import { stateWords, whenWords } from "@/lib/webhooks/model";

/** The API's words for a refusal, with every problem it lists. */
async function refusal(error: unknown, response: Response): Promise<string> {
  if (response.status === 429) {
    return failureText(error, response);
  }
  const failure = failureFromResponse(error, response);
  const lines = Object.values(failure.fields ?? {}).flat();
  return lines.length > 0 ? `${failure.message} ${lines.join(" ")}` : failure.message;
}

/**
 * The organization's page service (CP1, ADR-0323): the one https address of its own software that its custom pages call
 * through the platform. A list of at most one row; the row opens its page with the last failure, the pages that may use it
 * and the signing secret; New and Change open the form of the address; a test, Switch on and off, a new secret, the choice
 * of pages and Remove are buttons of the page. The words about what the organization needs, the bounds, the sentence for the
 * last failure and the custom pages all come from the API: the page holds no list of its own and decides nothing.
 *
 * <p>A signing secret exists on this page only between the answer that carries it and the closing of its dialog: it is held
 * in this component's memory, shown once, never put in an address, storage, a shared cache or a log.
 */
export function PageServicePanel() {
  const [service, setService] = useState<PageService | null | undefined>();
  const [catalogue, setCatalogue] = useState<PageServiceCatalogue | undefined>();
  const [failure, setFailure] = useState<string | undefined>();
  const [editing, setEditing] = useState(false);
  const [rotating, setRotating] = useState(false);
  const [removing, setRemoving] = useState(false);
  const [secret, setSecret] = useState<string | undefined>();
  const offersManage = useOffers("page-service.manage");

  const reload = useCallback(async () => {
    try {
      const answer = await api.GET("/api/v1/page-service");
      if (answer.data) {
        setFailure(undefined);
        setService(answer.data.data);
      } else if (answer.response.status === 404) {
        setFailure(undefined);
        setService(null);
      } else {
        setFailure(await failureText(answer.error, answer.response));
      }
      const catalogueAnswer = await api.GET("/api/v1/page-service/catalogue");
      if (catalogueAnswer.data) {
        setCatalogue(catalogueAnswer.data.data);
      }
    } catch {
      setFailure(COMMON_TEXT.network);
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(reload);
  }, [reload]);

  const screen = useListScreen(reload);
  const { busy, notice, problem, act } = screen;
  const messages = <ActionMessages notice={notice} problem={problem} testId="page-service" />;
  const closeSecret = () => setSecret(undefined);

  const make = (address: string): Promise<void> =>
    act(async (): Promise<ActionResult> => {
      const result = await api.POST("/api/v1/page-service", { body: { address, version: 0 } });
      if (result.response.ok && result.data) {
        // Kept in memory only until the dialog closes; never returned from this function or stored anywhere else.
        setSecret(result.data.data.secret);
        screen.back(true);
      }
      return {
        error: result.error,
        response: result.response,
        text: "The page service was registered. Its signing secret is shown once. Send a test to verify the address, then switch it on.",
        problem: result.response.ok ? undefined : await refusal(result.error, result.response),
      };
    });

  const update = (current: PageService, address: string): Promise<void> =>
    act(async (): Promise<ActionResult> => {
      const result = await api.PUT("/api/v1/page-service", { body: { address, version: current.version ?? 0 } });
      if (result.response.ok) {
        setEditing(false);
      } else if (result.response.status === 409) {
        await reload();
      }
      return {
        error: result.error,
        response: result.response,
        text: "The address was changed. Send a test to verify it again.",
        problem: result.response.ok ? undefined : await refusal(result.error, result.response),
      };
    });

  const test = () =>
    act(async (): Promise<ActionResult> => {
      const result = await api.POST("/api/v1/page-service/test");
      const said = result.data?.data;
      return {
        error: result.error,
        response: result.response,
        text: said?.passed ? said.message : undefined,
        problem: said ? (said.passed ? undefined : said.message) : await refusal(result.error, result.response),
        failed: said ? !said.passed : false,
      };
    });

  const switchTo = (current: PageService, on: boolean) =>
    act(async (): Promise<ActionResult> => {
      const result = on
        ? await api.POST("/api/v1/page-service/enable", { body: { version: current.version ?? 0 } })
        : await api.POST("/api/v1/page-service/disable");
      return {
        error: result.error,
        response: result.response,
        text: on ? "The page service was switched on." : "The page service was switched off.",
        problem: result.response.ok ? undefined : await refusal(result.error, result.response),
      };
    });

  const rotate = (overlapHours: number): Promise<void> =>
    act(async (): Promise<ActionResult> => {
      const result = await api.POST("/api/v1/page-service/secret", { body: { overlapHours } });
      if (result.response.ok && result.data) {
        setSecret(result.data.data.secret);
        setRotating(false);
      }
      return {
        error: result.error,
        response: result.response,
        text: "A new signing secret was made. It is shown once.",
        problem: result.response.ok ? undefined : await refusal(result.error, result.response),
      };
    });

  const endOverlap = () =>
    act(async (): Promise<ActionResult> => {
      const { error, response } = await api.DELETE("/api/v1/page-service/secret/previous");
      return { error, response, text: "The old signing secret no longer signs." };
    });

  const savePages = (current: PageService, allPages: boolean, pages: string[]): Promise<void> =>
    act(async (): Promise<ActionResult> => {
      const result = await api.PUT("/api/v1/page-service/pages", {
        body: { allPages, pages, version: current.version ?? 0 },
      });
      if (result.response.status === 409) {
        await reload();
      }
      return {
        error: result.error,
        response: result.response,
        text: "The choice of pages was saved.",
        problem: result.response.ok ? undefined : await refusal(result.error, result.response),
      };
    });

  const remove = () =>
    act(async (): Promise<ActionResult> => {
      const { error, response } = await api.DELETE("/api/v1/page-service");
      setRemoving(false);
      if (response.ok) {
        screen.back(true);
      }
      return { error, response, text: "The page service was removed." };
    });

  const dialogs = secret ? (
    <SecretDialog
      secret={secret}
      onClose={closeSecret}
      title="Copy the signing secret now"
      label="Signing secret"
      keptAs="It is kept sealed so that the platform can sign with it, and cannot be shown again."
      testId="page-service-secret-dialog"
      inputId="page-service-secret-value"
    />
  ) : null;

  const items = service === undefined ? undefined : service ? [service] : [];

  if (screen.creating && catalogue && items) {
    return (
      <>
        <PageServiceForm
          key="new"
          title="Register the page service"
          submitLabel="Register the service"
          catalogue={catalogue}
          busy={busy}
          messages={messages}
          onCancel={() => screen.back()}
          onSubmit={(address) => void make(address)}
        />
        {dialogs}
      </>
    );
  }

  const openId = screen.openId;
  if (openId && items && !service) {
    return (
      <>
        <MissingDetail listLabel="Page service" onBack={() => screen.back()} what="There is no page service." />
        {dialogs}
      </>
    );
  }

  if (service && openId === service.id && editing && catalogue) {
    return (
      <>
        <PageServiceForm
          key={service.id}
          title="Change the address"
          submitLabel="Save the address"
          catalogue={catalogue}
          initial={service}
          busy={busy}
          messages={messages}
          onCancel={() => setEditing(false)}
          onSubmit={(address) => void update(service, address)}
        />
        {dialogs}
      </>
    );
  }

  if (service && openId === service.id) {
    const off = isSwitchedOff(service);
    return (
      <>
        <DetailPage
          listLabel="Page service"
          onBack={() => screen.back()}
          title="Page service"
          notices={messages}
          testId="page-service"
          actions={
            offersManage ? (
              <>
                {off ? (
                  <button type="button" className="button button-secondary" disabled={busy} onClick={() => setEditing(true)}>
                    Change the address
                  </button>
                ) : null}
                <button type="button" className="button button-secondary" disabled={busy} onClick={() => void test()}>
                  Send a test
                </button>
                {off ? (
                  <button type="button" className="button button-secondary" disabled={busy} onClick={() => void switchTo(service, true)}>
                    Switch on
                  </button>
                ) : (
                  <button type="button" className="button button-secondary" disabled={busy} onClick={() => void switchTo(service, false)}>
                    Switch off
                  </button>
                )}
                <button type="button" className="button button-secondary" disabled={busy} onClick={() => setRotating(true)}>
                  Make a new signing secret
                </button>
                {off ? (
                  <button type="button" className="button button-danger" disabled={busy} onClick={() => setRemoving(true)}>
                    Remove
                  </button>
                ) : null}
              </>
            ) : null
          }
        >
          <DetailSection title="Detail">
            <DetailGrid>
              <DetailItem label="Address" tone="mono" wide>
                {service.address}
              </DetailItem>
              <DetailItem label="State">
                <Tag tone={service.running ? "ok" : "quiet"}>{service.running ? "Running" : "Stopped"}</Tag>{" "}
                <span>{stateWords(service.state)}</span>
                {isFailing(service) ? (
                  <>
                    {" "}
                    <Tag tone="error">Failing</Tag>
                  </>
                ) : null}
              </DetailItem>
              <DetailItem label="Address tested">{service.verified ? "Yes, as it stands now" : "No: send a test"}</DetailItem>
              <DetailItem label="Registered">{whenWords(service.createdAt, "")}</DetailItem>
              <DetailItem label="Last answered" tone={service.lastSuccessAt ? undefined : "muted"}>
                {whenWords(service.lastSuccessAt, "Never")}
              </DetailItem>
              <DetailItem label="Last failure" tone={service.lastFailureAt ? undefined : "muted"}>
                {service.lastFailureAt
                  ? `${whenWords(service.lastFailureAt, "")}: ${service.lastFailureWords ?? ""}`.trim()
                  : "None"}
              </DetailItem>
            </DetailGrid>
            {catalogue ? <p className="hint">{catalogue.actsAs}</p> : null}
          </DetailSection>
          <DetailSection title="Pages that may use it" stack>
            <p data-testid="page-service-pages">{pagesWords(service)}</p>
            {offersManage && catalogue ? (
              <PagesChoice
                key={`${service.version}`}
                service={service}
                catalogue={catalogue}
                busy={busy}
                onSave={(all, pages) => void savePages(service, all, pages)}
              />
            ) : null}
          </DetailSection>
          <DetailSection title="Signing secret">
            <DetailGrid>
              <DetailItem label="Secret number">{`Secret ${service.secretNumber ?? ""}`.trim()}</DetailItem>
              <DetailItem label="Made">{whenWords(service.secretMadeAt, "")}</DetailItem>
              {service.previousSecretUntil ? (
                <DetailItem label="The old secret also signs until">{whenWords(service.previousSecretUntil, "")}</DetailItem>
              ) : null}
            </DetailGrid>
            {offersManage && service.previousSecretUntil ? (
              <button type="button" className="link-button" disabled={busy} onClick={() => void endOverlap()}>
                Stop the old secret now
              </button>
            ) : null}
            {catalogue ? <p className="hint">{catalogue.secretOnce}</p> : null}
            {catalogue ? <p className="hint">{catalogue.outcomeUnknown}</p> : null}
          </DetailSection>
        </DetailPage>
        {rotating ? (
          <RotateDialog catalogue={catalogue} busy={busy} onClose={() => setRotating(false)} onRotate={(hours) => void rotate(hours)} />
        ) : null}
        {removing ? (
          <Modal title="Remove the page service?" onClose={() => setRemoving(false)} testId="page-service-remove">
            <p>Its signing secrets are removed. Custom pages that call it are refused until another service is registered.</p>
            <div className="form-actions">
              <button type="button" className="button button-secondary" onClick={() => setRemoving(false)}>
                Cancel
              </button>
              <button type="button" className="button button-danger" disabled={busy} onClick={() => void remove()}>
                Remove the page service
              </button>
            </div>
          </Modal>
        ) : null}
        {dialogs}
      </>
    );
  }

  return (
    <>
      <ListPage<PageService>
        title="Page service"
        items={items}
        failure={failure}
        rowKey={(row) => row.id}
        primaryHeader="Address"
        primary={(row) => row.address}
        columns={[
          { key: "pages", header: "Pages", kind: "muted", cell: (row) => pagesWords(row) },
          { key: "last", header: "Last answered", kind: "muted", cell: (row) => whenWords(row.lastSuccessAt, "Never") },
          {
            key: "state",
            header: "State",
            kind: "tag",
            cell: (row) => (
              <>
                <Tag tone={row.running ? "ok" : "quiet"}>{row.running ? "Running" : "Stopped"}</Tag>
                {isFailing(row) ? (
                  <>
                    {" "}
                    <Tag tone="error">Failing</Tag>
                  </>
                ) : null}
              </>
            ),
          },
        ]}
        onOpen={(row) => {
          setEditing(false);
          setRotating(false);
          screen.open(row.id);
        }}
        searchText={(row) => row.address}
        onNew={offersManage && catalogue && service === null ? screen.create : undefined}
        newLabel="Register the page service"
        notices={messages}
        emptyText="No page service has been registered yet."
        testId="page-service-list"
        rowTestId="page-service-row"
      />
      {dialogs}
    </>
  );
}

/** Which custom pages may use the service: every page, those made later too, or only the ticked ones. */
function PagesChoice({
  service,
  catalogue,
  busy,
  onSave,
}: {
  service: PageService;
  catalogue: PageServiceCatalogue;
  busy: boolean;
  onSave: (allPages: boolean, pages: string[]) => void;
}) {
  const [all, setAll] = useState(service.allPages ?? false);
  const [ticked, setTicked] = useState<Set<string>>(
    () => new Set(catalogue.pages.filter((page) => page.allowed).map((page) => page.apiName)),
  );
  const toggle = (apiName: string, on: boolean) =>
    setTicked((current) => {
      const next = new Set(current);
      if (on) {
        next.add(apiName);
      } else {
        next.delete(apiName);
      }
      return next;
    });
  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    onSave(all, all ? [] : chosenPages(catalogue.pages, ticked));
  };
  return (
    <form onSubmit={submit} noValidate data-testid="page-service-pages-form">
      <div className="field">
        <label>
          <input type="radio" name="page-service-pages" checked={all} onChange={() => setAll(true)} /> All custom pages, those
          made later too
        </label>
        <label>
          <input type="radio" name="page-service-pages" checked={!all} onChange={() => setAll(false)} /> Only these pages
        </label>
      </div>
      {all ? null : (
        <div className="field" role="group" aria-label="Pages">
          {catalogue.pages.length === 0 ? <span className="hint">There is no custom page yet.</span> : null}
          {catalogue.pages.map((page) => (
            <label key={page.apiName}>
              <input
                type="checkbox"
                checked={ticked.has(page.apiName)}
                onChange={(event) => toggle(page.apiName, event.target.checked)}
              />{" "}
              {page.label}
            </label>
          ))}
          <span className="hint">With none ticked, no page may use the service.</span>
        </div>
      )}
      <button type="submit" className="button button-secondary" disabled={busy}>
        Save the choice
      </button>
    </form>
  );
}

/** Making a new signing secret: how long the old one keeps signing as well, so that the service can change over. */
function RotateDialog({
  catalogue,
  busy,
  onClose,
  onRotate,
}: {
  catalogue: PageServiceCatalogue | undefined;
  busy: boolean;
  onClose: () => void;
  onRotate: (overlapHours: number) => void;
}) {
  const [overlap, setOverlap] = useState("0");
  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const hours = Number.parseInt(overlap, 10);
    onRotate(Number.isFinite(hours) && hours > 0 ? hours : 0);
  };
  return (
    <Modal title="Make a new signing secret" onClose={onClose} testId="page-service-rotate">
      <form onSubmit={submit} noValidate>
        <p>
          The old secret stops signing at once, unless you give it a time to overlap: during that time every call carries two
          signatures and your service accepts either, so it can be changed over without refusing a call. If the old secret
          leaked, end it now.
        </p>
        <div className="field">
          <label htmlFor="page-service-overlap">Hours the old secret keeps signing</label>
          <input
            id="page-service-overlap"
            type="number"
            min={0}
            max={catalogue?.maxOverlapHours}
            value={overlap}
            onChange={(event) => setOverlap(event.target.value)}
          />
          {catalogue?.maxOverlapHours ? <span className="hint">{`0 ends it now; at most ${catalogue.maxOverlapHours}.`}</span> : null}
        </div>
        <div className="form-actions">
          <button type="button" className="button button-secondary" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="button" disabled={busy}>
            Make the new secret
          </button>
        </div>
      </form>
    </Modal>
  );
}
