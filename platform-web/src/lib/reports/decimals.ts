/**
 * Numbers of a report travel as the digits the server counted (R2, ADR-0314). Nothing here converts a digit string to a
 * JavaScript number except {@link placing}, which exists only to put a mark on a scale. The rounding of a label at a mark
 * works on the text itself, so a long exact number never passes through a floating point value.
 */

const PLAIN = /^-?\d+(\.\d+)?$/;

/** Whether the text is a plain decimal number as the server writes one (digits, one point, an optional minus). */
export function isPlainNumber(text: string | null | undefined): text is string {
  return typeof text === "string" && PLAIN.test(text);
}

/**
 * The position of a number on a scale. This is the one place a digit string becomes a JavaScript number, and the answer
 * is for geometry only: it is never shown and never compared for equality. Null for no value or for text that is not a
 * plain number (the latest value of a label may be text).
 */
export function placing(text: string | null | undefined): number | null {
  if (!isPlainNumber(text)) {
    return null;
  }
  const value = Number(text);
  return Number.isFinite(value) ? value : null;
}

/**
 * The text rounded half up (away from zero) to a number of decimals, written as digits. A text that already has no more
 * decimals than asked is returned as it came, so nothing the server sent is padded or trimmed. Only for the label at a
 * mark: a tooltip and a table always show the digits the server sent.
 */
export function roundText(text: string, decimals: number): string {
  if (!isPlainNumber(text) || !Number.isInteger(decimals) || decimals < 0) {
    return text;
  }
  const negative = text.startsWith("-");
  const [whole = "0", fraction = ""] = (negative ? text.slice(1) : text).split(".");
  if (fraction.length <= decimals) {
    return text;
  }
  const kept = BigInt(whole + fraction.slice(0, decimals));
  const rounded = fraction.charCodeAt(decimals) >= 53 ? kept + 1n : kept;
  const digits = rounded.toString().padStart(decimals + 1, "0");
  const point = digits.length - decimals;
  const body = decimals === 0 ? digits : `${digits.slice(0, point)}.${digits.slice(point)}`;
  return negative && rounded !== 0n ? `-${body}` : body;
}

/** The label at a mark: the digits as sent, or rounded for the number of decimals the chart asks for. */
export function markLabel(text: string | null, decimals: number | null | undefined): string {
  if (text === null) {
    return "";
  }
  return decimals === null || decimals === undefined ? text : roundText(text, decimals);
}
