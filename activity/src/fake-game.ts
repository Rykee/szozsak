/** The game rules of the dev preview's fake server: scoring, boards, and a seeded random source. */
import { ApiError } from "./api";
import type { Attempt, Board, GameStatus, Mark } from "./game";

export type FakeOptions = {
  /** The daily answer, as letters. */
  dailyAnswer: readonly string[];
  /** The answer of the first match, as letters. Later matches use other words. */
  matchAnswer: readonly string[];
  /** The match time limit. */
  limitSeconds: number;
  /** The Discord Activity instance whose open matches the home screen lists, or null for none. */
  instanceId: string | null;
};

export const WORD_LENGTH = 5;
export const MAX_ATTEMPTS = 6;
const LETTER_POOL = ["a", "e", "i", "o", "r", "s", "t", "n", "k", "l", "m", "d", "gy", "ny", "sz", "cs", "á", "é"];

/** Words the preview draws its past games from, as letters. */
export const WORDS: readonly (readonly string[])[] = [
  ["t", "o", "r", "n", "a"],
  ["sz", "e", "r", "d", "a"],
  ["a", "b", "l", "a", "k"],
  ["m", "ó", "k", "u", "s"],
  ["f", "e", "cs", "k", "e"],
  ["sz", "a", "m", "á", "r"],
  ["t", "á", "ny", "é", "r"],
  ["k", "e", "ny", "é", "r"],
  ["h", "á", "z", "a", "k"],
  ["a", "l", "m", "á", "k"],
];

export function score(guess: readonly string[], answer: readonly string[]): Mark[] {
  const marks: Mark[] = guess.map((letter, i) => (letter === answer[i] ? "GREEN" : "GREY"));
  const left = answer.filter((letter, i) => guess[i] !== letter);
  guess.forEach((letter, i) => {
    const at = left.indexOf(letter);
    if (marks[i] !== "GREEN" && at >= 0) {
      marks[i] = "YELLOW";
      left.splice(at, 1);
    }
  });
  return marks;
}

/** The daily game shows the answer once you are done. A match keeps it back until you see all. */
export type Reveal = "when-over" | "never" | "always";

export function boardOf(attempts: Attempt[], answer: readonly string[], reveal: Reveal, maxAttempts = MAX_ATTEMPTS): Board {
  const won = attempts.some((attempt) => attempt.marks.every((mark) => mark === "GREEN"));
  const status: GameStatus = won ? "WON" : attempts.length >= maxAttempts ? "LOST" : "IN_PROGRESS";
  return {
    wordLength: WORD_LENGTH,
    maxAttempts,
    status,
    attemptsLeft: status === "IN_PROGRESS" ? maxAttempts - attempts.length : 0,
    attempts,
    answer: reveal === "always" || (reveal === "when-over" && status !== "IN_PROGRESS") ? { word: answer.join(""), letters: [...answer] } : null,
  };
}

export function checkGuess(letters: readonly string[]): void {
  if (letters.length !== WORD_LENGTH) throw new ApiError(422, "INVALID_WORD", "Nem megfelelő hosszúságú szó.");
  if (letters.join("") === "xxxxx") throw new ApiError(422, "NOT_IN_WORD_LIST", "Nincs ilyen szó a szólistában.");
}

export function seeded(seed: number): () => number {
  let state = seed >>> 0;
  return () => {
    state = (state + 0x6d2b79f5) >>> 0;
    let t = state;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** A simulated player: when they join, which guess solves it (null: never), and how fast they guess. */
export type Bot = {
  name: string;
  joinsAfterMs: number;
  solvesAt: number | null;
  paceMs: number;
};

/** A bot's nth guess: more letters right as it goes, the answer itself on the guess that solves it. */
export function botGuess(bot: Bot, seed: number, nth: number, answer: readonly string[]): Attempt {
  const random = seeded(seed * 100 + nth);
  const letters = answer.map((letter) => {
    if (nth === bot.solvesAt || random() < Math.min(0.2 + nth * 0.2, 0.8)) return letter;
    return LETTER_POOL[Math.floor(random() * LETTER_POOL.length)] ?? "a";
  });
  // Only the solving guess may be the answer.
  if (nth !== bot.solvesAt && letters.every((letter, i) => letter === answer[i])) letters[letters.length - 1] = "q";
  return { letters, marks: score(letters, answer) };
}

export type BotProgress = { attempts: Attempt[]; status: GameStatus; doneAtMs: number | null };

/** A bot that would solve it after the attempt limit loses at the limit. */
export function botProgress(bot: Bot, seed: number, elapsedMs: number, answer: readonly string[], maxAttempts = MAX_ATTEMPTS): BotProgress {
  const solves = bot.solvesAt !== null && bot.solvesAt <= maxAttempts;
  const total = solves ? (bot.solvesAt ?? maxAttempts) : maxAttempts;
  const made = Math.min(total, Math.floor(elapsedMs / bot.paceMs));
  const attempts = Array.from({ length: made }, (_, index) => botGuess(bot, seed, index + 1, answer));
  if (made < total) return { attempts, status: "IN_PROGRESS", doneAtMs: null };
  return { attempts, status: solves ? "WON" : "LOST", doneAtMs: total * bot.paceMs };
}

const THINKING_SHARE = 0.4;
const TYPING_SHARE = 0.5;

/**
 * The letters of its next guess the bot has typed by now: after each guess it thinks for a while, then types
 * one letter at a time and sends the row before its next guess is due.
 */
export function botDraft(bot: Bot, seed: number, elapsedMs: number, answer: readonly string[], maxAttempts = MAX_ATTEMPTS): string[] {
  const progress = botProgress(bot, seed, elapsedMs, answer, maxAttempts);
  if (progress.status !== "IN_PROGRESS") return [];
  const made = progress.attempts.length;
  const typing = elapsedMs - made * bot.paceMs - bot.paceMs * THINKING_SHARE;
  if (typing < 0) return [];
  const count = Math.min(answer.length, 1 + Math.floor(typing / ((bot.paceMs * TYPING_SHARE) / answer.length)));
  return botGuess(bot, seed, made + 1, answer).letters.slice(0, count);
}
