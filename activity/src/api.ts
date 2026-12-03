import { type GameView, parseGameView, parseStats, type Stats } from "./game";
import { type MatchView, parseMatchView } from "./match";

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
  /** Creates a match with the caller as its host. */
  createMatch: () => Promise<MatchView>;
  /** Joins a match by code. Joining a match you are already in just returns it. */
  joinMatch: (code: string) => Promise<MatchView>;
  startMatch: (code: string) => Promise<MatchView>;
  matchView: (code: string) => Promise<MatchView>;
  submitMatchAttempt: (code: string, letters: readonly string[]) => Promise<MatchView>;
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
  };
})();

function matchPath(code: string, rest = ""): string {
  return `/api/matches/${encodeURIComponent(code)}${rest}`;
}

export function httpBackend(accessToken: string): Backend {
  const authorization = { Authorization: `Bearer ${accessToken}` };
  const get = (path: string) => request(path, { headers: authorization });
  const post = (path: string, body?: unknown) =>
    request(path, {
      method: "POST",
      headers: body === undefined ? authorization : { ...authorization, "Content-Type": "application/json" },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  return {
    today: async () => parseGameView(await get("/api/puzzle/today")),
    submitAttempt: async (puzzleNumber, letters) => parseGameView(await post("/api/puzzle/today/attempts", { puzzleNumber, letters })),
    stats: async () => parseStats(await get("/api/stats")),
    createMatch: async () => parseMatchView(await post("/api/matches")),
    joinMatch: async (code) => parseMatchView(await post(matchPath(code, "/players"))),
    startMatch: async (code) => parseMatchView(await post(matchPath(code, "/start"))),
    matchView: async (code) => parseMatchView(await get(matchPath(code))),
    submitMatchAttempt: async (code, letters) => parseMatchView(await post(matchPath(code, "/attempts"), { letters })),
  };
}
