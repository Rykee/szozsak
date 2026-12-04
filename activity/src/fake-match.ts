/**
 * One match on the dev preview's fake server. Simulated players join, guess, react and watch over time.
 * Their progress is a pure function of the clock, so a poll at any moment gets the answer a server would give.
 * Reactions are the exception: they are generated as time passes, so each gets a stable id.
 */
import { ApiError } from "./api";
import { type Bot, botDraft, botProgress, boardOf, checkGuess, type FakeOptions, MAX_ATTEMPTS, score, seeded } from "./fake-game";
import type { Attempt } from "./game";
import type { MatchHistoryItem } from "./history";
import type { MatchView, OpenMatch, Player, Reaction, Rematch, Role, Spectator } from "./match";
import { REACTION_EMOJIS } from "./match-logic";

export const YOU = "Márk";
const MAX_PLAYERS = 10;
const REACTION_EVERY_MS = 3500;
const REACTION_WINDOW_MS = 15_000;
const REACTION_MIN_GAP_MS = 500;
const BOT_REMATCH_AFTER_MS = 10_000;

export const OPPONENTS: readonly Bot[] = [
  { name: "Zsófi", joinsAfterMs: 1500, solvesAt: 4, paceMs: 7000 },
  { name: "Bence", joinsAfterMs: 3500, solvesAt: 5, paceMs: 5000 },
  { name: "Kata", joinsAfterMs: 5000, solvesAt: null, paceMs: 9000 },
  { name: "Dani a nagyon hosszú nevű", joinsAfterMs: 7500, solvesAt: 3, paceMs: 8000 },
];

/** People who watch a started match, and how long after the start each turns up. */
const WATCHERS: readonly { name: string; afterStartMs: number }[] = [
  { name: "Réka", afterStartMs: 4000 },
  { name: "Tamás", afterStartMs: 15_000 },
];

/** When a match somebody else hosts starts: never by itself, at once, or some time after you joined. */
export type AutoStart = { kind: "never" } | { kind: "at-creation" } | { kind: "after-join"; ms: number };

export type MatchSpec = {
  code: string;
  instanceId: string | null;
  /** The simulated host, or null when you host. */
  host: Bot | null;
  /** Everyone else, who joins `joinsAfterMs` after the match was created. */
  bots: readonly Bot[];
  answer: readonly string[];
  autoStart: AutoStart;
  /** The settings the match starts with, such as a follow-up's, which keeps the old match's. */
  settings?: FakeSettings;
};

export type FakeSettings = { limitSeconds: number; maxAttempts: number };

type RecordedReaction = Reaction & { at: number };

/** Solved players first by guesses then time, the rest in join order. Ties share a place. */
export function ranked(players: Player[]): Player[] {
  const solved = players.filter((player) => player.solvedInMs !== null);
  const faster = (a: Player, b: Player): boolean => a.attempts < b.attempts || (a.attempts === b.attempts && (a.solvedInMs ?? 0) < (b.solvedInMs ?? 0));
  const order = [...solved].sort((a, b) => (faster(a, b) ? -1 : faster(b, a) ? 1 : 0));
  const placed = order.map((player) => ({ ...player, place: 1 + order.filter((other) => faster(other, player)).length }));
  return [...placed, ...players.filter((player) => player.solvedInMs === null)];
}

export type FakeMatch = {
  readonly spec: MatchSpec;
  readonly createdAt: number;
  /** The follow-up the host started, once there is one. */
  followUp: Rematch | null;
  settings: () => FakeSettings;
  /** You set the lobby's time limit and guesses, as its host. */
  configure: (limitSeconds: number, maxAttempts: number, now: number) => MatchView;
  /** You remove a simulated player from the lobby, as its host. */
  kick: (playerId: string, now: number) => MatchView;
  /** Joins you to the match as a player in the lobby, as a spectator once it has started. */
  join: (now: number) => void;
  view: (now: number) => MatchView;
  start: (now: number) => MatchView;
  submit: (letters: readonly string[], now: number) => MatchView;
  react: (emoji: string, now: number) => void;
  /** The match as the home screen's list shows it, or null once it is over. */
  listing: (now: number) => OpenMatch | null;
  /** The match as your history shows it, or null while it is not a finished match you played. */
  historyItem: (now: number) => MatchHistoryItem | null;
  /** Whether the simulated host starts a follow-up now: some time after you first saw the results. */
  botRematchDue: (now: number) => boolean;
};

export function createFakeMatch(options: FakeOptions, spec: MatchSpec, createdAt: number): FakeMatch {
  let settings: FakeSettings = spec.settings ?? { limitSeconds: options.limitSeconds, maxAttempts: MAX_ATTEMPTS };
  const kicked = new Set<string>();
  const limitMs = (): number => settings.limitSeconds * 1000;
  const answer = spec.answer;
  const answerView = { word: answer.join(""), letters: [...answer] };
  const roster: readonly Bot[] = spec.host === null ? spec.bots : [spec.host, ...spec.bots];
  const mine: Attempt[] = [];
  let role: Role | null = spec.host === null ? "PLAYER" : null;
  let joinedAt: number | null = spec.host === null ? createdAt : null;
  let startedByYou: number | null = null;
  let lastGuessAt = 0;
  let finishedSeenAt: number | null = null;
  let lastReactionAt: number | null = null;
  let reactions: RecordedReaction[] = [];
  let nextReactionId = 1;
  let nextTickAt = createdAt + REACTION_EVERY_MS;
  const match: FakeMatch = {
    spec,
    createdAt,
    followUp: null,
    settings: () => settings,
    configure,
    kick,
    join,
    view,
    start,
    submit,
    react,
    listing,
    historyItem,
    botRematchDue: (now) => spec.host !== null && role !== null && match.followUp === null && finishedSeenAt !== null && now - finishedSeenAt >= BOT_REMATCH_AFTER_MS,
  };

  function startOf(now: number): number | null {
    const at = startedByYou ?? autoStartAt();
    return at !== null && now >= at ? at : null;
  }

  function autoStartAt(): number | null {
    switch (spec.autoStart.kind) {
      case "never":
        return null;
      case "at-creation":
        return createdAt;
      case "after-join":
        return joinedAt === null ? null : joinedAt + spec.autoStart.ms;
      default: {
        const _exhaustive: never = spec.autoStart;
        return _exhaustive;
      }
    }
  }

  function joinedBots(now: number, started: number | null): { bot: Bot; index: number }[] {
    return roster.flatMap((bot, index) => (!kicked.has(botId(index)) && (started !== null || now >= createdAt + bot.joinsAfterMs) ? [{ bot, index }] : []));
  }

  function watchers(now: number, started: number | null): string[] {
    return started === null ? [] : WATCHERS.filter((watcher) => now >= started + watcher.afterStartMs).map((watcher) => watcher.name);
  }

  /** Makes the reactions simulated people would have sent by now. */
  function catchUp(now: number): void {
    while (nextTickAt <= now) {
      const at = nextTickAt;
      nextTickAt += REACTION_EVERY_MS;
      const started = startOf(at);
      const names = [...joinedBots(at, started).map(({ bot }) => bot.name), ...watchers(at, started)];
      const random = seeded(Math.round(at / REACTION_EVERY_MS));
      const name = names[Math.floor(random() * names.length)];
      if (name === undefined) continue;
      reactions.push({ id: nextReactionId++, at, name, emoji: REACTION_EMOJIS[Math.floor(random() * REACTION_EMOJIS.length)] ?? "👏" });
    }
    reactions = reactions.filter((reaction) => now - reaction.at <= 4 * REACTION_WINDOW_MS);
  }

  function recentReactions(now: number): Reaction[] {
    return reactions
      .filter((reaction) => now - reaction.at <= REACTION_WINDOW_MS)
      .slice(-50)
      .map(({ id, name, emoji }) => ({ id, name, emoji }));
  }

  function botId(index: number): string {
    return `bot-${index}`;
  }

  function lobbyPlayer(bot: Bot, index: number): Player {
    return { id: botId(index), name: bot.name, you: false, host: bot === spec.host, status: "IN_PROGRESS", marks: [], letters: null, attempts: 0, solvedInMs: null, place: null, typed: 0, draft: null };
  }

  /** Players in join order: the simulated host first when there is one, then you, then the rest. */
  function inJoinOrder(you: Player | null, others: Player[]): Player[] {
    if (you === null) return others;
    return spec.host === null ? [you, ...others] : [...others.slice(0, 1), you, ...others.slice(1)];
  }

  function spectatorList(now: number, started: number | null): Spectator[] {
    const others = watchers(now, started).map((name): Spectator => ({ name, you: false }));
    return role === "SPECTATOR" ? [...others, { name: YOU, you: true }] : others;
  }

  function isFinished(now: number, started: number, botsDone: boolean): boolean {
    const iAmDone = role !== "PLAYER" || boardOf(mine, answer, "never", settings.maxAttempts).status !== "IN_PROGRESS";
    return now - started >= limitMs() || (iAmDone && botsDone);
  }

  function view(now: number): MatchView {
    if (role === null) throw new ApiError(403, "NOT_IN_MATCH", "Nem vagy tagja ennek a játéknak.");
    catchUp(now);
    const started = startOf(now);
    const joined = joinedBots(now, started);
    const base = {
      code: spec.code,
      youAreHost: role === "PLAYER" && spec.host === null,
      maxPlayers: MAX_PLAYERS,
      timeLimitSeconds: settings.limitSeconds,
      maxAttempts: settings.maxAttempts,
      spectators: spectatorList(now, started),
      reactions: recentReactions(now),
      rematch: match.followUp,
    };

    if (started === null) {
      const you: Player = { id: "me", name: YOU, you: true, host: spec.host === null, status: "IN_PROGRESS", marks: [], letters: [], attempts: 0, solvedInMs: null, place: null, typed: 0, draft: null };
      return { ...base, status: "LOBBY", role: "PLAYER", you: null, answer: null, players: inJoinOrder(you, joined.map(({ bot, index }) => lobbyPlayer(bot, index))) };
    }

    const elapsed = Math.min(now - started, limitMs());
    const progress = joined.map(({ bot, index }) => ({
      bot,
      index,
      ...botProgress(bot, index + 1, elapsed, answer, settings.maxAttempts),
      typing: botDraft(bot, index + 1, elapsed, answer, settings.maxAttempts),
    }));
    const finished = isFinished(now, started, progress.every((entry) => entry.status !== "IN_PROGRESS"));
    if (finished) finishedSeenAt ??= now;
    const myBoard = boardOf(mine, answer, "when-over", settings.maxAttempts);
    const sees = finished || role === "SPECTATOR" || myBoard.status !== "IN_PROGRESS";
    const others = progress.map(
      ({ bot, index, attempts, status, doneAtMs, typing }): Player => ({
        id: botId(index),
        name: bot.name,
        you: false,
        host: bot === spec.host,
        status,
        marks: attempts.map((attempt) => attempt.marks),
        letters: sees ? attempts.map((attempt) => attempt.letters) : null,
        attempts: attempts.length,
        solvedInMs: status === "WON" ? doneAtMs : null,
        place: null,
        typed: finished ? 0 : typing.length,
        draft: sees ? (finished ? [] : typing) : null,
      }),
    );
    const shownAnswer = sees ? answerView : null;
    const remainingMs = limitMs() - (now - started);

    if (role === "SPECTATOR") {
      const players = inJoinOrder(null, others);
      return finished
        ? { ...base, status: "FINISHED", role, you: null, answer: answerView, players: ranked(players) }
        : { ...base, status: "PLAYING", role, you: null, answer: answerView, remainingMs, players };
    }
    const you: Player = {
      id: "me",
      name: YOU,
      you: true,
      host: spec.host === null,
      status: myBoard.status,
      marks: mine.map((attempt) => attempt.marks),
      letters: mine.map((attempt) => attempt.letters),
      attempts: mine.length,
      solvedInMs: myBoard.status === "WON" ? lastGuessAt - started : null,
      place: null,
      typed: 0,
      draft: sees ? [] : null,
    };
    const players = inJoinOrder(you, others);
    return finished
      ? { ...base, status: "FINISHED", role, you: { ...boardOf(mine, answer, "always", settings.maxAttempts), answer: answerView }, answer: answerView, players: ranked(players) }
      : { ...base, status: "PLAYING", role, you: myBoard, answer: shownAnswer, remainingMs, players };
  }

  function join(now: number): void {
    if (role !== null) return;
    role = startOf(now) === null ? "PLAYER" : "SPECTATOR";
    joinedAt = now;
  }

  /** The lobby you host, or why there is none. */
  function requireLobbyHost(now: number): void {
    if (spec.host !== null) throw new ApiError(403, "NOT_HOST", "Ezt csak a házigazda teheti meg.");
    if (startOf(now) !== null) throw new ApiError(409, "MATCH_STARTED", "A játék már elkezdődött.");
  }

  function start(now: number): MatchView {
    if (spec.host !== null) throw new ApiError(403, "NOT_HOST", "Ezt csak a házigazda teheti meg.");
    startedByYou ??= now;
    return view(now);
  }

  function configure(limitSeconds: number, maxAttempts: number, now: number): MatchView {
    requireLobbyHost(now);
    if (limitSeconds % 60 !== 0 || limitSeconds < 60 || limitSeconds > 1800 || maxAttempts < 3 || maxAttempts > 10) {
      throw new ApiError(422, "INVALID_SETTINGS", "Érvénytelen beállítás.");
    }
    settings = { limitSeconds, maxAttempts };
    return view(now);
  }

  function kick(playerId: string, now: number): MatchView {
    requireLobbyHost(now);
    if (playerId === "me") throw new ApiError(422, "CANNOT_KICK_HOST", "A házigazdát nem lehet kirúgni.");
    kicked.add(playerId);
    return view(now);
  }

  function submit(letters: readonly string[], now: number): MatchView {
    if (role === "SPECTATOR") throw new ApiError(403, "NOT_A_PLAYER", "Nézőként nem tippelhetsz.");
    const before = view(now);
    if (before.status === "LOBBY") throw new ApiError(409, "MATCH_NOT_STARTED", "A játék még nem kezdődött el.");
    if (before.status === "FINISHED") throw new ApiError(409, "MATCH_OVER", "Vége a játéknak.");
    if (before.you === null || before.you.status !== "IN_PROGRESS") throw new ApiError(409, "GAME_OVER", "Ennek a játéknak vége.");
    checkGuess(letters);
    mine.push({ letters: [...letters], marks: score(letters, answer) });
    lastGuessAt = now;
    return view(now);
  }

  function react(emoji: string, now: number): void {
    if (role === null) throw new ApiError(403, "NOT_IN_MATCH", "Nem vagy tagja ennek a játéknak.");
    if (!REACTION_EMOJIS.includes(emoji)) throw new ApiError(422, "INVALID_REACTION", "Ismeretlen reakció.");
    catchUp(now);
    if (lastReactionAt !== null && now - lastReactionAt < REACTION_MIN_GAP_MS) throw new ApiError(429, "TOO_MANY_REACTIONS", "Lassíts egy kicsit!");
    lastReactionAt = now;
    reactions.push({ id: nextReactionId++, at: now, name: YOU, emoji });
  }

  function listing(now: number): OpenMatch | null {
    const started = startOf(now);
    const joined = joinedBots(now, started);
    if (started !== null && isFinished(now, started, joined.every(({ bot, index }) => botProgress(bot, index + 1, Math.min(now - started, limitMs()), answer, settings.maxAttempts).status !== "IN_PROGRESS"))) return null;
    return {
      code: spec.code,
      hostName: spec.host?.name ?? YOU,
      status: started === null ? "LOBBY" : "PLAYING",
      players: joined.length + (role === "PLAYER" ? 1 : 0),
    };
  }

  function historyItem(now: number): MatchHistoryItem | null {
    const started = startOf(now);
    if (role !== "PLAYER" || started === null) return null;
    const current = view(now);
    const me = current.players.find((player) => player.you);
    if (current.status !== "FINISHED" || me === undefined) return null;
    return {
      code: spec.code,
      playedAt: new Date(started).toISOString(),
      answer: answerView,
      place: me.place,
      attempts: me.attempts,
      solved: me.status === "WON",
      players: current.players.length,
    };
  }

  return match;
}
