import { describe, expect, it } from "vitest";
import { backspace, collapseLast, letterFromKey, type Row, typeLetter } from "./input";

function typeAll(keys: string): Row | null {
  let row: Row | null = [];
  for (const key of keys) {
    if (row === null) return null;
    row = typeLetter(row, key, 5);
  }
  return row;
}

describe("typeLetter", () => {
  it("keeps keys as separate tiles while there is room", () => {
    expect(typeAll("sz")).toEqual(["s", "z"]);
  });

  it("merges the leftmost pair when the sixth key would overflow", () => {
    expect(typeAll("szárny")).toEqual(["sz", "á", "r", "n", "y"]);
  });

  it("types doubled digraphs as two letters", () => {
    expect(typeAll("asszony")).toEqual(["a", "sz", "sz", "o", "ny"]);
    expect(typeAll("hosszú")).toEqual(["h", "o", "sz", "sz", "ú"]);
    expect(typeAll("eddzük")).toEqual(["e", "dz", "dz", "ü", "k"]);
  });

  it("merges the last tile with the new key when nothing else can merge", () => {
    expect(typeAll("torony")).toEqual(["t", "o", "r", "o", "ny"]);
  });

  it("refuses a key when nothing can merge", () => {
    expect(typeAll("tornak")).toBeNull();
  });

  it("adds a digraph key as one tile", () => {
    expect(typeLetter(["a"], "sz", 5)).toEqual(["a", "sz"]);
  });
});

describe("collapseLast", () => {
  it("merges the last two tiles into one letter", () => {
    expect(collapseLast(["a", "s", "z"])).toEqual(["a", "sz"]);
  });

  it("builds dzs in two presses", () => {
    expect(collapseLast(["d", "z", "s"])).toEqual(["d", "zs"]);
    expect(collapseLast(["d", "zs"])).toEqual(["dzs"]);
  });

  it("doubles a preceding first letter", () => {
    expect(collapseLast(["a", "s", "s", "z"])).toEqual(["a", "sz", "sz"]);
    expect(collapseLast(["m", "e", "g", "g", "y"])).toEqual(["m", "e", "gy", "gy"]);
  });

  it("leaves a row alone when the last two tiles are not one letter", () => {
    expect(collapseLast(["t", "o"])).toEqual(["t", "o"]);
    expect(collapseLast(["t"])).toEqual(["t"]);
  });
});

describe("keys", () => {
  it("reads Hungarian letters from physical keys", () => {
    expect(letterFromKey("Ő")).toBe("ő");
    expect(letterFromKey("õ")).toBe("ő");
    expect(letterFromKey("Enter")).toBeNull();
    expect(letterFromKey("ä")).toBeNull();
  });

  it("backspace removes the last tile, digraph included", () => {
    expect(backspace(["a", "sz"])).toEqual(["a"]);
  });
});
