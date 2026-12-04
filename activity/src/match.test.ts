import { describe, expect, it } from "vitest";
import { parseMatchView, parseOpenMatches } from "./match";
import { InvalidResponse } from "./parse";

const board = {
  wordLength: 5,
  maxAttempts: 6,
  status: "IN_PROGRESS",
  attemptsLeft: 5,
  attempts: [{ letters: ["a", "sz", "t", "a", "l"], marks: ["GREEN", "GREY", "YELLOW", "GREY", "GREY"] }],
  answer: null,
};

const me = {
  id: "1",
  name: "Márk",
  you: true,
  host: true,
  status: "IN_PROGRESS",
  marks: [["GREEN", "GREY", "YELLOW", "GREY", "GREY"]],
  letters: [["a", "sz", "t", "a", "l"]],
  attempts: 1,
  solvedInMs: null,
  place: null,
  typed: 0,
  draft: null,
};

const other = { ...me, id: "2", name: "Zsófi", you: false, host: false, letters: null };

const lobby = {
  code: "K7M2Q",
  status: "LOBBY",
  role: "PLAYER",
  youAreHost: true,
  maxPlayers: 10,
  timeLimitSeconds: 600,
  maxAttempts: 6,
  remainingMs: null,
  you: null,
  answer: null,
  spectators: [],
  reactions: [],
  rematch: null,
  players: [{ ...me, marks: [], letters: [], attempts: 0 }],
};

const playing = { ...lobby, status: "PLAYING", remainingMs: 540000, you: board, players: [me, other] };

const answer = { word: "torna", letters: ["t", "o", "r", "n", "a"] };
const finished = {
  ...lobby,
  status: "FINISHED",
  remainingMs: 0,
  you: { ...board, status: "WON", attemptsLeft: 0, answer },
  answer,
  players: [
    { ...me, status: "WON", solvedInMs: 83000, place: 1 },
    { ...other, status: "LOST", letters: [["a", "b", "c", "d", "e"]], place: null },
  ],
};

const spectating = {
  ...playing,
  role: "SPECTATOR",
  youAreHost: false,
  you: null,
  answer,
  spectators: [{ name: "Dani", you: true }],
  players: [{ ...me, you: false, host: true }, { ...other, letters: [["a", "b", "c", "d", "e"]] }],
};

describe("parseMatchView", () => {
  it("reads a lobby, which has no board of your own", () => {
    const view = parseMatchView(lobby);
    expect(view.status).toBe("LOBBY");
    expect(view.you).toBeNull();
    expect(view.role).toBe("PLAYER");
    expect(view.code).toBe("K7M2Q");
    expect(view.players).toHaveLength(1);
  });

  it("reads the row another player is typing, with or without its letters", () => {
    const view = parseMatchView({ ...playing, players: [me, { ...other, typed: 2, draft: null }] });
    expect(view.players[1]?.typed).toBe(2);
    expect(view.players[1]?.draft).toBeNull();
    const watched = parseMatchView({ ...spectating, players: [{ ...other, letters: [["a", "sz", "t", "a", "l"]], typed: 2, draft: ["t", "o"] }] });
    expect(watched.players[0]?.draft).toEqual(["t", "o"]);
  });

  it("reads a running match with your board and the time left", () => {
    const view = parseMatchView(playing);
    if (view.status !== "PLAYING" || view.role !== "PLAYER") throw new Error("expected a PLAYING player");
    expect(view.remainingMs).toBe(540000);
    expect(view.you.attempts).toHaveLength(1);
    expect(view.answer).toBeNull();
    expect(view.players[1]?.letters).toBeNull();
    expect(view.players[1]?.marks).toEqual([["GREEN", "GREY", "YELLOW", "GREY", "GREY"]]);
  });

  it("gives a player whose game is over the answer before the match ends", () => {
    const view = parseMatchView({ ...playing, answer, you: { ...board, status: "LOST", attemptsLeft: 0, answer } });
    expect(view.answer).toEqual(answer);
  });

  it("reads a finished match with places, times, letters and the answer", () => {
    const view = parseMatchView(finished);
    if (view.status !== "FINISHED" || view.role !== "PLAYER") throw new Error("expected a FINISHED player");
    expect(view.you.answer.word).toBe("torna");
    expect(view.answer.word).toBe("torna");
    expect(view.players.map((player) => player.place)).toEqual([1, null]);
    expect(view.players[0]?.solvedInMs).toBe(83000);
    expect(view.players[1]?.letters).toEqual([["a", "b", "c", "d", "e"]]);
  });

  it("reads a spectator, who has no board but sees the answer and every row", () => {
    const view = parseMatchView(spectating);
    if (view.status !== "PLAYING" || view.role !== "SPECTATOR") throw new Error("expected a PLAYING spectator");
    expect(view.you).toBeNull();
    expect(view.youAreHost).toBe(false);
    expect(view.answer?.word).toBe("torna");
    expect(view.spectators).toEqual([{ name: "Dani", you: true }]);
    expect(view.players[1]?.letters).toEqual([["a", "b", "c", "d", "e"]]);
  });

  it("reads a spectator of a finished match", () => {
    const view = parseMatchView({ ...spectating, status: "FINISHED" });
    expect(view.status).toBe("FINISHED");
    expect(view.role).toBe("SPECTATOR");
  });

  it("reads the reactions and the follow-up match", () => {
    const view = parseMatchView({
      ...finished,
      reactions: [{ id: 41, name: "Bob", emoji: "😂" }],
      rematch: { code: "R2D2X", hostName: "Zsófi" },
    });
    expect(view.reactions).toEqual([{ id: 41, name: "Bob", emoji: "😂" }]);
    expect(view.rematch).toEqual({ code: "R2D2X", hostName: "Zsófi" });
  });

  it.each([
    ["an unknown status", { ...lobby, status: "PAUSED" }],
    ["an unknown role", { ...playing, role: "ADMIN" }],
    ["a missing role", { ...playing, role: undefined }],
    ["a lobby for a spectator", { ...lobby, role: "SPECTATOR" }],
    ["a spectator with a board", { ...spectating, you: board }],
    ["a running match without a board", { ...playing, you: null }],
    ["a running match without the time left", { ...playing, remainingMs: null }],
    ["a finished match without the answer", { ...finished, you: { ...board, status: "WON" } }],
    ["a finished match without the top-level answer", { ...finished, answer: null }],
    ["a finished spectator view without the answer", { ...spectating, status: "FINISHED", answer: null }],
    ["a missing code", { ...lobby, code: undefined }],
    ["players that are not a list", { ...lobby, players: "nobody" }],
    ["spectators that are not a list", { ...lobby, spectators: "nobody" }],
    ["a spectator without a name", { ...lobby, spectators: [{ you: false }] }],
    ["missing reactions", { ...lobby, reactions: undefined }],
    ["a reaction with a text id", { ...lobby, reactions: [{ id: "41", name: "Bob", emoji: "😂" }] }],
    ["a reaction without an emoji", { ...lobby, reactions: [{ id: 41, name: "Bob" }] }],
    ["a rematch without a host", { ...finished, rematch: { code: "R2D2X" } }],
    ["a rematch that is not an object", { ...finished, rematch: "R2D2X" }],
    ["a malformed top-level answer", { ...playing, answer: { word: "torna" } }],
    ["an unknown mark", { ...playing, players: [{ ...me, marks: [["BLUE"]], letters: null }] }],
    ["letters that do not match the marks", { ...finished, players: [{ ...me, letters: [["a"]] }] }],
    ["a place that is not a number", { ...finished, players: [{ ...me, place: "first" }] }],
    ["a player without typed", { ...playing, players: [{ ...me, typed: undefined }] }],
    ["a draft longer than typed", { ...playing, players: [{ ...other, typed: 1, draft: ["t", "o"] }] }],
    ["a non-object", "nope"],
  ])("rejects %s", (_name, body) => {
    expect(() => parseMatchView(body)).toThrow(InvalidResponse);
  });
});

describe("parseOpenMatches", () => {
  it("reads the open matches of an instance", () => {
    expect(
      parseOpenMatches([
        { code: "K7M2Q", hostName: "Alíz", status: "LOBBY", players: 3 },
        { code: "ABCDE", hostName: "Gábor", status: "PLAYING", players: 4 },
      ]),
    ).toEqual([
      { code: "K7M2Q", hostName: "Alíz", status: "LOBBY", players: 3 },
      { code: "ABCDE", hostName: "Gábor", status: "PLAYING", players: 4 },
    ]);
  });

  it("reads an empty list", () => {
    expect(parseOpenMatches([])).toEqual([]);
  });

  it.each([
    ["a body that is not a list", { matches: [] }],
    ["a finished match", [{ code: "K7M2Q", hostName: "Alíz", status: "FINISHED", players: 3 }]],
    ["a missing host", [{ code: "K7M2Q", status: "LOBBY", players: 3 }]],
    ["a player count that is not a number", [{ code: "K7M2Q", hostName: "Alíz", status: "LOBBY", players: "3" }]],
    ["an item that is not an object", ["K7M2Q"]],
  ])("rejects %s", (_name, body) => {
    expect(() => parseOpenMatches(body)).toThrow(InvalidResponse);
  });
});
