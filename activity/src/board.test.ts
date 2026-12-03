import { describe, expect, it } from "vitest";
import { playedCells } from "./board";

describe("playedCells", () => {
  it("shows a doubled digraph as one tile with both marks", () => {
    expect(playedCells(["a", "sz", "sz", "o", "ny"], ["GREEN", "GREEN", "YELLOW", "GREY", "GREEN"])).toEqual([
      { kind: "single", letter: "a", mark: "GREEN", column: 0 },
      { kind: "double", letter: "sz", marks: ["GREEN", "YELLOW"], column: 1 },
      { kind: "single", letter: "o", mark: "GREY", column: 3 },
      { kind: "single", letter: "ny", mark: "GREEN", column: 4 },
    ]);
  });

  it("leaves doubled single letters and different digraphs apart", () => {
    const cells = playedCells(["k", "e", "t", "t", "ő"], ["GREY", "GREY", "GREY", "GREY", "GREY"]);
    expect(cells.map((cell) => cell.kind)).toEqual(["single", "single", "single", "single", "single"]);
    expect(playedCells(["sz", "zs", "a", "b", "c"], ["GREY", "GREY", "GREY", "GREY", "GREY"]).every((cell) => cell.kind === "single")).toBe(true);
  });

  it("pairs from the left when three are in a row", () => {
    const cells = playedCells(["sz", "sz", "sz", "a", "b"], ["GREY", "GREY", "GREY", "GREY", "GREY"]);
    expect(cells.map((cell) => cell.kind)).toEqual(["double", "single", "single", "single"]);
  });
});
