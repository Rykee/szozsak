/**
 * An in-memory stand-in for the server, for the dev preview only. The daily game and one match run
 * against it. In a match, simulated opponents join and guess over time. Their progress is a pure function
 * of the clock, so a poll at any moment gets the answer a server would give.
 */
import { ApiError, type Backend } from "./api";
import type { Attempt, Board, GameStatus, GameView, Mark } from "./game";
import type { MatchView, Player } from "./match";

const WORD_LENGTH = 5;
const MAX_ATTEMPTS = 6;
const MAX_PLAYERS = 10;
const LETTER_POOL = ["a", "e", "i", "o", "r", "s", "t", "n", "k", "l", "m", "d", "gy", "ny", "sz", "cs", "á", "é"];
const HOST_STARTS_AFTER_MS = 6000;
const YOU = "Márk";

export type FakeOptions = {
  /** The daily answer, as letters. */
  dailyAnswer: readonly string[];
  /** The match answer, as letters. */
  matchAnswer: readonly string[];
  /** The match time limit. */
  limitSeconds: number;
};

function score(guess: readonly string[], answer: readonly string[]): Mark[] {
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

/** The daily game shows the answer once you are done. A match keeps it back until the match is over. */
type Reveal = "when-over" | "never" | "always";

function boardOf(attempts: Attempt[], answer: readonly string[], reveal: Reveal): Board {
  const won = attempts.some((attempt) => attempt.marks.every((mark) => mark === "GREEN"));
  const status: GameStatus = won ? "WON" : attempts.length >= MAX_ATTEMPTS ? "LOST" : "IN_PROGRESS";
  return {
    wordLength: WORD_LENGTH,
    maxAttempts: MAX_ATTEMPTS,
    status,
    attemptsLeft: status === "IN_PROGRESS" ? MAX_ATTEMPTS - attempts.length : 0,
    attempts,
    answer: reveal === "always" || (reveal === "when-over" && status !== "IN_PROGRESS") ? { word: answer.join(""), letters: [...answer] } : null,
  };
}

function checkGuess(letters: readonly string[]): void {
  if (letters.length !== WORD_LENGTH) throw new ApiError(422, "INVALID_WORD", "Nem megfelelő hosszúságú szó.");
  if (letters.join("") === "xxxxx") throw new ApiError(422, "NOT_IN_WORD_LIST", "Nincs ilyen szó a szólistában.");
}

function seeded(seed: number): () => number {
  let state = seed >>> 0;
  return () => {
    state = (state + 0x6d2b79f5) >>> 0;
    let t = state;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

type Bot = {
  name: string;
  joinsAfterMs: number;
  /** The guess that solves the word, or null for a bot that never does. */
  solvesAt: number | null;
  paceMs: number;
};

const OPPONENTS: readonly Bot[] = [
  { name: "Zsófi", joinsAfterMs: 1500, solvesAt: 4, paceMs: 7000 },
  { name: "Bence", joinsAfterMs: 3500, solvesAt: 5, paceMs: 5000 },
  { name: "Kata", joinsAfterMs: 5000, solvesAt: null, paceMs: 9000 },
  { name: "Dani a nagyon hosszú nevű", joinsAfterMs: 7500, solvesAt: 3, paceMs: 8000 },
];
const OTHER_HOST: Bot = { name: "Márton", joinsAfterMs: 0, solvesAt: 5, paceMs: 6000 };

/** A bot's nth guess: more letters right as it goes, the answer itself on the guess that solves it. */
function botGuess(bot: Bot, seed: number, nth: number, answer: readonly string[]): Attempt {
  const random = seeded(seed * 100 + nth);
  const letters = answer.map((letter) => {
    if (nth === bot.solvesAt || random() < Math.min(0.2 + nth * 0.2, 0.8)) return letter;
    return LETTER_POOL[Math.floor(random() * LETTER_POOL.length)] ?? "a";
  });
  // Only the solving guess may be the answer.
  if (nth !== bot.solvesAt && letters.every((letter, i) => letter === answer[i])) letters[letters.length - 1] = "q";
  return { letters, marks: score(letters, answer) };
}

type BotProgress = { attempts: Attempt[]; status: GameStatus; doneAtMs: number | null };

function botProgress(bot: Bot, seed: number, elapsedMs: number, answer: readonly string[]): BotProgress {
  const total = bot.solvesAt ?? MAX_ATTEMPTS;
  const made = Math.min(total, Math.floor(elapsedMs / bot.paceMs));
  const attempts = Array.from({ length: made }, (_, index) => botGuess(bot, seed, index + 1, answer));
  if (made < total) return { attempts, status: "IN_PROGRESS", doneAtMs: null };
  return { attempts, status: bot.solvesAt === null ? "LOST" : "WON", doneAtMs: total * bot.paceMs };
}

/** Solved players first by guesses then time, the rest in join order. Ties share a place. */
function ranked(players: Player[]): Player[] {
  const solved = players.filter((player) => player.solvedInMs !== null);
  const faster = (a: Player, b: Player): boolean => a.attempts < b.attempts || (a.attempts === b.attempts && (a.solvedInMs ?? 0) < (b.solvedInMs ?? 0));
  const order = [...solved].sort((a, b) => (faster(a, b) ? -1 : faster(b, a) ? 1 : 0));
  const placed = order.map((player) => ({ ...player, place: 1 + order.filter((other) => faster(other, player)).length }));
  return [...placed, ...players.filter((player) => player.solvedInMs === null)];
}

type FakeMatch = {
  code: string;
  view: (now: number) => MatchView;
  start: (now: number) => MatchView;
  submit: (letters: readonly string[], now: number) => MatchView;
};

/**
 * One match. When someone else hosts, they start it HOST_STARTS_AFTER_MS after it was created.
 * Otherwise you start it.
 */
function createFakeMatch(options: FakeOptions, otherHosts: boolean, createdAt: number): FakeMatch {
  const code = otherHosts ? "ABCDE" : "K7M2Q";
  const limitMs = options.limitSeconds * 1000;
  const answer = options.matchAnswer;
  const bots = otherHosts ? [OTHER_HOST, ...OPPONENTS] : OPPONENTS;
  const mine: Attempt[] = [];
  let startedAt: number | null = null;
  let lastGuessAt = 0;

  function startedBy(now: number): number | null {
    if (startedAt === null && otherHosts && now >= createdAt + HOST_STARTS_AFTER_MS) startedAt = createdAt + HOST_STARTS_AFTER_MS;
    return startedAt;
  }

  /** Players in join order: the other host first when there is one, then you, then the rest. */
  function inJoinOrder(you: Player, others: Player[]): Player[] {
    return otherHosts ? [...others.slice(0, 1), you, ...others.slice(1)] : [you, ...others];
  }

  function view(now: number): MatchView {
    const started = startedBy(now);
    const hostFlags = (index: number): boolean => otherHosts && index === 0;
    const base = { code, youAreHost: !otherHosts, maxPlayers: MAX_PLAYERS, timeLimitSeconds: options.limitSeconds, role: "PLAYER" as const, spectators: [], reactions: [], rematch: null };
    const joined = bots.flatMap((bot, index) => (started !== null || now >= createdAt + bot.joinsAfterMs ? [{ bot, index }] : []));

    if (started === null) {
      const you: Player = { name: YOU, you: true, host: !otherHosts, status: "IN_PROGRESS", marks: [], letters: [], attempts: 0, solvedInMs: null, place: null };
      const others = joined.map(({ bot, index }): Player => ({ name: bot.name, you: false, host: hostFlags(index), status: "IN_PROGRESS", marks: [], letters: null, attempts: 0, solvedInMs: null, place: null }));
      return { ...base, status: "LOBBY", you: null, answer: null, players: inJoinOrder(you, others) };
    }

    const elapsed = Math.min(now - started, limitMs);
    const progress = joined.map(({ bot, index }) => ({ bot, index, ...botProgress(bot, index + 1, elapsed, answer) }));
    const myBoard = boardOf(mine, answer, "never");
    const finished = now - started >= limitMs || (myBoard.status !== "IN_PROGRESS" && progress.every((entry) => entry.status !== "IN_PROGRESS"));
    const you: Player = {
      name: YOU,
      you: true,
      host: !otherHosts,
      status: myBoard.status,
      marks: mine.map((attempt) => attempt.marks),
      letters: mine.map((attempt) => attempt.letters),
      attempts: mine.length,
      solvedInMs: myBoard.status === "WON" ? lastGuessAt - started : null,
      place: null,
    };
    const others = progress.map(
      ({ bot, index, attempts, status, doneAtMs }): Player => ({
        name: bot.name,
        you: false,
        host: hostFlags(index),
        status,
        marks: attempts.map((attempt) => attempt.marks),
        letters: finished ? attempts.map((attempt) => attempt.letters) : null,
        attempts: attempts.length,
        solvedInMs: status === "WON" ? doneAtMs : null,
        place: null,
      }),
    );
    const players = inJoinOrder(you, others);
    if (!finished) return { ...base, status: "PLAYING", you: myBoard, answer: myBoard.answer, remainingMs: limitMs - (now - started), players };
    const revealed = boardOf(mine, answer, "always");
    const revealedAnswer = { word: answer.join(""), letters: [...answer] };
    return { ...base, status: "FINISHED", you: { ...revealed, answer: revealedAnswer }, answer: revealedAnswer, players: ranked(players) };
  }

  return {
    code,
    view,
    start: (now) => {
      if (otherHosts) throw new ApiError(403, "NOT_HOST", "Csak a házigazda indíthatja a játékot.");
      startedAt ??= now;
      return view(now);
    },
    submit: (letters, now) => {
      const before = view(now);
      if (before.status === "LOBBY") throw new ApiError(409, "MATCH_NOT_STARTED", "A játék még nem kezdődött el.");
      if (before.status === "FINISHED") throw new ApiError(409, "MATCH_OVER", "Vége a játéknak.");
      if (before.you === null || before.you.status !== "IN_PROGRESS") throw new ApiError(409, "GAME_OVER", "Ennek a játéknak vége.");
      checkGuess(letters);
      mine.push({ letters: [...letters], marks: score(letters, answer) });
      lastGuessAt = now;
      return view(now);
    },
  };
}

export function createFakeBackend(options: FakeOptions): Backend {
  let game: GameView = { puzzleNumber: 3, ...boardOf([], options.dailyAnswer, "when-over") };
  let match: FakeMatch | null = null;

  function find(code: string): FakeMatch {
    if (match === null || match.code !== code.toUpperCase()) throw new ApiError(404, "MATCH_NOT_FOUND", "Nincs ilyen játék.");
    return match;
  }

  return {
    today: async () => game,
    submitAttempt: async (_puzzleNumber, letters) => {
      checkGuess(letters);
      const attempts = [...game.attempts, { letters: [...letters], marks: score(letters, options.dailyAnswer) }];
      game = { puzzleNumber: game.puzzleNumber, ...boardOf(attempts, options.dailyAnswer, "when-over") };
      return game;
    },
    stats: async () => ({ played: 12, wins: 10, winRate: 83, currentStreak: 4, longestStreak: 6 }),
    createMatch: async () => {
      match = createFakeMatch(options, false, Date.now());
      return match.view(Date.now());
    },
    joinMatch: async (code) => {
      // ABCDE is a match somebody else hosts. It starts by itself a few seconds after it is first joined.
      if (match?.code !== "ABCDE" && code.toUpperCase() === "ABCDE") match = createFakeMatch(options, true, Date.now());
      return find(code).view(Date.now());
    },
    startMatch: async (code) => find(code).start(Date.now()),
    matchView: async (code) => find(code).view(Date.now()),
    submitMatchAttempt: async (code, letters) => find(code).submit(letters, Date.now()),
  };
}
