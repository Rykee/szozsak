import type { Player } from "./match";

function clock(totalSeconds: number): string {
  const seconds = Math.max(0, totalSeconds);
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, "0")}`;
}

/** A solve time such as 1:23. Partial seconds are dropped, the way a stopwatch reads. */
export function formatDuration(ms: number): string {
  return clock(Math.floor(ms / 1000));
}

/** Time left such as 9:41. Partial seconds round up, so the clock shows 0:00 only when time is up. */
export function formatCountdown(ms: number): string {
  return clock(Math.ceil(ms / 1000));
}

/** The time left now, given the remainingMs the server reported when the response arrived. */
export function remainingNow(reportedMs: number, receivedAt: number, now: number): number {
  return Math.max(0, reportedMs - (now - receivedAt));
}

/** A code as typed: no spaces, upper case. */
export function normalizeCode(input: string): string {
  return input.replace(/\s+/g, "").toUpperCase();
}

export const CODE_LENGTH = 5;

export function isCompleteCode(code: string): boolean {
  return code.length === CODE_LENGTH;
}

export type RankingRow = {
  /** "1." for a place, "–" for a player who did not solve it. */
  place: string;
  name: string;
  attempts: number;
  /** The solve time, or "–" for a player who did not solve it. */
  time: string;
  you: boolean;
  solved: boolean;
};

/** One row per player for the results table, in the order the server ranked them. */
export function rankingRows(players: readonly Player[]): RankingRow[] {
  return players.map((player) => ({
    place: player.place === null ? "–" : `${player.place}.`,
    name: player.name,
    attempts: player.attempts,
    time: player.solvedInMs === null ? "–" : formatDuration(player.solvedInMs),
    you: player.you,
    solved: player.status === "WON",
  }));
}

/** The line above the results table, from the caller's own row. */
export function resultHeadline(me: Player): string {
  if (me.place === 1) return "Nyertél!";
  if (me.place !== null) return `Megoldottad, ${me.place}. helyen végeztél.`;
  return "Most nem sikerült kitalálnod.";
}

/** Whether the caller came first. Ties for first place count. */
export function isWinner(players: readonly Player[]): boolean {
  return players.some((player) => player.you && player.place === 1);
}
