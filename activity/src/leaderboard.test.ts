import { describe, expect, it } from "vitest";
import { dailyRowText, formatAverage, matchRowText, parseDailyStandings, parseMatchStandings } from "./leaderboard";
import { InvalidResponse } from "./parse";

const daily = {
  entries: [
    { place: 1, name: "Player 3", you: false, wins: 3, played: 3, averageAttempts: 4.0, currentStreak: 3 },
    { place: 2, name: "Player 2", you: true, wins: 2, played: 2, averageAttempts: 2.5, currentStreak: 1 },
    { place: 4, name: "Játékos", you: false, wins: 0, played: 1, averageAttempts: null, currentStreak: 0 },
  ],
  you: null,
};

describe("leaderboards", () => {
  it("parses the daily board the backend sends", () => {
    const standings = parseDailyStandings(daily);
    expect(standings.entries.map((entry) => entry.place)).toEqual([1, 2, 4]);
    expect(standings.entries[2]?.averageAttempts).toBeNull();
    expect(standings.you).toBeNull();
  });

  it("parses the multiplayer board with your row below the top", () => {
    const standings = parseMatchStandings({
      entries: [{ place: 1, name: "Player 3", you: false, wins: 1, played: 1 }],
      you: { place: 22, name: "Player 2", you: true, wins: 0, played: 1 },
    });
    expect(standings.you).toEqual({ place: 22, name: "Player 2", you: true, wins: 0, played: 1 });
  });

  it("rejects a board missing a field", () => {
    expect(() => parseDailyStandings({ entries: [{ ...daily.entries[0], currentStreak: undefined }], you: null })).toThrow(InvalidResponse);
    expect(() => parseMatchStandings({ entries: [] })).toThrow(InvalidResponse);
  });

  it("words a row the Hungarian way", () => {
    expect(formatAverage(3.45)).toBe("3,5");
    expect(dailyRowText({ place: 2, name: "Bence", you: false, wins: 38, played: 40, averageAttempts: 3.92, currentStreak: 4 })).toEqual({
      place: "2.",
      name: "Bence",
      detail: "40 napból · átlag 3,9 tipp · 🔥 4",
      score: "38",
      scoreLabel: "győzelem",
    });
    expect(dailyRowText({ place: 4, name: "Tamás", you: false, wins: 0, played: 2, averageAttempts: null, currentStreak: 0 }).detail).toBe("2 napból");
    expect(matchRowText({ place: 1, name: "Kata", you: false, wins: 5, played: 9 }).detail).toBe("9 játékból");
  });
});
