/**
 * The row being typed is a list of tiles. A tile holds one Hungarian letter, or a doubled multi-letter
 * letter (sz, sz written "ssz") that counts as two letters. Keys add single tiles, so "s" then "z" is
 * two tiles. Space looks only at the last two tiles: two letters that spell one letter merge (s, z
 * becomes sz), and two equal multi-letter tiles become a doubled tile (sz, sz becomes ssz). A key that
 * would overflow the row first merges the leftmost pair that spells one letter, and failing that, the
 * last tile and the new key.
 */
export type Tile = { readonly letter: string; readonly double: boolean };
export type Row = readonly Tile[];

export const MULTI_LETTERS: ReadonlySet<string> = new Set(["cs", "dz", "dzs", "gy", "ly", "ny", "sz", "ty", "zs"]);
export const SINGLE_LETTERS: ReadonlySet<string> = new Set(
  "a á b c d e é f g h i í j k l m n o ó ö ő p q r s t u ú ü ű v w x y z".split(" "),
);
const LOOKALIKES: Readonly<Record<string, string>> = { õ: "ő", ô: "ő", ũ: "ű", û: "ű" };

function single(letter: string): Tile {
  return { letter, double: false };
}

/** The letter a physical key types, or null for keys that are not Hungarian letters. */
export function letterFromKey(key: string): string | null {
  const lower = key.toLowerCase().normalize("NFC");
  const letter = LOOKALIKES[lower] ?? lower;
  return SINGLE_LETTERS.has(letter) ? letter : null;
}

/** The row's letters, a doubled tile counting as two. */
export function lettersOf(row: Row): string[] {
  return row.flatMap((tile) => (tile.double ? [tile.letter, tile.letter] : [tile.letter]));
}

export function letterCount(row: Row): number {
  return row.reduce((count, tile) => count + (tile.double ? 2 : 1), 0);
}

/** Joins the tiles at index and index + 1 when together they spell one letter: s, z gives sz. */
function joinAt(row: Row, index: number): Tile[] | null {
  const first = row[index];
  const second = row[index + 1];
  if (first === undefined || second === undefined || first.double || second.double) return null;
  const joined = first.letter + second.letter;
  if (!MULTI_LETTERS.has(joined)) return null;
  return [...row.slice(0, index), single(joined), ...row.slice(index + 2)];
}

/** Space: joins the last two tiles into one letter, or two equal multi-letter tiles into a doubled tile. */
export function collapseLast(row: Row): Tile[] {
  const joined = joinAt(row, row.length - 2);
  if (joined !== null) return joined;
  const first = row[row.length - 2];
  const second = row[row.length - 1];
  if (first !== undefined && second !== undefined && !first.double && !second.double && first.letter === second.letter && first.letter.length > 1) {
    return [...row.slice(0, -2), { letter: first.letter, double: true }];
  }
  return [...row];
}

/** Adds a letter, joining a pair to make room when the row is full. Null when there is no room. */
export function typeLetter(row: Row, letter: string, length: number): Tile[] | null {
  if (letterCount(row) < length) return [...row, single(letter)];
  for (let index = 0; index < row.length - 1; index++) {
    const joined = joinAt(row, index);
    if (joined !== null) return [...joined, single(letter)];
  }
  return joinAt([...row, single(letter)], row.length - 1);
}

/** Removes the last letter. A doubled tile loses one of its two letters. */
export function backspace(row: Row): Tile[] {
  const last = row[row.length - 1];
  if (last === undefined) return [];
  return last.double ? [...row.slice(0, -1), single(last.letter)] : row.slice(0, -1);
}
