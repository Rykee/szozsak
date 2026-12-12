import { type AuthApi, type Me, parseMe, parseProviders, parseSignedIn } from "./account";
import { type GameView, parseGameView, parseStats, type Stats } from "./game";
import { type DailyHistoryItem, type MatchHistoryItem, type Page, parseDailyHistory, parseMatchHistory } from "./history";
import { type DailyEntry, type MatchEntry, parseDailyStandings, parseMatchStandings, type Standings } from "./leaderboard";
import { type MatchView, type OpenMatch, parseMatchView, parseOpenMatches } from "./match";

/** An error response from the backend, with its code such as GAME_OVER. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
  ) {
    super(message);
  }
}

async function request(path: string, init: RequestInit): Promise<unknown> {
  const response = await fetch(path, init);
  const body: unknown = await response.json().catch(() => null);
  if (!response.ok) {
    const code = typeof body === "object" && body !== null && "code" in body && typeof body.code === "string" ? body.code : "HTTP_" + response.status;
    const message = typeof body === "object" && body !== null && "message" in body && typeof body.message === "string" ? body.message : response.statusText;
    throw new ApiError(response.status, code, message);
  }
  return body;
}

function postJson(path: string, body: unknown, session: string | null): Promise<unknown> {
  const headers: Record<string, string> = { "Content-Type": "application/json" };
  if (session !== null) headers.Authorization = `Bearer ${session}`;
  return request(path, { method: "POST", headers, body: JSON.stringify(body) });
}

/** The server's sign-in calls. */
export const httpAuth: AuthApi = {
  providers: async () => parseProviders(await request("/api/auth/providers", {})),
  guest: async () => parseSignedIn(await postJson("/api/auth/guest", {}, null)),
  external: async (provider, code, redirectUri, session) =>
    parseSignedIn(await postJson(`/api/auth/${provider.toLowerCase()}`, redirectUri === null ? { code } : { code, redirectUri }, session)),
  register: async (username, password, session) => parseSignedIn(await postJson("/api/auth/register", { username, password }, session)),
  logIn: async (username, password) => parseSignedIn(await postJson("/api/auth/login", { username, password }, null)),
  logOut: async (session) => {
    await postJson("/api/auth/logout", {}, session);
  },
};

/** Everything the screens ask of the server, with the caller's access token already applied. */
export type Backend = {
  today: () => Promise<GameView>;
  /** Plays a guess. The server shows a finished game to the channel of the Discord Activity instance, if any. */
  submitAttempt: (puzzleNumber: number, letters: readonly string[], instanceId: string | null) => Promise<GameView>;
  stats: () => Promise<Stats>;
  /** Creates a match with the caller as its host, remembering the Discord Activity instance it was made in, if any. */
  createMatch: (instanceId: string | null) => Promise<MatchView>;
  /**
   * Joins a match by code. Joining a match you are already in just returns it. Joining one that has
   * already started makes you a spectator.
   */
  joinMatch: (code: string) => Promise<MatchView>;
  /** The unfinished match this player's app closed in, so that it opens there again, or null for none. */
  currentMatch: () => Promise<MatchView | null>;
  startMatch: (code: string) => Promise<MatchView>;
  matchView: (code: string) => Promise<MatchView>;
  submitMatchAttempt: (code: string, letters: readonly string[]) => Promise<MatchView>;
  /** Shows the others the row you are typing, before you send it. `row` counts your attempts so far. */
  sendDraft: (code: string, row: number, letters: readonly string[]) => Promise<void>;
  /** The open matches of a Discord Activity instance, newest first. */
  instanceMatches: (instanceId: string) => Promise<OpenMatch[]>;
  /** Sends one of the reaction emoji to everyone in the match. */
  react: (code: string, emoji: string) => Promise<MatchView>;
  /**
   * Starts the follow-up of a finished match as its host, or joins the one the host started. Anyone else
   * is refused with WAITING_FOR_HOST until the host has started it. Returns the follow-up.
   */
  rematch: (code: string) => Promise<MatchView>;
  /** The host sets the lobby's time limit, in whole minutes given as seconds, and the number of guesses. */
  configureMatch: (code: string, timeLimitSeconds: number, maxAttempts: number) => Promise<MatchView>;
  /** The host removes a player from the lobby. They cannot come back to this match. */
  kickPlayer: (code: string, playerId: string) => Promise<MatchView>;
  /** Says you left the match's screen: you give up your lobby seat, and a host hands the host on. */
  leaveMatch: (code: string) => Promise<void>;
  /** Finished matches the caller played, newest first. `before` is the last code of the previous page. */
  matchHistory: (before: string | null) => Promise<Page<MatchHistoryItem>>;
  /** Past daily puzzles the caller played, newest first. `before` is the last puzzle number of the previous page. */
  dailyHistory: (before: number | null) => Promise<Page<DailyHistoryItem>>;
  dailyLeaderboard: () => Promise<Standings<DailyEntry>>;
  matchLeaderboard: () => Promise<Standings<MatchEntry>>;
  me: () => Promise<Me>;
  rename: (name: string) => Promise<Me>;
  deleteAccount: () => Promise<void>;
  /** Adds a username and password to this account, or makes the account if this one is gone. Returns a new session. */
  register: (username: string, password: string) => Promise<string>;
  /** Signs in to the account with this username. Returns its session, which replaces this one. */
  logIn: (username: string, password: string) => Promise<string>;
};

/** The backend before login. The screens that show then never call it. */
export const loggedOut: Backend = (() => {
  const refuse = (): Promise<never> => Promise.reject(new ApiError(401, "NOT_LOGGED_IN", "Nem vagy bejelentkezve."));
  return {
    today: refuse,
    submitAttempt: refuse,
    stats: refuse,
    createMatch: refuse,
    joinMatch: refuse,
    currentMatch: refuse,
    startMatch: refuse,
    matchView: refuse,
    submitMatchAttempt: refuse,
    sendDraft: refuse,
    instanceMatches: refuse,
    react: refuse,
    rematch: refuse,
    configureMatch: refuse,
    kickPlayer: refuse,
    leaveMatch: refuse,
    matchHistory: refuse,
    dailyHistory: refuse,
    dailyLeaderboard: refuse,
    matchLeaderboard: refuse,
    me: refuse,
    rename: refuse,
    deleteAccount: refuse,
    register: refuse,
    logIn: refuse,
  };
})();

function matchPath(code: string, rest = ""): string {
  return `/api/matches/${encodeURIComponent(code)}${rest}`;
}

/**
 * The backend for one session. `onSignedOut` runs when the server no longer knows the session, for example
 * after the account was deleted on another device.
 */
export function httpBackend(session: string, onSignedOut: () => void = () => undefined): Backend {
  const authorization = { Authorization: `Bearer ${session}` };
  const signedIn = async (path: string, init: RequestInit): Promise<unknown> => {
    try {
      return await request(path, init);
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) onSignedOut();
      throw error;
    }
  };
  const get = (path: string) => signedIn(path, { headers: authorization });
  const send = (method: "POST" | "PUT" | "PATCH" | "DELETE", path: string, body?: unknown) =>
    signedIn(path, {
      method,
      headers: body === undefined ? authorization : { ...authorization, "Content-Type": "application/json" },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  const post = (path: string, body?: unknown) => send("POST", path, body);
  return {
    today: async () => parseGameView(await get("/api/puzzle/today")),
    submitAttempt: async (puzzleNumber, letters, instanceId) =>
      parseGameView(await post("/api/puzzle/today/attempts", instanceId === null ? { puzzleNumber, letters } : { puzzleNumber, letters, instanceId })),
    stats: async () => parseStats(await get("/api/stats")),
    createMatch: async (instanceId) => parseMatchView(await post("/api/matches", instanceId === null ? undefined : { instanceId })),
    joinMatch: async (code) => parseMatchView(await post(matchPath(code, "/players"))),
    currentMatch: async () => {
      const body = await get("/api/matches/current");
      return body === null ? null : parseMatchView(body);
    },
    startMatch: async (code) => parseMatchView(await post(matchPath(code, "/start"))),
    matchView: async (code) => parseMatchView(await get(matchPath(code))),
    submitMatchAttempt: async (code, letters) => parseMatchView(await post(matchPath(code, "/attempts"), { letters })),
    sendDraft: async (code, row, letters) => {
      await send("PUT", matchPath(code, "/draft"), { row, letters });
    },
    instanceMatches: async (instanceId) => parseOpenMatches(await get(`/api/matches?instance=${encodeURIComponent(instanceId)}`)),
    react: async (code, emoji) => parseMatchView(await post(matchPath(code, "/reactions"), { emoji })),
    rematch: async (code) => parseMatchView(await post(matchPath(code, "/rematch"))),
    configureMatch: async (code, timeLimitSeconds, maxAttempts) => parseMatchView(await send("PUT", matchPath(code, "/settings"), { timeLimitSeconds, maxAttempts })),
    kickPlayer: async (code, playerId) => parseMatchView(await send("DELETE", matchPath(code, `/players/${encodeURIComponent(playerId)}`))),
    leaveMatch: async (code) => {
      // keepalive lets the request finish when leaving the screen also leaves the page.
      await signedIn(matchPath(code, "/leave"), { method: "POST", headers: authorization, keepalive: true });
    },
    matchHistory: async (before) => parseMatchHistory(await get(`/api/matches/history?before=${encodeURIComponent(before ?? "")}`)),
    dailyHistory: async (before) => parseDailyHistory(await get(`/api/puzzle/history?before=${before ?? ""}`)),
    dailyLeaderboard: async () => parseDailyStandings(await get("/api/leaderboard/daily")),
    matchLeaderboard: async () => parseMatchStandings(await get("/api/leaderboard/matches")),
    me: async () => parseMe(await get("/api/me")),
    rename: async (name) => parseMe(await send("PATCH", "/api/me", { name })),
    deleteAccount: async () => {
      await send("DELETE", "/api/me");
    },
    register: async (username, password) => (await httpAuth.register(username, password, session)).session,
    logIn: async (username, password) => (await httpAuth.logIn(username, password)).session,
  };
}
