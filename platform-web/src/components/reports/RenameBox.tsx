"use client";

import { useState } from "react";

/**
 * The small box that turns the name of an item into text to edit (B2, "Rename"): Enter keeps what was typed, Escape leaves
 * the name as it was, and an empty text gives the item back its own name. What is typed is data, drawn as text.
 */
export function RenameBox({
  name,
  value,
  most,
  onKeep,
  onCancel,
}: {
  /** What the item is called now, for the box's own label. */
  name: string;
  value: string;
  most: number;
  onKeep: (text: string) => void;
  onCancel: () => void;
}) {
  const [text, setText] = useState(value);
  return (
    <span className="report-rename" role="group" aria-label={`Rename ${name}`}>
      <input
        type="text"
        aria-label={`New name of ${name}`}
        autoFocus
        maxLength={most}
        value={text}
        onChange={(event) => setText(event.target.value)}
        onKeyDown={(event) => {
          if (event.key === "Enter") {
            event.preventDefault();
            onKeep(text);
          } else if (event.key === "Escape") {
            event.preventDefault();
            event.stopPropagation();
            onCancel();
          }
        }}
      />
      <button type="button" className="button button-secondary" onClick={() => onKeep(text)}>
        Keep
      </button>
      <button type="button" className="link-button" onClick={onCancel}>
        Cancel
      </button>
    </span>
  );
}
