/**
 * Leaderboards for the dev preview. On the daily board you are among the top places; on the multiplayer board
 * you are below the top twenty, so the screen shows your own row after the gap.
 */
import { YOU } from "./fake-match";
import type { DailyEntry, MatchEntry, Standings } from "./leaderboard";

const NAMES = ["Zsófi", "Bence", "Kata", "Dani a nagyon hosszú nevű", "Réka", "Tamás", "Márton", "Lili", "Ádám", "Eszter", "Gergő", "Hanna"];

/** Competition ranking: equal scores share a place and the next place skips. */
function placed<T>(rows: T[], tied: (a: T, b: T) => boolean): (T & { place: number })[] {
  const out: (T & { place: number })[] = [];
  rows.forEach((row, index) => {
    const previous = out[index - 1];
    out.push({ ...row, place: previous !== undefined && tied(rows[index - 1] as T, row) ? previous.place : index + 1 });
  });
  return out;
}

export function fakeDailyStandings(): Standings<DailyEntry> {
  const rows = [
    { name: "Zsófi", you: false, wins: 41, played: 44, averageAttempts: 3.61, currentStreak: 12 },
    { name: YOU, you: true, wins: 38, played: 45, averageAttempts: 3.92, currentStreak: 4 },
    { name: "Bence", you: false, wins: 38, played: 40, averageAttempts: 3.92, currentStreak: 0 },
    { name: "Kata", you: false, wins: 30, played: 39, averageAttempts: 4.2, currentStreak: 2 },
    { name: "Dani a nagyon hosszú nevű", you: false, wins: 12, played: 20, averageAttempts: 4.75, currentStreak: 1 },
    { name: "Réka", you: false, wins: 3, played: 3, averageAttempts: 3, currentStreak: 3 },
    { name: "Tamás", you: false, wins: 0, played: 2, averageAttempts: null, currentStreak: 0 },
  ];
  return { entries: placed(rows, (a, b) => a.wins === b.wins && a.averageAttempts === b.averageAttempts), you: null };
}

export function fakeMatchStandings(): Standings<MatchEntry> {
  const rows = Array.from({ length: 22 }, (_, index) => ({
    name: `${NAMES[index % NAMES.length] ?? "Játékos"}${index >= NAMES.length ? " " + String(index) : ""}`,
    you: false,
    wins: Math.max(0, 25 - index * 1.2) | 0,
    played: 30 + (index % 4),
  }));
  const ranked = placed(rows, (a, b) => a.wins === b.wins && a.played === b.played);
  return { entries: ranked.slice(0, 20), you: { place: 24, name: YOU, you: true, wins: 0, played: 3 } };
}
