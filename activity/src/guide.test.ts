import { describe, expect, it } from "vitest";
import { demoFrames, GUIDE } from "./guide";
import { letterCount, lettersOf } from "./input";

describe("demoFrames", () => {
  it("types a row one key at a time, with Space joining s and z", () => {
    const frames = demoFrames([{ keys: "asz tal" }]);
    expect(frames.map((frame) => lettersOf(frame.current).join("·"))).toEqual(
      expect.arrayContaining(["a·s·z", "a·sz", "a·sz·t·a·l"]),
    );
    expect(frames.find((frame) => frame.key !== null)?.key).toBe("Szóköz");
  });

  it("joins a pair by itself when a letter more than fits is typed", () => {
    const frames = demoFrames([{ keys: "asz tal" }, { keys: "asztal" }]);
    const last = frames.at(-1);
    expect(lettersOf(last?.current ?? []).join("·")).toBe("a·sz·t·a·l");
    expect(last?.key).toBe("Magától összeolvad");
    expect(last?.board.maxAttempts).toBe(1);
    expect(frames.filter((frame) => frame.current.length === 1)).toHaveLength(2);
  });

  it("joins two equal letters into one doubled tile", () => {
    const last = demoFrames([{ keys: "visz sz  a" }]).at(-1);
    expect(last?.current).toEqual([
      { letter: "v", double: false },
      { letter: "i", double: false },
      { letter: "sz", double: true },
      { letter: "a", double: false },
    ]);
  });

  it("plays a marked row and flips it over before typing the next", () => {
    const frames = demoFrames([
      { keys: "kapor", marks: ["YELLOW", "GREY", "GREY", "GREEN", "GREEN"] },
      { keys: "cukor", marks: ["GREEN", "GREEN", "GREEN", "GREEN", "GREEN"] },
    ]);
    const firstReveal = frames.findIndex((frame) => frame.revealRow === 0);
    expect(frames[firstReveal]?.board.attempts).toEqual([
      { letters: ["k", "a", "p", "o", "r"], marks: ["YELLOW", "GREY", "GREY", "GREEN", "GREEN"] },
    ]);
    expect(frames[firstReveal]?.current).toEqual([]);
    expect(frames.at(-1)?.board.attempts).toHaveLength(2);
  });
});

describe("GUIDE", () => {
  it("only shows rows that fill the board, with a mark for every letter", () => {
    for (const section of GUIDE) {
      for (const row of section.demo ?? []) {
        const last = demoFrames([row]).at(-1);
        const letters = last?.board.attempts[0]?.letters ?? lettersOf(last?.current ?? []);
        expect(letters, row.keys).toHaveLength(5);
        if (row.marks !== undefined) expect(row.marks, row.keys).toHaveLength(5);
        else expect(letterCount(last?.current ?? []), row.keys).toBe(5);
      }
    }
  });
});
