/** Made-up past games for the dev preview's history screens, generated the same way every time. */
import { type Bot, botGuess, botProgress, boardOf, MAX_ATTEMPTS, seeded, WORDS } from "./fake-game";
import { ranked, YOU } from "./fake-match";
import type { DailyHistoryItem, MatchHistoryItem, Page } from "./history";
import type { FinishedView, Player } from "./match";

export const PAGE_SIZE = 20;
const HOUR_MS = 3_600_000;
const DAY_MS = 24 * HOUR_MS;
const CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
const NAMES = ["Zsófi", "Bence", "Kata", "Alíz", "Gábor", "Peti", "Anna", "Dani a nagyon hosszú nevű"];

function wordFor(index: number): readonly string[] {
  return WORDS[index % WORDS.length] ?? WORDS[0] ?? [];
}

function pastCode(index: number): string {
  return Array.from({ length: 5 }, (_, position) => CODE_ALPHABET[(index * 7 + position * 11 + index * position) % CODE_ALPHABET.length]).join("");
}

export type PastMatch = { item: MatchHistoryItem; view: FinishedView };

/** The matches you played before this session, newest first. */
export function pastMatches(count: number, now: number): PastMatch[] {
  return Array.from({ length: count }, (_, index) => pastMatch(index, now));
}

function pastMatch(index: number, now: number): PastMatch {
  const random = seeded(index + 1);
  const answer = wordFor(index + 3);
  const others: Bot[] = Array.from({ length: 2 + (index % 4) }, (_, other) => ({
    name: NAMES[(index + other * 3) % NAMES.length] ?? "Zsófi",
    joinsAfterMs: 0,
    solvesAt: random() < 0.25 ? null : 2 + Math.floor(random() * 4),
    paceMs: 6000 + Math.floor(random() * 6000),
  }));
  const me: Bot = { name: YOU, joinsAfterMs: 0, solvesAt: random() < 0.3 ? null : 2 + Math.floor(random() * 5), paceMs: 7000 };
  const everyone = [me, ...others];
  const players = everyone.map((bot, seed): Player => {
    const progress = botProgress(bot, index * 10 + seed + 1, 600_000, answer);
    return {
      id: String(seed + 1),
      name: bot.name,
      you: bot === me,
      host: seed === 0,
      status: progress.status,
      marks: progress.attempts.map((attempt) => attempt.marks),
      letters: progress.attempts.map((attempt) => attempt.letters),
      attempts: progress.attempts.length,
      solvedInMs: progress.status === "WON" ? progress.doneAtMs : null,
      place: null,
      typed: 0,
      draft: null,
    };
  });
  const standing = ranked(players);
  const mine = standing.find((player) => player.you);
  const myAttempts = botProgress(me, index * 10 + 1, 600_000, answer).attempts;
  const answerView = { word: answer.join(""), letters: [...answer] };
  const code = pastCode(index);
  const view: FinishedView = {
    code,
    status: "FINISHED",
    role: "PLAYER",
    youAreHost: true,
    maxPlayers: 10,
    maxAttempts: MAX_ATTEMPTS,
    timeLimitSeconds: 600,
    you: { ...boardOf(myAttempts, answer, "always"), answer: answerView },
    answer: answerView,
    players: standing,
    spectators: [],
    reactions: [],
    rematch: null,
  };
  return {
    view,
    item: {
      code,
      playedAt: new Date(now - (index + 1) * 9 * HOUR_MS).toISOString(),
      answer: answerView,
      place: mine?.place ?? null,
      attempts: mine?.attempts ?? 0,
      solved: mine?.status === "WON",
      players: standing.length,
    },
  };
}

function isoDay(at: number): string {
  const day = new Date(at);
  return `${day.getFullYear()}-${String(day.getMonth() + 1).padStart(2, "0")}-${String(day.getDate()).padStart(2, "0")}`;
}

/** The daily puzzles before `today` that you played, newest first. Every seventh day was skipped. */
export function pastDailies(today: number, now: number): DailyHistoryItem[] {
  const items: DailyHistoryItem[] = [];
  for (let number = today - 1; number >= 2; number--) {
    if (number % 7 === 0) continue;
    const random = seeded(number);
    const solvesAt = random() < 0.2 ? null : 2 + Math.floor(random() * 5);
    const bot: Bot = { name: YOU, joinsAfterMs: 0, solvesAt, paceMs: 1 };
    const answer = wordFor(number);
    const made = solvesAt ?? MAX_ATTEMPTS;
    const attempts = Array.from({ length: made }, (_, nth) => botGuess(bot, number, nth + 1, answer));
    const board = boardOf(attempts, answer, "always");
    items.push({ puzzleNumber: number, date: isoDay(now - (today - number) * DAY_MS), status: board.status, attempts, answer: { word: answer.join(""), letters: [...answer] } });
  }
  return items;
}

/** The page of items that comes after `before` (a key from `keyOf`), or the first page when it is null. */
export function pageAfter<T>(items: readonly T[], before: string | number | null, keyOf: (item: T) => string | number): Page<T> {
  const start = before === null ? 0 : items.findIndex((item) => keyOf(item) === before) + 1;
  return { items: items.slice(start, start + PAGE_SIZE), more: start + PAGE_SIZE < items.length };
}
