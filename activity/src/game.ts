/** The game state the backend returns from GET /api/puzzle/today and POST /api/puzzle/today/attempts. */
export type Mark = "GREEN" | "YELLOW" | "GREY";
export type GameStatus = "IN_PROGRESS" | "WON" | "LOST";
export type Attempt = { letters: string[]; marks: Mark[] };
export type Answer = { word: string; letters: string[] };
export type GameView = {
  puzzleNumber: number;
  wordLength: number;
  maxAttempts: number;
  status: GameStatus;
  attemptsLeft: number;
  attempts: Attempt[];
  answer: Answer | null;
};

export class InvalidResponse extends Error {}

const MARKS: readonly Mark[] = ["GREEN", "YELLOW", "GREY"];
const STATUSES: readonly GameStatus[] = ["IN_PROGRESS", "WON", "LOST"];

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function field(record: Record<string, unknown>, key: string): unknown {
  if (!(key in record)) throw new InvalidResponse(`missing ${key}`);
  return record[key];
}

function int(value: unknown, name: string): number {
  if (typeof value !== "number" || !Number.isInteger(value)) throw new InvalidResponse(`${name} is not an integer`);
  return value;
}

function strings(value: unknown, name: string): string[] {
  if (!Array.isArray(value) || !value.every((item) => typeof item === "string")) {
    throw new InvalidResponse(`${name} is not a list of strings`);
  }
  return value;
}

function oneOf<T extends string>(allowed: readonly T[], value: unknown, name: string): T {
  const match = allowed.find((option) => option === value);
  if (match === undefined) throw new InvalidResponse(`${name} is not one of ${allowed.join(", ")}`);
  return match;
}

function parseAttempt(value: unknown): Attempt {
  if (!isRecord(value)) throw new InvalidResponse("attempt is not an object");
  const letters = strings(field(value, "letters"), "letters");
  const marksValue = field(value, "marks");
  if (!Array.isArray(marksValue)) throw new InvalidResponse("marks is not a list");
  const marks = marksValue.map((mark) => oneOf(MARKS, mark, "mark"));
  if (marks.length !== letters.length) throw new InvalidResponse("marks and letters differ in length");
  return { letters, marks };
}

function parseAnswer(value: unknown): Answer | null {
  if (value === null) return null;
  if (!isRecord(value)) throw new InvalidResponse("answer is not an object");
  const word = field(value, "word");
  if (typeof word !== "string") throw new InvalidResponse("answer.word is not a string");
  return { word, letters: strings(field(value, "letters"), "answer.letters") };
}

/** Parses an untrusted response body into a GameView, or throws InvalidResponse. */
export function parseGameView(value: unknown): GameView {
  if (!isRecord(value)) throw new InvalidResponse("game is not an object");
  const attemptsValue = field(value, "attempts");
  if (!Array.isArray(attemptsValue)) throw new InvalidResponse("attempts is not a list");
  return {
    puzzleNumber: int(field(value, "puzzleNumber"), "puzzleNumber"),
    wordLength: int(field(value, "wordLength"), "wordLength"),
    maxAttempts: int(field(value, "maxAttempts"), "maxAttempts"),
    status: oneOf(STATUSES, field(value, "status"), "status"),
    attemptsLeft: int(field(value, "attemptsLeft"), "attemptsLeft"),
    attempts: attemptsValue.map(parseAttempt),
    answer: parseAnswer(field(value, "answer")),
  };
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
