import { type Answer, type Board, type GameStatus, type Mark, MARKS, parseBoard, STATUSES } from "./game";
import { bool, field, int, InvalidResponse, isRecord, list, nullable, oneOf, strings, text } from "./parse";

/** A player in a match, as every player sees them: marks only, letters once the match is over. */
export type Player = {
  name: string;
  you: boolean;
  host: boolean;
  status: GameStatus;
  /** One list of marks per guess. */
  marks: Mark[][];
  /** One list of letters per guess. Null for other players until the match is FINISHED. */
  letters: string[][] | null;
  attempts: number;
  solvedInMs: number | null;
  /** Set only when the match is FINISHED, and only for players who solved it. Ties share a place. */
  place: number | null;
};

type MatchFields = {
  code: string;
  youAreHost: boolean;
  maxPlayers: number;
  timeLimitSeconds: number;
  /** Join order while LOBBY or PLAYING, ranking order when FINISHED. */
  players: Player[];
};

/** When the match has ended the answer is known, so the caller's board always carries it. */
export type FinishedBoard = Board & { answer: Answer };

/** The match state the backend returns from every /api/matches endpoint. */
export type MatchView =
  | (MatchFields & { status: "LOBBY"; you: null })
  | (MatchFields & { status: "PLAYING"; you: Board; remainingMs: number })
  | (MatchFields & { status: "FINISHED"; you: FinishedBoard });

export type MatchStatus = MatchView["status"];
export type LobbyView = Extract<MatchView, { status: "LOBBY" }>;
export type PlayingView = Extract<MatchView, { status: "PLAYING" }>;
export type FinishedView = Extract<MatchView, { status: "FINISHED" }>;

const MATCH_STATUSES: readonly MatchStatus[] = ["LOBBY", "PLAYING", "FINISHED"];

function parseRows<T>(value: unknown, name: string, parseRow: (row: unknown, name: string) => T[]): T[][] {
  return list(value, name).map((row) => parseRow(row, name));
}

function parsePlayer(value: unknown): Player {
  if (!isRecord(value)) throw new InvalidResponse("player is not an object");
  const marks = parseRows(field(value, "marks"), "marks", (row) => list(row, "marks row").map((mark) => oneOf(MARKS, mark, "mark")));
  const letters = nullable(field(value, "letters"), (rows) => parseRows(rows, "letters", strings));
  if (letters !== null && letters.some((row, index) => row.length !== marks[index]?.length)) {
    throw new InvalidResponse("letters and marks differ in shape");
  }
  return {
    name: text(field(value, "name"), "name"),
    you: bool(field(value, "you"), "you"),
    host: bool(field(value, "host"), "host"),
    status: oneOf(STATUSES, field(value, "status"), "status"),
    marks,
    letters,
    attempts: int(field(value, "attempts"), "attempts"),
    solvedInMs: nullable(field(value, "solvedInMs"), (ms) => int(ms, "solvedInMs")),
    place: nullable(field(value, "place"), (place) => int(place, "place")),
  };
}

function parseFinishedBoard(value: unknown): FinishedBoard {
  const board = parseBoard(value);
  if (board.answer === null) throw new InvalidResponse("a finished match has no answer");
  return { ...board, answer: board.answer };
}

/** Parses an untrusted response body into a MatchView, or throws InvalidResponse. */
export function parseMatchView(value: unknown): MatchView {
  if (!isRecord(value)) throw new InvalidResponse("match is not an object");
  const fields: MatchFields = {
    code: text(field(value, "code"), "code"),
    youAreHost: bool(field(value, "youAreHost"), "youAreHost"),
    maxPlayers: int(field(value, "maxPlayers"), "maxPlayers"),
    timeLimitSeconds: int(field(value, "timeLimitSeconds"), "timeLimitSeconds"),
    players: list(field(value, "players"), "players").map(parsePlayer),
  };
  const status = oneOf(MATCH_STATUSES, field(value, "status"), "status");
  switch (status) {
    case "LOBBY":
      return { ...fields, status, you: null };
    case "PLAYING":
      return { ...fields, status, you: parseBoard(field(value, "you")), remainingMs: int(field(value, "remainingMs"), "remainingMs") };
    case "FINISHED":
      return { ...fields, status, you: parseFinishedBoard(field(value, "you")) };
    default: {
      const _exhaustive: never = status;
      return _exhaustive;
    }
  }
}
