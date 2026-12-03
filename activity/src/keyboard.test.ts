import { describe, expect, it } from "vitest";
import { KEY_ROWS, keyMarks } from "./keyboard";
import { MULTI_LETTERS, SINGLE_LETTERS } from "./input";

describe("keyMarks", () => {
  it("keeps the best mark per letter", () => {
    const marks = keyMarks([
      { letters: ["a", "o", "r", "t", "a"], marks: ["GREY", "GREEN", "GREEN", "YELLOW", "GREEN"] },
      { letters: ["t", "o", "sz", "k", "a"], marks: ["GREEN", "GREEN", "GREY", "GREY", "GREEN"] },
    ]);
    expect(marks.get("a")).toBe("GREEN");
    expect(marks.get("t")).toBe("GREEN");
    expect(marks.get("sz")).toBe("GREY");
    expect(marks.get("s")).toBeUndefined();
  });
});

describe("KEY_ROWS", () => {
  it("has every Hungarian letter exactly once", () => {
    const keys = KEY_ROWS.flat();
    expect(new Set(keys).size).toBe(keys.length);
    expect(new Set(keys)).toEqual(new Set([...SINGLE_LETTERS, ...MULTI_LETTERS]));
    expect(keys).toHaveLength(44);
  });
});
