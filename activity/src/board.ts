import type { Board, Mark } from "./game";
import { letterCount, type Row } from "./input";

const MARK_CLASS: Record<Mark, string> = { GREEN: "tile--green", YELLOW: "tile--yellow", GREY: "tile--grey" };
const MARK_COLOR: Record<Mark, string> = { GREEN: "var(--green)", YELLOW: "var(--yellow)", GREY: "var(--grey)" };

export type BoardOptions = {
  /** The row being typed. */
  current: Row;
  /** The index of a just-played row to flip over, or null. */
  revealRow: number | null;
  /** Whether the typed row shakes, after a refused key or guess. */
  shake: boolean;
};

/** One tile of a played row: a letter, or a doubled digraph such as sz, sz shown as one "ssz" tile. */
export type Cell =
  | { kind: "single"; letter: string; mark: Mark; column: number }
  | { kind: "double"; letter: string; marks: [Mark, Mark]; column: number };

/** Groups a played row so that two equal multi-letter letters side by side share one tile. */
export function playedCells(letters: readonly string[], marks: readonly Mark[]): Cell[] {
  const cells: Cell[] = [];
  for (let column = 0; column < letters.length; column++) {
    const letter = letters[column];
    const mark = marks[column];
    if (letter === undefined || mark === undefined) continue;
    const nextMark = marks[column + 1];
    if (letter.length > 1 && letters[column + 1] === letter && nextMark !== undefined) {
      cells.push({ kind: "double", letter, marks: [mark, nextMark], column });
      column++;
    } else {
      cells.push({ kind: "single", letter, mark, column });
    }
  }
  return cells;
}

function tile(text: string | undefined, revealIndex: number | null): HTMLElement {
  const element = document.createElement("div");
  element.className = "tile";
  if (text !== undefined) {
    element.textContent = text.toUpperCase();
    element.classList.add("tile--filled");
    if (text.length > 1) element.classList.add(text.length > 2 ? "tile--three" : "tile--two");
  }
  if (revealIndex !== null) {
    element.classList.add("tile--reveal");
    element.style.setProperty("--i", String(revealIndex));
  }
  return element;
}

function doubleTile(letter: string, revealIndex: number | null): HTMLElement {
  const element = tile(letter[0] + letter, revealIndex);
  element.classList.add("tile--double");
  const count = document.createElement("span");
  count.className = "tile-count";
  count.textContent = "2";
  element.append(count);
  return element;
}

function playedTile(cell: Cell, reveal: boolean): HTMLElement {
  const revealIndex = reveal ? cell.column : null;
  if (cell.kind === "single") {
    const element = tile(cell.letter, revealIndex);
    element.classList.add(MARK_CLASS[cell.mark]);
    return element;
  }
  const [first, second] = cell.marks;
  const element = doubleTile(cell.letter, revealIndex);
  if (first === second) {
    element.classList.add(MARK_CLASS[first]);
  } else {
    element.classList.add("tile--split");
    element.style.setProperty("--mark-a", MARK_COLOR[first]);
    element.style.setProperty("--mark-b", MARK_COLOR[second]);
  }
  return element;
}

/** The grid: played rows with their marks, then the row being typed, then empty rows. */
export function renderBoard(game: Board, options: BoardOptions): HTMLElement {
  const board = document.createElement("div");
  board.className = "board";
  board.style.setProperty("--columns", String(game.wordLength));
  for (let row = 0; row < game.maxAttempts; row++) {
    const attempt = game.attempts[row];
    const typing = row === game.attempts.length && game.status === "IN_PROGRESS";
    const rowElement = document.createElement("div");
    rowElement.className = typing && options.shake ? "row row--shake" : "row";
    if (attempt !== undefined) {
      for (const cell of playedCells(attempt.letters, attempt.marks)) {
        rowElement.append(playedTile(cell, row === options.revealRow));
      }
    } else {
      const current = typing ? options.current : [];
      for (const typed of current) {
        rowElement.append(typed.double ? doubleTile(typed.letter, null) : tile(typed.letter, null));
      }
      for (let column = letterCount(current); column < game.wordLength; column++) {
        rowElement.append(tile(undefined, null));
      }
    }
    board.append(rowElement);
  }
  return board;
}

/** A solved word on one row of green tiles, for showing the answer. */
export function renderWord(letters: readonly string[]): HTMLElement {
  const word = document.createElement("div");
  word.className = "board board--word";
  word.style.setProperty("--columns", String(letters.length));
  const rowElement = document.createElement("div");
  rowElement.className = "row";
  for (const letter of letters) {
    const element = tile(letter, null);
    element.classList.add("tile--green");
    rowElement.append(element);
  }
  word.append(rowElement);
  return word;
}
