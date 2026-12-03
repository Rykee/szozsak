import { type GameView, parseGameView, parseStats, type Stats } from "./game";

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

export async function fetchToday(accessToken: string): Promise<GameView> {
  return parseGameView(await request("/api/puzzle/today", { headers: { Authorization: `Bearer ${accessToken}` } }));
}

export async function submitAttempt(accessToken: string, puzzleNumber: number, letters: readonly string[]): Promise<GameView> {
  return parseGameView(
    await request("/api/puzzle/today/attempts", {
      method: "POST",
      headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
      body: JSON.stringify({ puzzleNumber, letters }),
    }),
  );
}

export async function fetchStats(accessToken: string): Promise<Stats> {
  return parseStats(await request("/api/stats", { headers: { Authorization: `Bearer ${accessToken}` } }));
}
