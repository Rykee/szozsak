import { type Answer, type Attempt, type Board, type GameStatus, parseAnswer, parseAttempt, STATUSES } from "./game";
import { STANDARD_ATTEMPTS } from "./match-logic";
import { bool, field, int, InvalidResponse, isRecord, list, nullable, oneOf, text } from "./parse";

/** One page of a history list. `more` says whether asking for the page after the last item finds anything. */
export type Page<T> = { items: T[]; more: boolean };

/** A finished multiplayer match the caller played in. */
export type MatchHistoryItem = {
  code: string;
  /** When the match started, ISO-8601. */
  playedAt: string;
  answer: Answer;
  /** The caller's place, or null if they did not solve it. */
  place: number | null;
  attempts: number;
  solved: boolean;
  /** How many players took part. */
  players: number;
};

/** A past daily puzzle the caller played. */
export type DailyHistoryItem = {
  puzzleNumber: number;
  /** The calendar day, such as 2026-12-02. */
  date: string;
  status: GameStatus;
  attempts: Attempt[];
  answer: Answer;
};

function parsePage<T>(value: unknown, parseItem: (item: unknown) => T): Page<T> {
  if (!isRecord(value)) throw new InvalidResponse("history page is not an object");
  return { items: list(field(value, "items"), "items").map(parseItem), more: bool(field(value, "more"), "more") };
}

function parseMatchHistoryItem(value: unknown): MatchHistoryItem {
  if (!isRecord(value)) throw new InvalidResponse("history item is not an object");
  return {
    code: text(field(value, "code"), "code"),
    playedAt: text(field(value, "playedAt"), "playedAt"),
    answer: parseAnswer(field(value, "answer")),
    place: nullable(field(value, "place"), (place) => int(place, "place")),
    attempts: int(field(value, "attempts"), "attempts"),
    solved: bool(field(value, "solved"), "solved"),
    players: int(field(value, "players"), "players"),
  };
}

function parseDailyHistoryItem(value: unknown): DailyHistoryItem {
  if (!isRecord(value)) throw new InvalidResponse("history item is not an object");
  return {
    puzzleNumber: int(field(value, "puzzleNumber"), "puzzleNumber"),
    date: text(field(value, "date"), "date"),
    status: oneOf(STATUSES, field(value, "status"), "status"),
    attempts: list(field(value, "attempts"), "attempts").map(parseAttempt),
    answer: parseAnswer(field(value, "answer")),
  };
}

/** Parses the body of GET /api/matches/history. */
export function parseMatchHistory(value: unknown): Page<MatchHistoryItem> {
  return parsePage(value, parseMatchHistoryItem);
}

/** Parses the body of GET /api/puzzle/history. */
export function parseDailyHistory(value: unknown): Page<DailyHistoryItem> {
  return parsePage(value, parseDailyHistoryItem);
}

/** The list so far plus the next page. An item the list already has is not added twice. */
export function appendPage<T>(list: Page<T>, next: Page<T>, keyOf: (item: T) => string | number): Page<T> {
  const have = new Set(list.items.map(keyOf));
  return { items: [...list.items, ...next.items.filter((item) => !have.has(keyOf(item)))], more: next.more };
}

/** The `before` the next page of the match history is asked with: the last code so far, or null for the first page. */
export function matchCursor(items: readonly MatchHistoryItem[]): string | null {
  return items.at(-1)?.code ?? null;
}

/** The `before` the next page of the daily history is asked with: the last puzzle number so far, or null. */
export function dailyCursor(items: readonly DailyHistoryItem[]): number | null {
  return items.at(-1)?.puzzleNumber ?? null;
}

/** A past daily puzzle as a board, so the ordinary board renderer can draw it. A day's board has the standard size. */
export function dailyBoard(item: DailyHistoryItem): Board {
  return {
    wordLength: item.answer.letters.length,
    maxAttempts: Math.max(STANDARD_ATTEMPTS, item.attempts.length),
    status: item.status,
    attemptsLeft: item.status === "IN_PROGRESS" ? Math.max(0, STANDARD_ATTEMPTS - item.attempts.length) : 0,
    attempts: item.attempts,
    answer: item.answer,
  };
}

/** The line under a past daily board. */
export function dailyCaption(item: DailyHistoryItem): string {
  switch (item.status) {
    case "WON":
      return `Kitaláltad ${item.attempts.length}/${Math.max(STANDARD_ATTEMPTS, item.attempts.length)} tippből!`;
    case "LOST":
      return "Nem sikerült kitalálnod.";
    case "IN_PROGRESS":
      return "Ezt a napot nem fejezted be.";
    default: {
      const _exhaustive: never = item.status;
      return _exhaustive;
    }
  }
}

const MONTHS =["jan.", "febr.", "márc.", "ápr.", "máj.", "jún.", "júl.", "aug.", "szept.", "okt.", "nov.", "dec."];

function dayText(year: number, month: number, day: number, now: Date): string {
  const monthName = MONTHS[month - 1] ?? "";
  return `${year === now.getFullYear() ? "" : `${year}. `}${monthName} ${day}.`;
}

/** A calendar day such as "dec. 2.", with the year in front when it is not this year. Anything else comes back as it is. */
export function formatDay(date: string, now: Date): string {
  const parts = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date);
  if (parts === null) return date;
  return dayText(Number(parts[1]), Number(parts[2]), Number(parts[3]), now);
}

/** A moment in the viewer's own time, such as "dec. 3. 18:22". Anything that is not a date comes back as it is. */
export function formatPlayedAt(iso: string, now: Date): string {
  const moment = new Date(iso);
  if (Number.isNaN(moment.getTime())) return iso;
  const time = `${String(moment.getHours()).padStart(2, "0")}:${String(moment.getMinutes()).padStart(2, "0")}`;
  return `${dayText(moment.getFullYear(), moment.getMonth() + 1, moment.getDate(), now)} ${time}`;
}

export type HistoryRowText = { title: string; detail: string; outcome: string };

/** The words of a match history row. */
export function matchRowText(item: MatchHistoryItem, now: Date): HistoryRowText {
  return {
    title: item.answer.word.toUpperCase(),
    detail: `${formatPlayedAt(item.playedAt, now)} · ${item.players} játékos · ${item.attempts} tipp`,
    outcome: item.solved && item.place !== null ? `${item.place}. hely` : "nem fejtetted meg",
  };
}

/** The words of a daily history row. */
export function dailyRowText(item: DailyHistoryItem, now: Date): HistoryRowText {
  const outcome = item.status === "WON" ? "kitaláltad" : item.status === "LOST" ? "nem sikerült" : "félbehagyva";
  return {
    title: item.answer.word.toUpperCase(),
    detail: `#${item.puzzleNumber} · ${formatDay(item.date, now)} · ${item.attempts.length} tipp`,
    outcome,
  };
}
