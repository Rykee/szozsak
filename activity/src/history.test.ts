import { describe, expect, it } from "vitest";
import {
  appendPage,
  dailyBoard,
  dailyCaption,
  dailyCursor,
  dailyRowText,
  formatDay,
  formatPlayedAt,
  matchCursor,
  matchRowText,
  parseDailyHistory,
  parseMatchHistory,
  type DailyHistoryItem,
  type MatchHistoryItem,
} from "./history";
import { InvalidResponse } from "./parse";

const answer = { word: "torna", letters: ["t", "o", "r", "n", "a"] };

const matchItem = { code: "K7M2Q", playedAt: "2026-12-03T18:22:10Z", answer, place: 2, attempts: 4, solved: true, players: 5 };
const dailyItem = {
  puzzleNumber: 47,
  date: "2026-12-02",
  status: "WON",
  attempts: [{ letters: ["t", "o", "r", "n", "a"], marks: ["GREEN", "GREEN", "GREEN", "GREEN", "GREEN"] }],
  answer,
};

function match(code: string): MatchHistoryItem {
  return { code, playedAt: "2026-12-03T18:22:10", answer, place: null, attempts: 6, solved: false, players: 3 };
}

function daily(puzzleNumber: number): DailyHistoryItem {
  return { puzzleNumber, date: "2026-12-02", status: "LOST", attempts: [], answer };
}

describe("parseMatchHistory", () => {
  it("reads a page of finished matches", () => {
    const page = parseMatchHistory({ items: [matchItem, { ...matchItem, code: "ABCDE", place: null, solved: false }], more: true });
    expect(page.more).toBe(true);
    expect(page.items.map((item) => [item.code, item.place, item.solved])).toEqual([
      ["K7M2Q", 2, true],
      ["ABCDE", null, false],
    ]);
    expect(page.items[0]?.answer.word).toBe("torna");
  });

  it("reads an empty last page", () => {
    expect(parseMatchHistory({ items: [], more: false })).toEqual({ items: [], more: false });
  });

  it.each([
    ["a body that is not an object", []],
    ["items that are not a list", { items: "none", more: false }],
    ["a missing more flag", { items: [] }],
    ["a more flag that is text", { items: [], more: "yes" }],
    ["an item without a code", { items: [{ ...matchItem, code: undefined }], more: false }],
    ["an item without an answer", { items: [{ ...matchItem, answer: null }], more: false }],
    ["a place that is text", { items: [{ ...matchItem, place: "second" }], more: false }],
    ["a missing player count", { items: [{ ...matchItem, players: undefined }], more: false }],
    ["an item that is not an object", { items: ["K7M2Q"], more: false }],
  ])("rejects %s", (_name, body) => {
    expect(() => parseMatchHistory(body)).toThrow(InvalidResponse);
  });
});

describe("parseDailyHistory", () => {
  it("reads a page of past daily puzzles with their boards", () => {
    const page = parseDailyHistory({ items: [dailyItem], more: false });
    expect(page.items[0]).toMatchObject({ puzzleNumber: 47, date: "2026-12-02", status: "WON" });
    expect(page.items[0]?.attempts).toHaveLength(1);
    expect(page.items[0]?.answer.letters).toEqual(["t", "o", "r", "n", "a"]);
  });

  it.each([
    ["an unknown status", { ...dailyItem, status: "DRAW" }],
    ["a missing date", { ...dailyItem, date: undefined }],
    ["an attempt whose marks do not fit its letters", { ...dailyItem, attempts: [{ letters: ["a"], marks: [] }] }],
    ["a missing answer", { ...dailyItem, answer: undefined }],
    ["a puzzle number that is text", { ...dailyItem, puzzleNumber: "47" }],
  ])("rejects %s", (_name, item) => {
    expect(() => parseDailyHistory({ items: [item], more: false })).toThrow(InvalidResponse);
  });
});

describe("history paging", () => {
  it("asks for the first page with no cursor, then after the last item", () => {
    expect(matchCursor([])).toBeNull();
    expect(matchCursor([match("AAAAA"), match("BBBBB")])).toBe("BBBBB");
    expect(dailyCursor([])).toBeNull();
    expect(dailyCursor([daily(47), daily(46)])).toBe(46);
  });

  it("appends the next page and takes its more flag", () => {
    const first = { items: [match("AAAAA"), match("BBBBB")], more: true };
    const merged = appendPage(first, { items: [match("CCCCC")], more: false }, (item) => item.code);
    expect(merged.items.map((item) => item.code)).toEqual(["AAAAA", "BBBBB", "CCCCC"]);
    expect(merged.more).toBe(false);
  });

  it("does not list an item twice when a page repeats one", () => {
    const first = { items: [daily(47), daily(46)], more: true };
    const merged = appendPage(first, { items: [daily(46), daily(45)], more: true }, (item) => item.puzzleNumber);
    expect(merged.items.map((item) => item.puzzleNumber)).toEqual([47, 46, 45]);
    expect(merged.more).toBe(true);
  });

  it("walks a whole history 20 at a time", () => {
    const all = Array.from({ length: 45 }, (_, index) => daily(45 - index));
    const fetchPage = (before: number | null) => {
      const start = before === null ? 0 : all.findIndex((item) => item.puzzleNumber === before) + 1;
      return { items: all.slice(start, start + 20), more: start + 20 < all.length };
    };
    let list = fetchPage(null);
    while (list.more) list = appendPage(list, fetchPage(dailyCursor(list.items)), (item) => item.puzzleNumber);
    expect(list.items).toHaveLength(45);
    expect(list.items.at(-1)?.puzzleNumber).toBe(1);
  });
});

describe("past daily boards", () => {
  const played = { letters: ["a", "b", "c", "d", "e"], marks: ["GREY", "GREY", "GREY", "GREY", "GREY"] as const };

  it("draws a day as a standard board with its answer", () => {
    const item: DailyHistoryItem = { ...daily(47), status: "WON", attempts: [{ letters: played.letters, marks: [...played.marks] }] };
    expect(dailyBoard(item)).toEqual({ wordLength: 5, maxAttempts: 6, status: "WON", attemptsLeft: 0, attempts: item.attempts, answer });
  });

  it("counts the attempts left on a day that was never finished", () => {
    expect(dailyBoard({ ...daily(47), status: "IN_PROGRESS" })).toMatchObject({ attemptsLeft: 6 });
  });

  it("words how each day went", () => {
    const attempts = [{ letters: played.letters, marks: [...played.marks] }];
    expect(dailyCaption({ ...daily(47), status: "WON", attempts })).toBe("Kitaláltad 1/6 tippből!");
    expect(dailyCaption(daily(47))).toBe("Nem sikerült kitalálnod.");
    expect(dailyCaption({ ...daily(47), status: "IN_PROGRESS" })).toBe("Ezt a napot nem fejezted be.");
  });
});

describe("dates", () => {
  const now = new Date(2026, 11, 20);

  it("writes a calendar day in Hungarian, with the year only when it is not this year", () => {
    expect(formatDay("2026-12-02", now)).toBe("dec. 2.");
    expect(formatDay("2025-03-09", now)).toBe("2025. márc. 9.");
  });

  it("returns text it cannot read as it is", () => {
    expect(formatDay("tegnap", now)).toBe("tegnap");
    expect(formatPlayedAt("tegnap", now)).toBe("tegnap");
  });

  it("writes a match's start in the viewer's own time", () => {
    expect(formatPlayedAt("2026-12-03T18:22:10", now)).toBe("dec. 3. 18:22");
    expect(formatPlayedAt("2025-01-05T07:05:00", now)).toBe("2025. jan. 5. 07:05");
  });
});

describe("row texts", () => {
  const now = new Date(2026, 11, 20);

  it("describes a solved match by place, and an unsolved one plainly", () => {
    const solved = matchRowText({ ...match("K7M2Q"), place: 2, solved: true, attempts: 4, players: 5 }, now);
    expect(solved).toEqual({ title: "TORNA", detail: "dec. 3. 18:22 · 5 játékos · 4 tipp", outcome: "2. hely" });
    expect(matchRowText(match("K7M2Q"), now).outcome).toBe("nem fejtetted meg");
  });

  it("describes a daily puzzle by number, day and result", () => {
    const won = dailyRowText({ ...daily(47), status: "WON", attempts: [{ letters: ["a"], marks: ["GREY"] }] }, now);
    expect(won).toEqual({ title: "TORNA", detail: "#47 · dec. 2. · 1 tipp", outcome: "kitaláltad" });
    expect(dailyRowText(daily(46), now).outcome).toBe("nem sikerült");
    expect(dailyRowText({ ...daily(46), status: "IN_PROGRESS" }, now).outcome).toBe("félbehagyva");
  });
});
