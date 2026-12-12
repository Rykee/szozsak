import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError, httpBackend } from "./api";

type Call = { path: string; method: string; body: unknown; authorization: string | null };

/** Replaces fetch with a recorder that answers every request with body. */
function serve(body: unknown, status = 200): Call[] {
  const calls: Call[] = [];
  vi.stubGlobal("fetch", async (path: string, init: RequestInit = {}) => {
    const headers = new Headers(init.headers);
    calls.push({
      path,
      method: init.method ?? "GET",
      body: typeof init.body === "string" ? (JSON.parse(init.body) as unknown) : undefined,
      authorization: headers.get("Authorization"),
    });
    return new Response(JSON.stringify(body), { status });
  });
  return calls;
}

afterEach(() => vi.unstubAllGlobals());

const backend = httpBackend("tok");

describe("a daily guess", () => {
  it("names the Activity instance it was made in, or none outside Discord", async () => {
    const calls = serve({ not: "a game" });
    await backend.submitAttempt(12, ["t"], "i-1-gc-2-3").catch(() => undefined);
    await backend.submitAttempt(12, ["t"], null).catch(() => undefined);
    expect(calls.map((call) => [call.path, call.body])).toEqual([
      ["/api/puzzle/today/attempts", { puzzleNumber: 12, letters: ["t"], instanceId: "i-1-gc-2-3" }],
      ["/api/puzzle/today/attempts", { puzzleNumber: 12, letters: ["t"] }],
    ]);
  });
});

describe("the match endpoints", () => {
  it("creates a match with the instance id in the body, or with no body outside Discord", async () => {
    const calls = serve({ not: "a match" });
    await backend.createMatch("1234").catch(() => undefined);
    await backend.createMatch(null).catch(() => undefined);
    expect(calls.map((call) => [call.path, call.method, call.body])).toEqual([
      ["/api/matches", "POST", { instanceId: "1234" }],
      ["/api/matches", "POST", undefined],
    ]);
    expect(calls[0]?.authorization).toBe("Bearer tok");
  });

  it("reads the match to come back to, or null when the server has none", async () => {
    const calls: string[] = [];
    vi.stubGlobal("fetch", async (path: string) => {
      calls.push(path);
      return new Response(null, { status: 204 });
    });
    expect(await backend.currentMatch()).toBeNull();
    expect(calls).toEqual(["/api/matches/current"]);
  });

  it("lists the open matches of an instance by its escaped id", async () => {
    const calls = serve([{ code: "K7M2Q", hostName: "Alíz", status: "LOBBY", players: 3 }]);
    const matches = await backend.instanceMatches("a b&c");
    expect(calls[0]).toMatchObject({ path: "/api/matches?instance=a%20b%26c", method: "GET" });
    expect(matches).toEqual([{ code: "K7M2Q", hostName: "Alíz", status: "LOBBY", players: 3 }]);
  });

  it("sends a reaction and asks for a rematch on the match's own paths", async () => {
    const calls = serve({ not: "a match" });
    await backend.react("K7M2Q", "🔥").catch(() => undefined);
    await backend.rematch("K7M2Q").catch(() => undefined);
    expect(calls.map((call) => [call.path, call.method, call.body])).toEqual([
      ["/api/matches/K7M2Q/reactions", "POST", { emoji: "🔥" }],
      ["/api/matches/K7M2Q/rematch", "POST", undefined],
    ]);
  });

  it("surfaces an error body's code and message", async () => {
    serve({ code: "TOO_MANY_REACTIONS", message: "Lassíts egy kicsit!" }, 429);
    const error = await backend.react("K7M2Q", "🔥").catch((failure: unknown) => failure);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 429, code: "TOO_MANY_REACTIONS", message: "Lassíts egy kicsit!" });
  });
});

describe("the history endpoints", () => {
  it("asks for the first page with an empty cursor and the next with the last code", async () => {
    const calls = serve({ items: [], more: false });
    await backend.matchHistory(null);
    await backend.matchHistory("K7M2Q");
    expect(calls.map((call) => call.path)).toEqual(["/api/matches/history?before=", "/api/matches/history?before=K7M2Q"]);
  });

  it("pages the daily history by puzzle number", async () => {
    const calls = serve({ items: [], more: false });
    await backend.dailyHistory(null);
    await backend.dailyHistory(31);
    expect(calls.map((call) => call.path)).toEqual(["/api/puzzle/history?before=", "/api/puzzle/history?before=31"]);
  });

  it("rejects a page that does not match the contract", async () => {
    serve({ items: [{ code: "K7M2Q" }], more: false });
    await expect(backend.matchHistory(null)).rejects.toThrow();
  });
});
