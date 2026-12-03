import { describe, expect, it } from "vitest";
import { parseBoard, parseGameView } from "./game";
import { InvalidResponse } from "./parse";
import { isInsideDiscord } from "./discord";

const inProgress = {
  puzzleNumber: 3,
  wordLength: 5,
  maxAttempts: 6,
  status: "IN_PROGRESS",
  attemptsLeft: 5,
  attempts: [{ letters: ["a", "sz", "sz", "o", "ny"], marks: ["YELLOW", "GREY", "GREY", "YELLOW", "GREY"] }],
  answer: null,
};

describe("parseGameView", () => {
  it("accepts the backend's game state", () => {
    expect(parseGameView(inProgress)).toEqual(inProgress);
  });

  it("accepts a finished game with its answer", () => {
    const won = { ...inProgress, status: "WON", attemptsLeft: 0, answer: { word: "torna", letters: ["t", "o", "r", "n", "a"] } };
    expect(parseGameView(won).answer?.word).toBe("torna");
  });

  it.each([
    ["a missing field", { ...inProgress, attemptsLeft: undefined }],
    ["an unknown status", { ...inProgress, status: "PAUSED" }],
    ["an unknown mark", { ...inProgress, attempts: [{ letters: ["a"], marks: ["BLUE"] }] }],
    ["marks that do not match the letters", { ...inProgress, attempts: [{ letters: ["a", "b"], marks: ["GREEN"] }] }],
    ["a non-object", "nope"],
  ])("rejects %s", (_name, body) => {
    expect(() => parseGameView(body)).toThrow(InvalidResponse);
  });
});

describe("parseBoard", () => {
  const { puzzleNumber: _number, ...board } = inProgress;

  it("reads the fields a daily game and a match share", () => {
    expect(parseBoard(board)).toEqual(board);
  });

  it("needs a puzzle number only for the daily game", () => {
    expect(() => parseGameView(board)).toThrow(InvalidResponse);
  });

  it("rejects an answer without letters", () => {
    expect(() => parseBoard({ ...board, answer: { word: "torna" } })).toThrow(InvalidResponse);
  });
});

describe("isInsideDiscord", () => {
  it("needs the frame_id that Discord adds", () => {
    expect(isInsideDiscord("?frame_id=abc&instance_id=i&platform=desktop")).toBe(true);
    expect(isInsideDiscord("")).toBe(false);
  });
});
