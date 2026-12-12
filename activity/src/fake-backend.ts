/**
 * An in-memory stand-in for the server, for the dev preview and the tests. The daily game, its history, and
 * any number of matches run against it. See fake-match.ts for what simulated players do in a match.
 */
import { ApiError, type Backend } from "./api";
import { boardOf, checkGuess, score, WORDS, type FakeOptions } from "./fake-game";
import { pageAfter, pastDailies, pastMatches } from "./fake-history";
import { fakeDailyStandings, fakeMatchStandings } from "./fake-leaderboard";
import { createFakeMatch, type FakeMatch, type MatchSpec, OPPONENTS, YOU } from "./fake-match";
import type { Login, Me } from "./account";
import type { GameView } from "./game";
import type { DailyHistoryItem, MatchHistoryItem } from "./history";
import type { MatchView } from "./match";

export type { FakeOptions } from "./fake-game";

const TODAY = 48;
const HOST_STARTS_AFTER_JOIN_MS = 6000;
const CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
const MAX_LISTED = 10;

function isoDay(at: number): string {
  const day = new Date(at);
  return `${day.getFullYear()}-${String(day.getMonth() + 1).padStart(2, "0")}-${String(day.getDate()).padStart(2, "0")}`;
}

/** The account after a username and password were added: a guest takes the username as their name. */
function signedUp(me: Me, username: string): Me {
  const logins: Login[] = [...me.logins, "PASSWORD"];
  return { ...me, name: me.guest ? username : me.name, guest: false, logins, username };
}

export function createFakeBackend(options: FakeOptions): Backend {
  const startedAt = Date.now();
  let me: Me = { id: "1", name: "Vendég 4821", guest: true, logins: [], username: null };
  let game: GameView = { puzzleNumber: TODAY, ...boardOf([], options.dailyAnswer, "when-over") };
  const dailies = pastDailies(TODAY, startedAt);
  const past = pastMatches(27, startedAt);
  const matches = new Map<string, FakeMatch>();
  let created = 0;

  function register(spec: MatchSpec, at: number): FakeMatch {
    const match = createFakeMatch(options, spec, at);
    matches.set(spec.code, match);
    return match;
  }

  /** A fresh code, in the alphabet the server uses. The first match you host is always K7M2Q. */
  function freshCode(): string {
    created++;
    if (created === 1) return "K7M2Q";
    return "R" + Array.from({ length: 4 }, (_, at) => CODE_ALPHABET[(created * 5 + at * 13 + created * at) % CODE_ALPHABET.length]).join("");
  }

  function otherWord(): readonly string[] {
    return WORDS[(created * 3) % WORDS.length] ?? options.matchAnswer;
  }

  const instanceId = options.instanceId;
  // A lobby somebody else hosts: it starts a few seconds after you join. A running match: you can watch it.
  register(
    {
      code: "ALIZ2",
      instanceId,
      host: { name: "Alíz", joinsAfterMs: 0, solvesAt: 4, paceMs: 7000 },
      bots: [
        { name: "Peti", joinsAfterMs: 0, solvesAt: 5, paceMs: 6000 },
        { name: "Anna", joinsAfterMs: 0, solvesAt: null, paceMs: 9000 },
      ],
      answer: options.matchAnswer,
      autoStart: { kind: "after-join", ms: 8000 },
    },
    startedAt,
  );
  register(
    {
      code: "GABOR",
      instanceId,
      host: { name: "Gábor", joinsAfterMs: 0, solvesAt: 5, paceMs: 14_000 },
      bots: [
        { name: "Zsófi", joinsAfterMs: 0, solvesAt: 4, paceMs: 12_000 },
        { name: "Bence", joinsAfterMs: 0, solvesAt: null, paceMs: 11_000 },
        { name: "Kata", joinsAfterMs: 0, solvesAt: 3, paceMs: 16_000 },
      ],
      answer: options.matchAnswer,
      autoStart: { kind: "at-creation" },
    },
    startedAt - 20_000,
  );

  function find(code: string): FakeMatch {
    const match = matches.get(code.toUpperCase());
    if (match === undefined) throw new ApiError(404, "MATCH_NOT_FOUND", "Nincs ilyen játék.");
    return match;
  }

  /** The view you would get now, with a follow-up a simulated player starts some time after the match ended. */
  function present(match: FakeMatch, now: number): MatchView {
    const view = match.view(now);
    if (!match.botRematchDue(now)) return view;
    const code = freshCode();
    register(
      {
        code,
        instanceId: match.spec.instanceId,
        host: match.spec.host,
        bots: match.spec.bots,
        answer: otherWord(),
        autoStart: { kind: "after-join", ms: HOST_STARTS_AFTER_JOIN_MS },
        settings: match.settings(),
      },
      now,
    );
    match.followUp = { code, hostName: match.spec.host?.name ?? "Zsófi" };
    return match.view(now);
  }

  function pastView(code: string): MatchView {
    const found = past.find((entry) => entry.item.code === code.toUpperCase());
    if (found === undefined) throw new ApiError(404, "MATCH_NOT_FOUND", "Nincs ilyen játék.");
    return found.view;
  }

  function playedItems(now: number): MatchHistoryItem[] {
    const live = [...matches.values()].flatMap((match) => match.historyItem(now) ?? []);
    live.sort((a, b) => b.playedAt.localeCompare(a.playedAt));
    return [...live, ...past.map((entry) => entry.item)];
  }

  function dailyItems(now: number): DailyHistoryItem[] {
    // Today's puzzle shows up only once it is over, so history never gives its answer away.
    const today: DailyHistoryItem[] =
      game.status !== "IN_PROGRESS" && game.answer !== null ? [{ puzzleNumber: game.puzzleNumber, date: isoDay(now), status: game.status, attempts: game.attempts, answer: game.answer }] : [];
    return [...today, ...dailies];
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
    createMatch: async (instance) => {
      const now = Date.now();
      const code = freshCode();
      const match = register(
        { code, instanceId: instance, host: null, bots: OPPONENTS, answer: code === "K7M2Q" ? options.matchAnswer : otherWord(), autoStart: { kind: "never" } },
        now,
      );
      return match.view(now);
    },
    joinMatch: async (code) => {
      const now = Date.now();
      const key = code.toUpperCase();
      // ABCDE is a match somebody else hosts. It exists from the first time it is joined, and starts a few seconds later.
      if (key === "ABCDE" && !matches.has(key)) {
        register(
          {
            code: key,
            instanceId: null,
            host: { name: "Márton", joinsAfterMs: 0, solvesAt: 5, paceMs: 6000 },
            bots: OPPONENTS,
            answer: options.matchAnswer,
            autoStart: { kind: "after-join", ms: HOST_STARTS_AFTER_JOIN_MS },
          },
          now,
        );
      }
      const match = find(key);
      match.join(now);
      return present(match, now);
    },
    // A reload starts a new fake server, so there is never a match to come back to.
    currentMatch: async () => null,
    startMatch: async (code) => find(code).start(Date.now()),
    matchView: async (code) => {
      const key = code.toUpperCase();
      return matches.has(key) ? present(find(key), Date.now()) : pastView(key);
    },
    submitMatchAttempt: async (code, letters) => find(code).submit(letters, Date.now()),
    sendDraft: async (code) => {
      find(code);
    },
    instanceMatches: async (instance) => {
      const now = Date.now();
      return [...matches.values()]
        .filter((match) => match.spec.instanceId === instance)
        .sort((a, b) => b.createdAt - a.createdAt)
        .flatMap((match) => match.listing(now) ?? [])
        .slice(0, MAX_LISTED);
    },
    react: async (code, emoji) => {
      const now = Date.now();
      const match = find(code);
      match.react(emoji, now);
      return present(match, now);
    },
    rematch: async (code) => {
      const now = Date.now();
      const match = find(code);
      if (match.view(now).status !== "FINISHED") throw new ApiError(409, "MATCH_NOT_FINISHED", "A játék még tart.");
      const existing = match.followUp === null ? undefined : matches.get(match.followUp.code);
      if (existing !== undefined) {
        existing.join(now);
        return present(existing, now);
      }
      if (match.spec.host !== null) throw new ApiError(409, "WAITING_FOR_HOST", "A házigazda még nem indított új kört.");
      const code2 = freshCode();
      const followUp = register(
        { code: code2, instanceId: match.spec.instanceId, host: null, bots: OPPONENTS, answer: otherWord(), autoStart: { kind: "never" }, settings: match.settings() },
        now,
      );
      match.followUp = { code: code2, hostName: YOU };
      return followUp.view(now);
    },
    configureMatch: async (code, limitSeconds, maxAttempts) => find(code).configure(limitSeconds, maxAttempts, Date.now()),
    kickPlayer: async (code, playerId) => find(code).kick(playerId, Date.now()),
    leaveMatch: async () => undefined,
    matchHistory: async (before) => pageAfter(playedItems(Date.now()), before, (item) => item.code),
    dailyHistory: async (before) => pageAfter(dailyItems(Date.now()), before, (item) => item.puzzleNumber),
    dailyLeaderboard: async () => fakeDailyStandings(),
    matchLeaderboard: async () => fakeMatchStandings(),
    me: async () => ({ ...me, logins: [...me.logins] }),
    rename: async (name) => {
      const clean = name.trim();
      if (clean === "" || [...clean].length > 24) throw new ApiError(422, "INVALID_NAME", "A név 1–24 karakter legyen.");
      me = { ...me, name: clean };
      return me;
    },
    deleteAccount: async () => {
      me = { id: "2", name: "Vendég 0002", guest: true, logins: [], username: null };
    },
    register: async (username, password) => {
      if (!/^[\p{L}\p{N}._-]{3,24}$/u.test(username)) throw new ApiError(422, "INVALID_USERNAME", "A felhasználónév 3–24 betű, szám, pont, kötőjel vagy aláhúzás lehet.");
      if (password.length < 8) throw new ApiError(422, "INVALID_PASSWORD", "A jelszó legalább 8 karakter legyen, és ne legyen túl hosszú.");
      if (username.toLowerCase() === "foglalt") throw new ApiError(409, "USERNAME_TAKEN", "Ez a felhasználónév már foglalt.");
      me = signedUp(me, username);
      return "fake-session";
    },
    logIn: async (username, password) => {
      if (password !== "jelszo123") throw new ApiError(400, "INVALID_LOGIN", "Hibás felhasználónév vagy jelszó.");
      me = { id: "3", name: username, guest: false, logins: ["PASSWORD"], username };
      return "fake-session";
    },
  };
}
