import { describe, expect, it } from "vitest";
import { isPlainNumber, markLabel, placing, roundText, changeText } from "./decimals";

describe("exact digits", () => {
  it("rounds half up on the text, away from zero, and never through a floating point number", () => {
    expect(roundText("0.9333333333", 2)).toBe("0.93");
    expect(roundText("0.935", 2)).toBe("0.94");
    expect(roundText("-0.935", 2)).toBe("-0.94");
    expect(roundText("89.96", 1)).toBe("90.0");
    expect(roundText("0.999", 0)).toBe("1");
    expect(roundText("-0.4", 0)).toBe("0");
    // Beyond what a JavaScript number holds: the digits are still the digits.
    expect(roundText("12345678901234567890.123456", 3)).toBe("12345678901234567890.123");
    expect(roundText("12345678901234567890.9996", 3)).toBe("12345678901234567891.000");
  });

  it("leaves a text that needs no rounding exactly as it came", () => {
    expect(roundText("90", 2)).toBe("90");
    expect(roundText("90.1", 3)).toBe("90.1");
    expect(roundText("not a number", 2)).toBe("not a number");
  });

  it("labels a mark with the digits as sent, or rounded when the chart asks, and nothing for no value", () => {
    expect(markLabel("0.9333333333", null)).toBe("0.9333333333");
    expect(markLabel("0.9333333333", 1)).toBe("0.9");
    expect(markLabel(null, 2)).toBe("");
  });

  it("makes a JavaScript number only to place a mark, and none for no value or text", () => {
    expect(placing("90.5")).toBe(90.5);
    expect(placing(null)).toBeNull();
    expect(placing("")).toBeNull();
    expect(placing("on time")).toBeNull();
    expect(isPlainNumber("-12.50")).toBe(true);
    expect(isPlainNumber("1e5")).toBe(false);
  });
});

describe("how far a number tile's value is from the figure it is compared with", () => {
  it("is worked out on the digits, with a sign, and never goes through a floating point number", () => {
    expect(changeText("3", "2")).toBe("+1");
    expect(changeText("2", "3")).toBe("-1");
    expect(changeText("2", "2")).toBe("0");
    expect(changeText("87.5", "85")).toBe("+2.5");
    expect(changeText("85", "87.5")).toBe("-2.5");
    expect(changeText("0.3", "0.1")).toBe("+0.2");
    expect(changeText("100", "99.99")).toBe("+0.01");
    expect(changeText("12345678901234567890.5", "12345678901234567890")).toBe("+0.5");
  });

  it("says nothing when either side is no value or not a number", () => {
    expect(changeText(null, "2")).toBeNull();
    expect(changeText("2", null)).toBeNull();
    expect(changeText("on time", "2")).toBeNull();
    expect(changeText("", "")).toBeNull();
  });
});
