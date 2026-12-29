"use client";

import { useEffect, useId, useMemo, useRef, useState } from "react";

/** One thing a person may pick: the code that is sent and the words that are shown. */
export interface PickOption {
  code: string;
  label: string;
}

/**
 * A list to pick from, in a small panel that opens under a button: a search box that narrows what is shown, one choice or
 * several (checkboxes), and, when several are allowed, "Select shown" and "Clear". It closes on Escape and on a click away,
 * and when only one may be chosen it closes on the choice. It decides nothing: the options are what the server offered, and
 * it only tells the page which codes are chosen.
 *
 * <p>In the single form the first row is "Default" (no code), because a filter that takes one choice starts with none. In
 * the several form no code chosen means every value counts, and the button says "All".
 */
export function PickList({
  label,
  options,
  value,
  onChange,
  multiple,
  emptyWords = "All",
  withoutDefault = false,
  testId,
}: {
  label: string;
  options: readonly PickOption[];
  value: readonly string[];
  onChange: (next: string[]) => void;
  multiple: boolean;
  /** What the button says when nothing is chosen. */
  emptyWords?: string;
  /** Single form only: leave out the "Default" row, because a choice must be made. */
  withoutDefault?: boolean;
  testId?: string;
}) {
  const [open, setOpen] = useState(false);
  const [search, setSearch] = useState("");
  const ids = useId();
  const box = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const searchBox = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (!open) {
      return;
    }
    searchBox.current?.focus();
    const click = (event: MouseEvent) => {
      if (!box.current?.contains(event.target as Node)) {
        setOpen(false);
      }
    };
    const key = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        setOpen(false);
        button.current?.focus();
      }
    };
    document.addEventListener("mousedown", click);
    document.addEventListener("keydown", key);
    return () => {
      document.removeEventListener("mousedown", click);
      document.removeEventListener("keydown", key);
    };
  }, [open]);

  const shown = useMemo(() => {
    const words = search.trim().toLowerCase();
    return words === "" ? options : options.filter((option) => option.label.toLowerCase().includes(words));
  }, [options, search]);

  const chosen = options.filter((option) => value.includes(option.code));
  const summary =
    chosen.length === 0 ? emptyWords : chosen.length <= 2 ? chosen.map((option) => option.label).join(", ") : `${chosen.length} selected`;

  function close() {
    setOpen(false);
    setSearch("");
  }

  function toggle(code: string, on: boolean) {
    if (!multiple) {
      onChange(on ? [code] : []);
      close();
      return;
    }
    onChange(on ? [...value, code] : value.filter((one) => one !== code));
  }

  return (
    <div className="pick" ref={box} data-testid={testId}>
      <button
        type="button"
        ref={button}
        className="pick-button"
        aria-haspopup="true"
        aria-expanded={open}
        aria-controls={`${ids}-panel`}
        aria-label={`${label}: ${summary}`}
        onClick={() => (open ? close() : setOpen(true))}
      >
        <span className="pick-summary">{summary}</span>
        <span className="pick-caret" aria-hidden="true" />
      </button>
      {open ? (
        <div className="pick-panel" id={`${ids}-panel`} role="group" aria-label={label}>
          <input
            ref={searchBox}
            type="search"
            className="pick-search"
            placeholder="Search"
            aria-label={`Search ${label}`}
            value={search}
            onChange={(event) => setSearch(event.target.value)}
          />
          {multiple ? (
            <div className="pick-actions">
              <button
                type="button"
                className="link-button"
                onClick={() => onChange(Array.from(new Set([...value, ...shown.map((option) => option.code)])))}
              >
                Select shown
              </button>
              <button type="button" className="link-button" onClick={() => onChange([])}>
                Clear
              </button>
            </div>
          ) : null}
          <ul className="pick-list">
            {!multiple && !withoutDefault ? (
              <li>
                <label className="check">
                  <input type="radio" name={`${ids}-one`} checked={value.length === 0} onChange={() => toggle("", false)} />
                  Default
                </label>
              </li>
            ) : null}
            {shown.map((option) => (
              <li key={option.code}>
                <label className="check">
                  <input
                    type={multiple ? "checkbox" : "radio"}
                    name={multiple ? undefined : `${ids}-one`}
                    checked={value.includes(option.code)}
                    onChange={(event) => toggle(option.code, multiple ? event.target.checked : true)}
                  />
                  {option.label}
                </label>
              </li>
            ))}
          </ul>
          {options.length === 0 ? <p className="hint">Nothing to choose from.</p> : null}
          {options.length > 0 && shown.length === 0 ? <p className="hint">Nothing matches.</p> : null}
        </div>
      ) : null}
    </div>
  );
}
