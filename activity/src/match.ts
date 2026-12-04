import { type Answer, type Board, type GameStatus, type Mark, MARKS, parseAnswer, parseBoard, STATUSES } from "./game";
import { bool, field, int, InvalidResponse, isRecord, list, nullable, oneOf, strings, text } from "./parse";

/** A player in a match, as the viewer sees them: marks always, letters when the viewer sees all. */
export type Player = {
  /** The player's account id, which the host kicks by. */
  id: string;
  name: string;
  you: boolean;
  host: boolean;
  status: GameStatus;
  /** One list of marks per guess. */
  marks: Mark[][];
  /** One list of letters per guess. Null while the viewer is still playing and it is not their own row. */
  letters: string[][] | null;
  attempts: number;
  solvedInMs: number | null;
  /** Set only when the match is FINISHED, and only for players who solved it. Ties share a place. */
  place: number | null;
  /** How many letters of their next row the player has typed but not sent. Everyone sees this. */
  typed: number;
  /** Those letters, or null until the viewer sees all. */
  draft: string[] | null;
};

/** Someone watching. Spectators neither play nor rank. */
export type Spectator = { name: string; you: boolean };

/** One emoji somebody sent. Ids only grow, so a client shows the ones above the largest id it has seen. */
export type Reaction = { id: number; name: string; emoji: string };

/** The follow-up match somebody started from a finished one. */
export type Rematch = { code: string; hostName: string };

export type Role = "PLAYER" | "SPECTATOR";

type MatchFields = {
  code: string;
  youAreHost: boolean;
  maxPlayers: number;
  /** The host's settings: how long the match lasts and how many guesses each player has. */
  timeLimitSeconds: number;
  maxAttempts: number;
  /** Join order while LOBBY or PLAYING, ranking order when FINISHED. */
  players: Player[];
  spectators: Spectator[];
  /** The last few seconds of reactions, oldest first. */
  reactions: Reaction[];
  /** Set once somebody started a follow-up. Only meaningful when FINISHED. */
  rematch: Rematch | null;
};

/** When the match has ended the answer is known, so the caller's board always carries it. */
export type FinishedBoard = Board & { answer: Answer };

/** A player has a board of their own. A spectator has none. */
type Seat = { role: "PLAYER"; you: Board } | { role: "SPECTATOR"; you: null };
type FinishedSeat = { role: "PLAYER"; you: FinishedBoard } | { role: "SPECTATOR"; you: null };

/**
 * The match state the backend returns from every /api/matches endpoint. `answer` is the viewer's own
 * "sees all" privilege: set for a spectator, for a player whose game is over, and once the match is FINISHED.
 */
export type MatchView =
  | (MatchFields & { status: "LOBBY"; role: "PLAYER"; you: null; answer: null })
  | (MatchFields & { status: "PLAYING"; remainingMs: number; answer: Answer | null } & Seat)
  | (MatchFields & { status: "FINISHED"; answer: Answer } & FinishedSeat);

export type MatchStatus = MatchView["status"];
export type LobbyView = Extract<MatchView, { status: "LOBBY" }>;
export type PlayingView = Extract<MatchView, { status: "PLAYING" }>;
export type FinishedView = Extract<MatchView, { status: "FINISHED" }>;

const MATCH_STATUSES: readonly MatchStatus[] = ["LOBBY", "PLAYING", "FINISHED"];
const ROLES: readonly Role[] = ["PLAYER", "SPECTATOR"];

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
  const typed = int(field(value, "typed"), "typed");
  const draft = nullable(field(value, "draft"), (row) => strings(row, "draft"));
  if (draft !== null && draft.length !== typed) throw new InvalidResponse("draft and typed differ");
  return {
    id: text(field(value, "id"), "id"),
    name: text(field(value, "name"), "name"),
    you: bool(field(value, "you"), "you"),
    host: bool(field(value, "host"), "host"),
    status: oneOf(STATUSES, field(value, "status"), "status"),
    marks,
    letters,
    attempts: int(field(value, "attempts"), "attempts"),
    solvedInMs: nullable(field(value, "solvedInMs"), (ms) => int(ms, "solvedInMs")),
    place: nullable(field(value, "place"), (place) => int(place, "place")),
    typed,
    draft,
  };
}

function parseSpectator(value: unknown): Spectator {
  if (!isRecord(value)) throw new InvalidResponse("spectator is not an object");
  return { name: text(field(value, "name"), "spectator.name"), you: bool(field(value, "you"), "spectator.you") };
}

function parseReaction(value: unknown): Reaction {
  if (!isRecord(value)) throw new InvalidResponse("reaction is not an object");
  return { id: int(field(value, "id"), "reaction.id"), name: text(field(value, "name"), "reaction.name"), emoji: text(field(value, "emoji"), "reaction.emoji") };
}

function parseRematch(value: unknown): Rematch {
  if (!isRecord(value)) throw new InvalidResponse("rematch is not an object");
  return { code: text(field(value, "code"), "rematch.code"), hostName: text(field(value, "hostName"), "rematch.hostName") };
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
    maxAttempts: int(field(value, "maxAttempts"), "maxAttempts"),
    players: list(field(value, "players"), "players").map(parsePlayer),
    spectators: list(field(value, "spectators"), "spectators").map(parseSpectator),
    reactions: list(field(value, "reactions"), "reactions").map(parseReaction),
    rematch: nullable(field(value, "rematch"), parseRematch),
  };
  const status = oneOf(MATCH_STATUSES, field(value, "status"), "status");
  const role = oneOf(ROLES, field(value, "role"), "role");
  const answer = nullable(field(value, "answer"), parseAnswer);
  const you = field(value, "you");
  if (role === "SPECTATOR" && you !== null) throw new InvalidResponse("a spectator has no board");
  switch (status) {
    case "LOBBY":
      if (role !== "PLAYER") throw new InvalidResponse("a lobby has no spectators");
      return { ...fields, status, role, you: null, answer: null };
    case "PLAYING": {
      const remainingMs = int(field(value, "remainingMs"), "remainingMs");
      return role === "PLAYER"
        ? { ...fields, status, role, you: parseBoard(you), remainingMs, answer }
        : { ...fields, status, role, you: null, remainingMs, answer };
    }
    case "FINISHED":
      if (answer === null) throw new InvalidResponse("a finished match has no answer");
      return role === "PLAYER" ? { ...fields, status, role, you: parseFinishedBoard(you), answer } : { ...fields, status, role, you: null, answer };
    default: {
      const _exhaustive: never = status;
      return _exhaustive;
    }
  }
}

/** An open match of the current Discord instance, from the home screen's list. */
export type OpenMatch = {
  code: string;
  hostName: string;
  status: "LOBBY" | "PLAYING";
  players: number;
};

const OPEN_STATUSES: readonly OpenMatch["status"][] = ["LOBBY", "PLAYING"];

/** Parses the body of GET /api/matches?instance=ID. */
export function parseOpenMatches(value: unknown): OpenMatch[] {
  return list(value, "matches").map((item) => {
    if (!isRecord(item)) throw new InvalidResponse("open match is not an object");
    return {
      code: text(field(item, "code"), "code"),
      hostName: text(field(item, "hostName"), "hostName"),
      status: oneOf(OPEN_STATUSES, field(item, "status"), "status"),
      players: int(field(item, "players"), "players"),
    };
  });
}
