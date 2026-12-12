import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { Backend } from "./api";
import { ApiError } from "./api";
import { createFakeBackend } from "./fake-backend";
import { type MatchView, parseMatchView } from "./match";

/** The fake server is only useful if it speaks the real contract, so every view goes through the strict parser. */
function onTheWire(view: MatchView): MatchView {
  return parseMatchView(JSON.parse(JSON.stringify(view)));
}

function setUp(): Backend {
  return createFakeBackend({ dailyAnswer: ["t", "o", "r", "n", "a"], matchAnswer: ["sz", "e", "r", "d", "a"], limitSeconds: 60, instanceId: "chan" });
}

async function rejection(promise: Promise<unknown>): Promise<ApiError> {
  const error = await promise.then(
    () => null,
    (failure: unknown) => failure,
  );
  if (!(error instanceof ApiError)) throw new Error("expected an ApiError");
  return error;
}

beforeEach(() => {
  vi.useFakeTimers();
  vi.setSystemTime(new Date("2026-12-03T12:00:00Z"));
});
afterEach(() => vi.useRealTimers());

describe("a match you host", () => {
  it("speaks the contract in every stage", async () => {
    const backend = setUp();
    const lobby = onTheWire(await backend.createMatch("chan"));
    expect(lobby).toMatchObject({ status: "LOBBY", role: "PLAYER", youAreHost: true, code: "K7M2Q" });
    expect(onTheWire(await backend.startMatch("K7M2Q")).status).toBe("PLAYING");
    vi.advanceTimersByTime(61_000);
    const finished = onTheWire(await backend.matchView("K7M2Q"));
    expect(finished.status).toBe("FINISHED");
    expect(finished.answer?.word).toBe("szerda");
  });

  it("keeps other players' letters back until you are done, then shows them with the answer", async () => {
    const backend = setUp();
    await backend.createMatch(null);
    await backend.startMatch("K7M2Q");
    vi.advanceTimersByTime(20_000);
    const during = onTheWire(await backend.matchView("K7M2Q"));
    if (during.status !== "PLAYING") throw new Error("expected PLAYING");
    expect(during.answer).toBeNull();
    expect(during.players.filter((player) => !player.you).every((player) => player.letters === null)).toBe(true);

    // Six wrong guesses end your game, and with it the secret.
    for (let guess = 0; guess < 6; guess++) await backend.submitMatchAttempt("K7M2Q", ["a", "b", "c", "d", "e"]);
    const over = onTheWire(await backend.matchView("K7M2Q"));
    expect(over.answer?.word).toBe("szerda");
    expect(over.players.filter((player) => !player.you && player.attempts > 0).every((player) => player.letters !== null)).toBe(true);
  });

  it("lists simulated spectators once it is running", async () => {
    const backend = setUp();
    await backend.createMatch(null);
    await backend.startMatch("K7M2Q");
    vi.advanceTimersByTime(5000);
    const view = onTheWire(await backend.matchView("K7M2Q"));
    expect(view.spectators.map((spectator) => spectator.name)).toEqual(["Réka"]);
  });
});

describe("the instance's matches", () => {
  it("lists a lobby and a running match, newest first", async () => {
    const matches = await setUp().instanceMatches("chan");
    expect(matches).toEqual([
      { code: "ALIZ2", hostName: "Alíz", status: "LOBBY", players: 3 },
      { code: "GABOR", hostName: "Gábor", status: "PLAYING", players: 4 },
    ]);
  });

  it("lists nothing for another instance, and your own match under your name", async () => {
    const backend = setUp();
    expect(await backend.instanceMatches("elsewhere")).toEqual([]);
    vi.advanceTimersByTime(1000);
    await backend.createMatch("chan");
    expect((await backend.instanceMatches("chan"))[0]).toEqual({ code: "K7M2Q", hostName: "Márk", status: "LOBBY", players: 1 });
  });

  it("makes you a player in a lobby and a spectator in a running match", async () => {
    const backend = setUp();
    const lobby = onTheWire(await backend.joinMatch("ALIZ2"));
    expect(lobby).toMatchObject({ status: "LOBBY", role: "PLAYER", youAreHost: false });
    const watching = onTheWire(await backend.joinMatch("GABOR"));
    if (watching.status !== "PLAYING" || watching.role !== "SPECTATOR") throw new Error("expected a spectator of a running match");
    expect(watching.you).toBeNull();
    expect(watching.answer).not.toBeNull();
    expect(watching.players.every((player) => player.letters !== null)).toBe(true);
    expect(watching.spectators.some((spectator) => spectator.you)).toBe(true);
    expect((await rejection(backend.submitMatchAttempt("GABOR", ["a", "b", "c", "d", "e"]))).code).toBe("NOT_A_PLAYER");
  });

  it("starts a joined lobby by itself", async () => {
    const backend = setUp();
    await backend.joinMatch("ALIZ2");
    vi.advanceTimersByTime(9000);
    expect((await backend.matchView("ALIZ2")).status).toBe("PLAYING");
  });

  it("refuses a match you have not joined", async () => {
    expect((await rejection(setUp().matchView("GABOR"))).code).toBe("NOT_IN_MATCH");
    expect((await rejection(setUp().joinMatch("ZZZZZ"))).code).toBe("MATCH_NOT_FOUND");
  });
});

describe("reactions", () => {
  it("shows your own reaction in the response, with an id above any seen", async () => {
    const backend = setUp();
    const before = onTheWire(await backend.createMatch(null));
    const after = onTheWire(await backend.react("K7M2Q", "🔥"));
    const mine = after.reactions.find((reaction) => reaction.name === "Márk");
    expect(mine?.emoji).toBe("🔥");
    expect(mine?.id).toBeGreaterThan(Math.max(0, ...before.reactions.map((reaction) => reaction.id)));
  });

  it("refuses a second reaction within half a second, and an emoji outside the set", async () => {
    const backend = setUp();
    await backend.createMatch(null);
    await backend.react("K7M2Q", "🔥");
    expect(await rejection(backend.react("K7M2Q", "👏"))).toMatchObject({ status: 429, code: "TOO_MANY_REACTIONS" });
    vi.advanceTimersByTime(600);
    expect(await rejection(backend.react("K7M2Q", "🍕"))).toMatchObject({ status: 422, code: "INVALID_REACTION" });
    expect(onTheWire(await backend.react("K7M2Q", "👏")).reactions.at(-1)?.emoji).toBe("👏");
  });

  it("has simulated players react over time, each once, with growing ids", async () => {
    const backend = setUp();
    await backend.createMatch(null);
    const seen = new Set<number>();
    let largest = 0;
    for (let poll = 0; poll < 15; poll++) {
      vi.advanceTimersByTime(2000);
      for (const reaction of onTheWire(await backend.matchView("K7M2Q")).reactions.filter((item) => item.id > largest)) {
        expect(seen.has(reaction.id)).toBe(false);
        seen.add(reaction.id);
        largest = Math.max(largest, reaction.id);
      }
    }
    expect(seen.size).toBeGreaterThan(3);
  });
});

describe("play again", () => {
  async function finishedMatch(backend: Backend): Promise<void> {
    await backend.createMatch("chan");
    await backend.startMatch("K7M2Q");
    vi.advanceTimersByTime(61_000);
    await backend.matchView("K7M2Q");
  }

  it("refuses while the match is still running", async () => {
    const backend = setUp();
    await backend.createMatch(null);
    await backend.startMatch("K7M2Q");
    expect((await rejection(backend.rematch("K7M2Q"))).code).toBe("MATCH_NOT_FINISHED");
  });

  it("makes you host of the follow-up, and the second press joins the same one", async () => {
    const backend = setUp();
    await finishedMatch(backend);
    const first = onTheWire(await backend.rematch("K7M2Q"));
    expect(first).toMatchObject({ status: "LOBBY", youAreHost: true });
    const second = onTheWire(await backend.rematch("K7M2Q"));
    expect(second.code).toBe(first.code);
    expect(onTheWire(await backend.matchView("K7M2Q")).rematch).toEqual({ code: first.code, hostName: "Márk" });
    expect(first.code).not.toBe("K7M2Q");
  });

  it("keeps the settings in the follow-up", async () => {
    const backend = setUp();
    await backend.createMatch(null);
    await backend.configureMatch("K7M2Q", 120, 4);
    await backend.startMatch("K7M2Q");
    vi.advanceTimersByTime(121_000);
    await backend.matchView("K7M2Q");
    expect(onTheWire(await backend.rematch("K7M2Q"))).toMatchObject({ timeLimitSeconds: 120, maxAttempts: 4 });
  });

  it("has you wait for a simulated host, who starts the follow-up a while after the results", async () => {
    const backend = setUp();
    await backend.joinMatch("ABCDE");
    vi.advanceTimersByTime(120_000);
    expect(onTheWire(await backend.matchView("ABCDE")).status).toBe("FINISHED");
    expect((await rejection(backend.rematch("ABCDE"))).code).toBe("WAITING_FOR_HOST");
    vi.advanceTimersByTime(11_000);
    const view = onTheWire(await backend.matchView("ABCDE"));
    expect(view.rematch).toMatchObject({ hostName: "Márton" });
    const joined = onTheWire(await backend.rematch("ABCDE"));
    expect(joined).toMatchObject({ code: view.rematch?.code, status: "LOBBY", role: "PLAYER", youAreHost: false });
  });
});

describe("host controls", () => {
  it("lets the host set the time limit and guesses, which the board and the clock follow", async () => {
    const backend = setUp();
    await backend.createMatch(null);
    expect(onTheWire(await backend.configureMatch("K7M2Q", 180, 3))).toMatchObject({ timeLimitSeconds: 180, maxAttempts: 3 });
    const started = onTheWire(await backend.startMatch("K7M2Q"));
    expect(started).toMatchObject({ status: "PLAYING", remainingMs: 180_000, you: { maxAttempts: 3, attemptsLeft: 3 } });
    expect((await rejection(backend.configureMatch("K7M2Q", 120, 4))).code).toBe("MATCH_STARTED");
  });

  it("refuses settings outside the choices", async () => {
    const backend = setUp();
    await backend.createMatch(null);
    for (const [seconds, guesses] of [[90, 6], [0, 6], [600, 2], [600, 11]] as const) {
      expect((await rejection(backend.configureMatch("K7M2Q", seconds, guesses))).code).toBe("INVALID_SETTINGS");
    }
  });

  it("lets the host kick a player from the lobby, who stays out", async () => {
    const backend = setUp();
    await backend.createMatch(null);
    vi.advanceTimersByTime(4000);
    const lobby = onTheWire(await backend.matchView("K7M2Q"));
    const zsofi = lobby.players.find((player) => player.name === "Zsófi");
    expect(zsofi).toBeDefined();
    const after = onTheWire(await backend.kickPlayer("K7M2Q", zsofi?.id ?? ""));
    expect(after.players.map((player) => player.name)).not.toContain("Zsófi");
    expect((await rejection(backend.kickPlayer("K7M2Q", "me"))).code).toBe("CANNOT_KICK_HOST");
    await backend.startMatch("K7M2Q");
    expect(onTheWire(await backend.matchView("K7M2Q")).players.map((player) => player.name)).not.toContain("Zsófi");
  });

  it("does not let a guest change a lobby somebody else hosts", async () => {
    const backend = setUp();
    await backend.joinMatch("ABCDE");
    expect((await rejection(backend.configureMatch("ABCDE", 120, 4))).code).toBe("NOT_HOST");
    expect((await rejection(backend.kickPlayer("ABCDE", "bot-1"))).code).toBe("NOT_HOST");
  });
});

describe("history", () => {
  it("pages the matches you played 20 at a time and opens each as a finished match", async () => {
    const backend = setUp();
    const first = await backend.matchHistory(null);
    expect(first.items).toHaveLength(20);
    expect(first.more).toBe(true);
    const second = await backend.matchHistory(first.items.at(-1)?.code ?? null);
    expect(second.items).toHaveLength(7);
    expect(second.more).toBe(false);
    const codes = [...first.items, ...second.items].map((item) => item.code);
    expect(new Set(codes).size).toBe(27);
    for (const item of first.items.slice(0, 5)) {
      const view = onTheWire(await backend.matchView(item.code));
      expect(view.status).toBe("FINISHED");
      expect(view.players.find((player) => player.you)?.attempts).toBe(item.attempts);
      expect(view.players).toHaveLength(item.players);
    }
  });

  it("adds a match you finish to the top of your history", async () => {
    const backend = setUp();
    await backend.createMatch(null);
    await backend.startMatch("K7M2Q");
    vi.advanceTimersByTime(61_000);
    await backend.matchView("K7M2Q");
    expect((await backend.matchHistory(null)).items[0]?.code).toBe("K7M2Q");
  });

  it("keeps today's puzzle out of the daily history until it is over", async () => {
    const backend = setUp();
    const before = await backend.dailyHistory(null);
    expect(before.items[0]?.puzzleNumber).toBe(47);
    expect(before.items).toHaveLength(20);
    expect(before.more).toBe(true);
    for (let guess = 0; guess < 6; guess++) await backend.submitAttempt(48, ["a", "b", "c", "d", "e"], null);
    const after = await backend.dailyHistory(null);
    expect(after.items[0]).toMatchObject({ puzzleNumber: 48, status: "LOST" });
    expect(after.items[0]?.answer.word).toBe("torna");
  });

  it("walks the whole daily history without repeating a day", async () => {
    const backend = setUp();
    let page = await backend.dailyHistory(null);
    const numbers = page.items.map((item) => item.puzzleNumber);
    while (page.more) {
      page = await backend.dailyHistory(numbers.at(-1) ?? null);
      numbers.push(...page.items.map((item) => item.puzzleNumber));
    }
    expect(new Set(numbers).size).toBe(numbers.length);
    expect(numbers.at(-1)).toBe(2);
  });
});
