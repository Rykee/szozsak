import { describe, expect, it } from "vitest";
import { formatCountdown, formatDuration, isCompleteCode, isWinner, normalizeCode, rankingRows, remainingNow, resultHeadline } from "./match-logic";
import { guessing, player } from "./match-fixtures";

describe("formatDuration", () => {
  it.each([
    [0, "0:00"],
    [999, "0:00"],
    [1000, "0:01"],
    [83000, "1:23"],
    [83999, "1:23"],
    [600000, "10:00"],
    [3725000, "62:05"],
  ])("shows %i ms as %s", (ms, expected) => {
    expect(formatDuration(ms)).toBe(expected);
  });
});

describe("formatCountdown", () => {
  it("rounds partial seconds up, so 0:00 means time is up", () => {
    expect(formatCountdown(600000)).toBe("10:00");
    expect(formatCountdown(540001)).toBe("9:01");
    expect(formatCountdown(1)).toBe("0:01");
    expect(formatCountdown(0)).toBe("0:00");
  });

  it("never goes below zero", () => {
    expect(formatCountdown(-500)).toBe("0:00");
  });
});

describe("remainingNow", () => {
  it("counts down from when the server reported the time", () => {
    expect(remainingNow(60000, 1000, 1000)).toBe(60000);
    expect(remainingNow(60000, 1000, 13000)).toBe(48000);
  });

  it("stops at zero", () => {
    expect(remainingNow(5000, 0, 9000)).toBe(0);
  });
});

describe("match codes", () => {
  it("drops spaces and upper-cases what was typed", () => {
    expect(normalizeCode(" k7 m2q ")).toBe("K7M2Q");
  });

  it("is complete at five characters", () => {
    expect(isCompleteCode("K7M2Q")).toBe(true);
    expect(isCompleteCode("K7M2")).toBe(false);
    expect(isCompleteCode("")).toBe(false);
  });
});

describe("rankingRows", () => {
  const players = [
    player({ name: "Anna", place: 1, attempts: 3, solvedInMs: 83000 }),
    player({ name: "Bence", place: 1, attempts: 3, solvedInMs: 83000, you: true }),
    player({ name: "Csilla", place: 3, attempts: 5, solvedInMs: 200000 }),
    player({ name: "Dani", status: "LOST", place: null, attempts: 6, solvedInMs: null }),
  ];

  it("keeps the server's order and lets ties share a place", () => {
    expect(rankingRows(players).map((row) => [row.place, row.name])).toEqual([
      ["1.", "Anna"],
      ["1.", "Bence"],
      ["3.", "Csilla"],
      ["–", "Dani"],
    ]);
  });

  it("shows attempts and the solve time, or a dash for an unsolved player", () => {
    const rows = rankingRows(players);
    expect(rows[0]).toMatchObject({ attempts: 3, time: "1:23", solved: true });
    expect(rows[3]).toMatchObject({ attempts: 6, time: "–", solved: false });
  });

  it("marks your own row", () => {
    expect(rankingRows(players).map((row) => row.you)).toEqual([false, true, false, false]);
  });

  it("opens only the boards whose letters are known, and numbers namesakes", () => {
    const rows = rankingRows([guessing("Anna"), player({ name: "Bence", letters: null }), guessing("Anna")]);
    expect(rows.map((row) => row.key)).toEqual(["Anna", null, "Anna#2"]);
  });
});

describe("resultHeadline", () => {
  it("congratulates the winner, ties included", () => {
    expect(resultHeadline(player({ you: true, place: 1 }))).toBe("Nyertél!");
  });

  it("names the place of a player who solved it but did not win", () => {
    expect(resultHeadline(player({ you: true, place: 3 }))).toBe("Megoldottad, 3. helyen végeztél.");
  });

  it("is gentle with a player who did not solve it", () => {
    expect(resultHeadline(player({ you: true, place: null, status: "LOST" }))).toBe("Most nem sikerült kitalálnod.");
  });
});

describe("isWinner", () => {
  it("is true when you hold first place, even tied", () => {
    expect(isWinner([player({ place: 1 }), player({ you: true, place: 1 })])).toBe(true);
  });

  it("is false when someone else won or you did not solve it", () => {
    expect(isWinner([player({ place: 1 }), player({ you: true, place: 2 })])).toBe(false);
    expect(isWinner([player({ you: true, place: null, status: "LOST" })])).toBe(false);
  });
});
