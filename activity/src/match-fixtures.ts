/** Builders for typed match views, shared by the tests. */
import type { Answer, Board, Mark } from "./game";
import type { FinishedView, LobbyView, PlayingView, Player } from "./match";

export const ANSWER: Answer = { word: "torna", letters: ["t", "o", "r", "n", "a"] };

const ROW: Mark[] = ["GREEN", "GREY", "YELLOW", "GREY", "GREY"];

export function player(overrides: Partial<Player> = {}): Player {
  return { id: "1", name: "X", you: false, host: false, status: "WON", marks: [], letters: null, attempts: 3, solvedInMs: 83000, place: 1, typed: 0, draft: null, ...overrides };
}

/** A player with one guessed row, whose letters the viewer may or may not see. */
export function guessing(name: string, overrides: Partial<Player> = {}): Player {
  return player({ name, status: "IN_PROGRESS", marks: [ROW], letters: [["a", "sz", "t", "a", "l"]], attempts: 1, solvedInMs: null, place: null, ...overrides });
}

export function board(overrides: Partial<Board> = {}): Board {
  return {
    wordLength: 5,
    maxAttempts: 6,
    status: "IN_PROGRESS",
    attemptsLeft: 5,
    attempts: [{ letters: ["a", "sz", "t", "a", "l"], marks: ROW }],
    answer: null,
    ...overrides,
  };
}

const COMMON = { youAreHost: true, maxPlayers: 10, timeLimitSeconds: 600, maxAttempts: 6, spectators: [], reactions: [], rematch: null };

export function lobby(players: Player[] = []): LobbyView {
  return { ...COMMON, code: "K7M2Q", status: "LOBBY", role: "PLAYER", you: null, answer: null, players };
}

/** A running match seen by a player. */
export function playing(players: Player[], you: Board = board(), answer: Answer | null = null): PlayingView {
  return { ...COMMON, code: "K7M2Q", status: "PLAYING", role: "PLAYER", you, answer, remainingMs: 540000, players };
}

/** A running match seen by a spectator, who sees every board and the answer. */
export function watching(players: Player[]): PlayingView {
  return { ...COMMON, code: "K7M2Q", youAreHost: false, status: "PLAYING", role: "SPECTATOR", you: null, answer: ANSWER, remainingMs: 540000, players };
}

export function finished(players: Player[], you: Board = board({ status: "WON", attemptsLeft: 0, answer: ANSWER })): FinishedView {
  return { ...COMMON, code: "K7M2Q", status: "FINISHED", role: "PLAYER", you: { ...you, answer: ANSWER }, answer: ANSWER, players };
}
