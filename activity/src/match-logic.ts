import type { Answer, Board } from "./game";
import type { MatchView, OpenMatch, Player, Reaction, Spectator } from "./match";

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

/**
 * Names the players of a list for focusing: the name itself, and "name#2", "name#3" for later players who
 * share it. A key stays the same when the list is reordered by the final ranking, unless namesakes swap.
 */
export function playerKeys(players: readonly Player[]): string[] {
  const seen = new Map<string, number>();
  return players.map((player) => {
    const nth = (seen.get(player.name) ?? 0) + 1;
    seen.set(player.name, nth);
    return nth === 1 ? player.name : `${player.name}#${nth}`;
  });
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
  /** The key that opens this player's board, or null when their letters are not known. */
  key: string | null;
};

/** One row per player for the results table, in the order the server ranked them. */
export function rankingRows(players: readonly Player[]): RankingRow[] {
  const keys = playerKeys(players);
  return players.map((player, index) => ({
    place: player.place === null ? "–" : `${player.place}.`,
    name: player.name,
    attempts: player.attempts,
    time: player.solvedInMs === null ? "–" : formatDuration(player.solvedInMs),
    you: player.you,
    solved: player.status === "WON",
    key: player.letters === null ? null : (keys[index] ?? null),
  }));
}

/** The line above the results table, from the caller's own row. */
export function resultHeadline(me: Player): string {
  if (me.place === 1) return "Nyertél!";
  if (me.place !== null) return `Megoldottad, ${me.place}. helyen végeztél.`;
  return "Most nem sikerült kitalálnod.";
}

/** The headline for someone who only watched: who won. */
export function winnersLine(players: readonly Player[]): string {
  const winners = players.filter((player) => player.place === 1).map((player) => player.name);
  if (winners.length === 0) return "Senki sem találta ki a szót.";
  return winners.length === 1 ? `Nyertes: ${winners[0]}` : `Nyertesek: ${winners.join(", ")}`;
}

/** Whether the caller came first. Ties for first place count. */
export function isWinner(players: readonly Player[]): boolean {
  return players.some((player) => player.you && player.place === 1);
}

/** The size of a standard board, for a viewer who has no board of their own to read it from. */
export const STANDARD_ATTEMPTS = 6;
export const STANDARD_LENGTH = 5;

export type BoardShape = { wordLength: number; maxAttempts: number };

/** The grid's size: from your own board, else from the answer and the rows played. */
export function boardShape(view: MatchView): BoardShape {
  if (view.you !== null) return { wordLength: view.you.wordLength, maxAttempts: view.you.maxAttempts };
  const widest = Math.max(0, ...view.players.flatMap((player) => player.marks.map((row) => row.length)));
  return {
    wordLength: view.answer?.letters.length ?? (widest > 0 ? widest : STANDARD_LENGTH),
    maxAttempts: Math.max(STANDARD_ATTEMPTS, ...view.players.map((player) => player.marks.length)),
  };
}

/**
 * Whether the viewer may see everyone's real boards: a spectator, a player whose own game is over,
 * and everyone once the match is FINISHED. The server decides what it sends. This reads it from the view.
 */
export function seesAll(view: MatchView): boolean {
  switch (view.status) {
    case "LOBBY":
      return false;
    case "FINISHED":
      return true;
    case "PLAYING":
      return view.role === "SPECTATOR" || view.you.status !== "IN_PROGRESS";
    default: {
      const _exhaustive: never = view;
      return _exhaustive;
    }
  }
}

/** Whose board the match screen shows, as the viewer chose it. "overview" is the screen's own default. */
export type Focus = { kind: "overview" } | { kind: "player"; key: string };

export const OVERVIEW: Focus = { kind: "overview" };

/** What the big board area shows. */
export type Shown =
  /** Your own board, played with the keyboard. */
  | { kind: "own" }
  /** The ranking, on the results screen. */
  | { kind: "ranking" }
  /** Another player's finished-or-running board, read only. */
  | { kind: "player"; key: string; player: Player; board: Board }
  /** Nothing to show yet. */
  | { kind: "empty" };

/** A player's grid from the letters and marks of their row, or null while the viewer may not see letters. */
export function playerBoard(player: Player, shape: BoardShape, answer: Answer | null): Board | null {
  if (player.letters === null) return null;
  const attempts = player.letters.map((letters, row) => ({ letters, marks: player.marks[row] ?? [] }));
  return {
    ...shape,
    status: player.status,
    attemptsLeft: player.status === "IN_PROGRESS" ? Math.max(0, shape.maxAttempts - attempts.length) : 0,
    attempts,
    answer,
  };
}

function shownByDefault(view: MatchView): Shown {
  if (view.status === "FINISHED") return { kind: "ranking" };
  if (view.status === "LOBBY") return { kind: "empty" };
  if (view.role === "PLAYER") return { kind: "own" };
  // A spectator starts on the first player whose board is readable.
  for (const key of playerKeys(view.players)) {
    const shown = focusedPlayer(view, key);
    if (shown !== null) return shown;
  }
  return { kind: "empty" };
}

function focusedPlayer(view: MatchView, key: string): Shown | null {
  const index = playerKeys(view.players).indexOf(key);
  const player = view.players[index];
  if (player === undefined) return null;
  const board = playerBoard(player, boardShape(view), view.answer);
  return board === null ? null : { kind: "player", key, player, board };
}

/**
 * The one decision the match screen makes about its big board area. While you are still playing it is always
 * your own board. Once you see all, a focused player's board is shown, and an unknown or unreadable focus falls
 * back to the screen's default.
 */
export function shownBoard(view: MatchView, focus: Focus): Shown {
  if (focus.kind === "player" && seesAll(view)) {
    const shown = focusedPlayer(view, focus.key);
    if (shown !== null) return shown;
  }
  return shownByDefault(view);
}

/** The title above a read-only board. */
export function boardTitle(player: Player): string {
  return player.you ? "A te táblád" : `${player.name} táblája`;
}

/** The line under a read-only board. */
export function boardCaption(player: Player): string {
  switch (player.status) {
    case "WON": {
      const time = player.solvedInMs === null ? "" : ` · ${formatDuration(player.solvedInMs)}`;
      return `${player.you ? "Megoldottad" : "Megoldotta"} ${player.attempts} tippből${time}`;
    }
    case "LOST":
      return player.you ? "Nem találtad ki" : "Nem találta ki";
    case "IN_PROGRESS":
      return player.attempts === 0 ? "Még nem tippelt" : `Még tippel · ${player.attempts} tipp`;
    default: {
      const _exhaustive: never = player.status;
      return _exhaustive;
    }
  }
}

/** The emoji a player may send, in the order the server lists them. */
export const REACTION_EMOJIS: readonly string[] = ["👏", "😂", "😮", "😱", "🔥", "💀", "🤯", "😭"];

/**
 * The reactions the screen has not shown yet. Ids only grow, so those above the largest id seen are new.
 * The first view a screen gets (lastSeen null) only marks what is already there as seen.
 */
export function freshReactions(reactions: readonly Reaction[], lastSeen: number | null): { fresh: Reaction[]; lastSeen: number } {
  const newest = reactions.reduce((max, reaction) => Math.max(max, reaction.id), lastSeen ?? 0);
  if (lastSeen === null) return { fresh: [], lastSeen: newest };
  return { fresh: reactions.filter((reaction) => reaction.id > lastSeen), lastSeen: newest };
}

/** A string that changes when the view changes in a way the screen draws. Reactions and the clock do not count. */
export function stageKey(view: MatchView): string {
  return JSON.stringify(view, (key, value: unknown) => (key === "reactions" || key === "remainingMs" ? undefined : value));
}

/** "Nézők: Dani, Réka (te)", or an empty string when nobody watches. */
export function spectatorsLine(spectators: readonly Spectator[]): string {
  if (spectators.length === 0) return "";
  return `Nézők: ${spectators.map((spectator) => (spectator.you ? `${spectator.name} (te)` : spectator.name)).join(", ")}`;
}

export type OpenMatchLabel = { title: string; detail: string; action: string };

/** How the home screen words an open match of the instance. */
export function openMatchLabel(match: OpenMatch): OpenMatchLabel {
  const players = `${match.players} játékos`;
  return match.status === "LOBBY"
    ? { title: `${match.hostName} játéka`, detail: players, action: "Csatlakozás" }
    : { title: `${match.hostName} játéka`, detail: `${players} · folyamatban`, action: "Nézés" };
}
