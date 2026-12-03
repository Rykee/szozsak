import { describe, expect, it } from "vitest";
import { parseMatchView } from "./match";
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
  name: "Márk",
  you: true,
  host: true,
  status: "IN_PROGRESS",
  marks: [["GREEN", "GREY", "YELLOW", "GREY", "GREY"]],
  letters: [["a", "sz", "t", "a", "l"]],
  attempts: 1,
  solvedInMs: null,
  place: null,
};

const other = { ...me, name: "Zsófi", you: false, host: false, letters: null };

const lobby = {
  code: "K7M2Q",
  status: "LOBBY",
  youAreHost: true,
  maxPlayers: 10,
  timeLimitSeconds: 600,
  remainingMs: null,
  you: null,
  players: [{ ...me, marks: [], letters: [], attempts: 0 }],
};

const playing = { ...lobby, status: "PLAYING", remainingMs: 540000, you: board, players: [me, other] };

const answer = { word: "torna", letters: ["t", "o", "r", "n", "a"] };
const finished = {
  ...lobby,
  status: "FINISHED",
  remainingMs: 0,
  you: { ...board, status: "WON", attemptsLeft: 0, answer },
  players: [
    { ...me, status: "WON", solvedInMs: 83000, place: 1 },
    { ...other, status: "LOST", letters: [["a", "b", "c", "d", "e"]], place: null },
  ],
};

describe("parseMatchView", () => {
  it("reads a lobby, which has no board of your own", () => {
    const view = parseMatchView(lobby);
    expect(view.status).toBe("LOBBY");
    expect(view.you).toBeNull();
    expect(view.code).toBe("K7M2Q");
    expect(view.players).toHaveLength(1);
  });

  it("reads a running match with your board and the time left", () => {
    const view = parseMatchView(playing);
    if (view.status !== "PLAYING") throw new Error("expected PLAYING");
    expect(view.remainingMs).toBe(540000);
    expect(view.you.attempts).toHaveLength(1);
    expect(view.players[1]?.letters).toBeNull();
    expect(view.players[1]?.marks).toEqual([["GREEN", "GREY", "YELLOW", "GREY", "GREY"]]);
  });

  it("reads a finished match with places, times, letters and the answer", () => {
    const view = parseMatchView(finished);
    if (view.status !== "FINISHED") throw new Error("expected FINISHED");
    expect(view.you.answer.word).toBe("torna");
    expect(view.players.map((player) => player.place)).toEqual([1, null]);
    expect(view.players[0]?.solvedInMs).toBe(83000);
    expect(view.players[1]?.letters).toEqual([["a", "b", "c", "d", "e"]]);
  });

  it.each([
    ["an unknown status", { ...lobby, status: "PAUSED" }],
    ["a running match without a board", { ...playing, you: null }],
    ["a running match without the time left", { ...playing, remainingMs: null }],
    ["a finished match without the answer", { ...finished, you: { ...board, status: "WON" } }],
    ["a missing code", { ...lobby, code: undefined }],
    ["players that are not a list", { ...lobby, players: "nobody" }],
    ["an unknown mark", { ...playing, players: [{ ...me, marks: [["BLUE"]], letters: null }] }],
    ["letters that do not match the marks", { ...finished, players: [{ ...me, letters: [["a"]] }] }],
    ["a place that is not a number", { ...finished, players: [{ ...me, place: "first" }] }],
    ["a non-object", "nope"],
  ])("rejects %s", (_name, body) => {
    expect(() => parseMatchView(body)).toThrow(InvalidResponse);
  });
});
