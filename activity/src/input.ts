/**
 * The row being typed is a list of Hungarian letters, one per tile. Keys add single tiles, so "s" then
 * "z" is two tiles. A pair merges into one letter when the player presses Up, or when a keypress
 * would overflow the row: then the leftmost pair that spells a letter merges, and failing that, the
 * last tile and the new key. Merging doubles a preceding first letter, as Hungarian spelling does:
 * s, s, z becomes sz, sz.
 */
export type Row = readonly string[];

export const MULTI_LETTERS: ReadonlySet<string> = new Set(["cs", "dz", "dzs", "gy", "ly", "ny", "sz", "ty", "zs"]);
export const SINGLE_LETTERS: ReadonlySet<string> = new Set(
  "a á b c d e é f g h i í j k l m n o ó ö ő p q r s t u ú ü ű v w x y z".split(" "),
);
const LOOKALIKES: Readonly<Record<string, string>> = { õ: "ő", ô: "ő", ũ: "ű", û: "ű" };

/** The letter a physical key types, or null for keys that are not Hungarian letters. */
export function letterFromKey(key: string): string | null {
  const lower = key.toLowerCase().normalize("NFC");
  const letter = LOOKALIKES[lower] ?? lower;
  return SINGLE_LETTERS.has(letter) ? letter : null;
}

function mergeAt(row: Row, index: number): string[] | null {
  const first = row[index];
  const second = row[index + 1];
  if (first === undefined || second === undefined) return null;
  const merged = first + second;
  if (!MULTI_LETTERS.has(merged)) return null;
  const next = [...row.slice(0, index), merged, ...row.slice(index + 2)];
  if (index > 0 && next[index - 1] === merged[0]) next[index - 1] = merged;
  return next;
}

/** Up: merges the last two tiles if they spell one letter. */
export function collapseLast(row: Row): string[] {
  return mergeAt(row, row.length - 2) ?? [...row];
}

/** Adds a letter, merging to make room when the row is full. Null when there is no room. */
export function typeLetter(row: Row, letter: string, length: number): string[] | null {
  if (row.length < length) return [...row, letter];
  for (let index = 0; index < row.length - 1; index++) {
    const merged = mergeAt(row, index);
    if (merged !== null) return [...merged, letter];
  }
  return mergeAt([...row, letter], row.length - 1);
}

export function backspace(row: Row): string[] {
  return row.slice(0, -1);
}
