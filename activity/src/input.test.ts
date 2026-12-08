import { describe, expect, it } from "vitest";
import { backspace, collapseLast, letterCount, letterFromKey, lettersOf, type Row, type Tile, typeLetter } from "./input";

type Key = string | "SPACE" | "BACK";

/** Plays keys into an empty row: letters, "SPACE" for the space bar, "BACK" for backspace. */
function play(...keys: Key[]): Row | null {
  let row: Row | null = [];
  for (const key of keys) {
    if (row === null) return null;
    if (key === "SPACE") row = collapseLast(row);
    else if (key === "BACK") row = backspace(row);
    else row = typeLetter(row, key, 5);
  }
  return row;
}

function show(row: Row | null): string[] | null {
  return row === null ? null : row.map((tile: Tile) => (tile.double ? tile.letter[0] + tile.letter : tile.letter));
}

const typed = (word: string): Key[] => [...word];

describe("typing", () => {
  it("keeps keys as separate tiles while there is room", () => {
    expect(show(play(...typed("sz")))).toEqual(["s", "z"]);
  });

  it("merges the leftmost pair when a key would overflow", () => {
    expect(show(play(...typed("szárny")))).toEqual(["sz", "á", "r", "n", "y"]);
  });

  it("does not double on overflow: a s s z o n y is a, s, sz, o, ny", () => {
    expect(show(play(...typed("asszony")))).toEqual(["a", "s", "sz", "o", "ny"]);
  });

  it("merges the last tile with the key when nothing else can merge", () => {
    expect(show(play(...typed("torony")))).toEqual(["t", "o", "r", "o", "ny"]);
  });

  it("refuses a key when nothing can merge", () => {
    expect(play(...typed("tornak"))).toBeNull();
  });
});

describe("Space", () => {
  it("looks only at the last two tiles: s s z gives s, sz", () => {
    expect(show(play("s", "s", "z", "SPACE"))).toEqual(["s", "sz"]);
  });

  it("builds dzs in two presses", () => {
    expect(show(play("d", "z", "s", "SPACE"))).toEqual(["d", "zs"]);
    expect(show(play("d", "z", "s", "SPACE", "SPACE"))).toEqual(["dzs"]);
  });

  it("doubles two equal multi-letter tiles only on an explicit press", () => {
    const row = play("a", "s", "z", "SPACE", "s", "z", "SPACE");
    expect(show(row)).toEqual(["a", "sz", "sz"]);
    const doubled = row === null ? null : collapseLast(row);
    expect(show(doubled)).toEqual(["a", "ssz"]);
    expect(doubled === null ? null : lettersOf(doubled)).toEqual(["a", "sz", "sz"]);
    expect(doubled === null ? null : letterCount(doubled)).toBe(3);
  });

  it("leaves a row alone when the last two tiles are not one letter", () => {
    expect(show(play("t", "o", "SPACE"))).toEqual(["t", "o"]);
    expect(show(play("t", "SPACE"))).toEqual(["t"]);
  });
});

describe("other keys", () => {
  it("reads Hungarian letters from physical keys", () => {
    expect(letterFromKey("Ő")).toBe("ő");
    expect(letterFromKey("õ")).toBe("ő");
    expect(letterFromKey("Enter")).toBeNull();
    expect(letterFromKey("ä")).toBeNull();
  });

  it("backspace removes the last tile, and one letter of a doubled tile", () => {
    expect(show(play("a", "s", "z", "SPACE", "BACK"))).toEqual(["a"]);
    expect(show(play("s", "z", "SPACE", "s", "z", "SPACE", "SPACE", "BACK"))).toEqual(["sz"]);
  });

  it("a doubled tile counts as two letters toward the row", () => {
    const row = play("s", "z", "SPACE", "s", "z", "SPACE", "SPACE", "o", "n", "y", "SPACE");
    expect(show(row)).toEqual(["ssz", "o", "ny"]);
    expect(row === null ? null : typeLetter(row, "a", 5)).not.toBeNull();
    expect(row === null ? null : letterCount(row)).toBe(4);
  });

  it("a digraph key adds one tile", () => {
    expect(show(typeLetter([single("a")], "sz", 5))).toEqual(["a", "sz"]);
  });
});

function single(letter: string): Tile {
  return { letter, double: false };
}
