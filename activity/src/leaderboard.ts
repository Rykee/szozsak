import { bool, field, int, InvalidResponse, isRecord, list, nullable, text } from "./parse";

/** One player's daily record. `averageAttempts` is guesses per won day, null with no win. */
export type DailyEntry = {
  place: number;
  name: string;
  you: boolean;
  wins: number;
  played: number;
  averageAttempts: number | null;
  currentStreak: number;
};

/** One player's multiplayer record. A win is first place in a finished match of two or more. */
export type MatchEntry = { place: number; name: string; you: boolean; wins: number; played: number };

/** The top places, and your own row when it is below them. Ties share a place (1, 1, 3). */
export type Standings<E> = { entries: E[]; you: E | null };

export type LeaderboardTab = "daily" | "matches";

/** The words of one leaderboard row. */
export type LeaderboardRowText = { place: string; name: string; detail: string; score: string; scoreLabel: string };

function number(value: unknown, name: string): number {
  if (typeof value !== "number" || !Number.isFinite(value)) throw new InvalidResponse(`${name} is not a number`);
  return value;
}

function parseStandings<E>(value: unknown, parseEntry: (entry: Record<string, unknown>) => E): Standings<E> {
  if (!isRecord(value)) throw new InvalidResponse("leaderboard is not an object");
  const entry = (item: unknown): E => {
    if (!isRecord(item)) throw new InvalidResponse("leaderboard entry is not an object");
    return parseEntry(item);
  };
  return { entries: list(field(value, "entries"), "entries").map(entry), you: nullable(field(value, "you"), entry) };
}

function common(item: Record<string, unknown>): MatchEntry {
  return {
    place: int(field(item, "place"), "place"),
    name: text(field(item, "name"), "name"),
    you: bool(field(item, "you"), "you"),
    wins: int(field(item, "wins"), "wins"),
    played: int(field(item, "played"), "played"),
  };
}

/** Parses the body of GET /api/leaderboard/daily. */
export function parseDailyStandings(value: unknown): Standings<DailyEntry> {
  return parseStandings(value, (item) => ({
    ...common(item),
    averageAttempts: nullable(field(item, "averageAttempts"), (average) => number(average, "averageAttempts")),
    currentStreak: int(field(item, "currentStreak"), "currentStreak"),
  }));
}

/** Parses the body of GET /api/leaderboard/matches. */
export function parseMatchStandings(value: unknown): Standings<MatchEntry> {
  return parseStandings(value, common);
}

const ONE_DECIMAL = new Intl.NumberFormat("hu-HU", { minimumFractionDigits: 1, maximumFractionDigits: 1 });

/** "3,4": guesses per win the Hungarian way. */
export function formatAverage(average: number): string {
  return ONE_DECIMAL.format(average);
}

export function dailyRowText(entry: DailyEntry): LeaderboardRowText {
  const parts = [`${entry.played} napból`];
  if (entry.averageAttempts !== null) parts.push(`átlag ${formatAverage(entry.averageAttempts)} tipp`);
  if (entry.currentStreak > 0) parts.push(`🔥 ${entry.currentStreak}`);
  return { place: `${entry.place}.`, name: entry.name, detail: parts.join(" · "), score: String(entry.wins), scoreLabel: "győzelem" };
}

export function matchRowText(entry: MatchEntry): LeaderboardRowText {
  return { place: `${entry.place}.`, name: entry.name, detail: `${entry.played} játékból`, score: String(entry.wins), scoreLabel: "győzelem" };
}
