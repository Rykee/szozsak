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

/** Exchanges the Embedded App SDK's authorization code for a Discord access token. */
export async function exchangeCode(code: string): Promise<string> {
  const body = await request("/api/auth/token", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ code }),
  });
  if (typeof body === "object" && body !== null && "access_token" in body && typeof body.access_token === "string") {
    return body.access_token;
  }
  throw new ApiError(502, "BAD_TOKEN_RESPONSE", "A szerver nem adott hozzáférési tokent.");
}

/** Everything the screens ask of the server, with the caller's access token already applied. */
export type Backend = {
  today: () => Promise<GameView>;
  submitAttempt: (puzzleNumber: number, letters: readonly string[]) => Promise<GameView>;
  stats: () => Promise<Stats>;
  /** Creates a match with the caller as its host, remembering the Discord Activity instance it was made in, if any. */
  createMatch: (instanceId: string | null) => Promise<MatchView>;
  /**
   * Joins a match by code. Joining a match you are already in just returns it. Joining one that has
   * already started makes you a spectator.
   */
  joinMatch: (code: string) => Promise<MatchView>;
  startMatch: (code: string) => Promise<MatchView>;
  matchView: (code: string) => Promise<MatchView>;
  submitMatchAttempt: (code: string, letters: readonly string[]) => Promise<MatchView>;
  /** Shows the others the row you are typing, before you send it. `row` counts your attempts so far. */
  sendDraft: (code: string, row: number, letters: readonly string[]) => Promise<void>;
  /** The open matches of a Discord Activity instance, newest first. */
  instanceMatches: (instanceId: string) => Promise<OpenMatch[]>;
  /** Sends one of the reaction emoji to everyone in the match. */
  react: (code: string, emoji: string) => Promise<MatchView>;
  /** Starts the follow-up of a finished match, or joins the one somebody already started. Returns the follow-up. */
  rematch: (code: string) => Promise<MatchView>;
  /** Finished matches the caller played, newest first. `before` is the last code of the previous page. */
  matchHistory: (before: string | null) => Promise<Page<MatchHistoryItem>>;
  /** Past daily puzzles the caller played, newest first. `before` is the last puzzle number of the previous page. */
  dailyHistory: (before: number | null) => Promise<Page<DailyHistoryItem>>;
  dailyLeaderboard: () => Promise<Standings<DailyEntry>>;
  matchLeaderboard: () => Promise<Standings<MatchEntry>>;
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
    startMatch: refuse,
    matchView: refuse,
    submitMatchAttempt: refuse,
    sendDraft: refuse,
    instanceMatches: refuse,
    react: refuse,
    rematch: refuse,
    matchHistory: refuse,
    dailyHistory: refuse,
    dailyLeaderboard: refuse,
    matchLeaderboard: refuse,
  };
})();

function matchPath(code: string, rest = ""): string {
  return `/api/matches/${encodeURIComponent(code)}${rest}`;
}

export function httpBackend(accessToken: string): Backend {
  const authorization = { Authorization: `Bearer ${accessToken}` };
  const get = (path: string) => request(path, { headers: authorization });
  const send = (method: "POST" | "PUT", path: string, body?: unknown) =>
    request(path, {
      method,
      headers: body === undefined ? authorization : { ...authorization, "Content-Type": "application/json" },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  const post = (path: string, body?: unknown) => send("POST", path, body);
  return {
    today: async () => parseGameView(await get("/api/puzzle/today")),
    submitAttempt: async (puzzleNumber, letters) => parseGameView(await post("/api/puzzle/today/attempts", { puzzleNumber, letters })),
    stats: async () => parseStats(await get("/api/stats")),
    createMatch: async (instanceId) => parseMatchView(await post("/api/matches", instanceId === null ? undefined : { instanceId })),
    joinMatch: async (code) => parseMatchView(await post(matchPath(code, "/players"))),
    startMatch: async (code) => parseMatchView(await post(matchPath(code, "/start"))),
    matchView: async (code) => parseMatchView(await get(matchPath(code))),
    submitMatchAttempt: async (code, letters) => parseMatchView(await post(matchPath(code, "/attempts"), { letters })),
    sendDraft: async (code, row, letters) => {
      await send("PUT", matchPath(code, "/draft"), { row, letters });
    },
    instanceMatches: async (instanceId) => parseOpenMatches(await get(`/api/matches?instance=${encodeURIComponent(instanceId)}`)),
    react: async (code, emoji) => parseMatchView(await post(matchPath(code, "/reactions"), { emoji })),
    rematch: async (code) => parseMatchView(await post(matchPath(code, "/rematch"))),
    matchHistory: async (before) => parseMatchHistory(await get(`/api/matches/history?before=${encodeURIComponent(before ?? "")}`)),
    dailyHistory: async (before) => parseDailyHistory(await get(`/api/puzzle/history?before=${before ?? ""}`)),
    dailyLeaderboard: async () => parseDailyStandings(await get("/api/leaderboard/daily")),
    matchLeaderboard: async () => parseMatchStandings(await get("/api/leaderboard/matches")),
  };
}
