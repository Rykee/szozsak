import { field, int, InvalidResponse, isRecord, list, nullable, oneOf, strings, text } from "./parse";

export type Mark = "GREEN" | "YELLOW" | "GREY";
export type GameStatus = "IN_PROGRESS" | "WON" | "LOST";
export type Attempt = { letters: string[]; marks: Mark[] };
export type Answer = { word: string; letters: string[] };
/** One player's board: what both the daily game and a match return for the caller. */
export type Board = {
  wordLength: number;
  maxAttempts: number;
  status: GameStatus;
  attemptsLeft: number;
  attempts: Attempt[];
  answer: Answer | null;
};

/** The game state the backend returns from GET /api/puzzle/today and POST /api/puzzle/today/attempts. */
export type GameView = Board & { puzzleNumber: number };

export const MARKS: readonly Mark[] = ["GREEN", "YELLOW", "GREY"];
export const STATUSES: readonly GameStatus[] = ["IN_PROGRESS", "WON", "LOST"];

export function parseAttempt(value: unknown): Attempt {
  if (!isRecord(value)) throw new InvalidResponse("attempt is not an object");
  const letters = strings(field(value, "letters"), "letters");
  const marks = list(field(value, "marks"), "marks").map((mark) => oneOf(MARKS, mark, "mark"));
  if (marks.length !== letters.length) throw new InvalidResponse("marks and letters differ in length");
  return { letters, marks };
}

export function parseAnswer(value: unknown): Answer {
  if (!isRecord(value)) throw new InvalidResponse("answer is not an object");
  return { word: text(field(value, "word"), "answer.word"), letters: strings(field(value, "letters"), "answer.letters") };
}

/** Parses an untrusted response body (or the "you" part of a match) into a Board, or throws InvalidResponse. */
export function parseBoard(value: unknown): Board {
  if (!isRecord(value)) throw new InvalidResponse("board is not an object");
  return {
    wordLength: int(field(value, "wordLength"), "wordLength"),
    maxAttempts: int(field(value, "maxAttempts"), "maxAttempts"),
    status: oneOf(STATUSES, field(value, "status"), "status"),
    attemptsLeft: int(field(value, "attemptsLeft"), "attemptsLeft"),
    attempts: list(field(value, "attempts"), "attempts").map(parseAttempt),
    answer: nullable(field(value, "answer"), parseAnswer),
  };
}

export function parseGameView(value: unknown): GameView {
  if (!isRecord(value)) throw new InvalidResponse("game is not an object");
  return { puzzleNumber: int(field(value, "puzzleNumber"), "puzzleNumber"), ...parseBoard(value) };
}

/** The player's record from GET /api/stats. */
export type Stats = { played: number; wins: number; winRate: number; currentStreak: number; longestStreak: number };

export function parseStats(value: unknown): Stats {
  if (!isRecord(value)) throw new InvalidResponse("stats is not an object");
  return {
    played: int(field(value, "played"), "played"),
    wins: int(field(value, "wins"), "wins"),
    winRate: int(field(value, "winRate"), "winRate"),
    currentStreak: int(field(value, "currentStreak"), "currentStreak"),
    longestStreak: int(field(value, "longestStreak"), "longestStreak"),
  };
}
