import type { GameView, Mark } from "./game";

const MARK_CLASS: Record<Mark, string> = { GREEN: "tile--green", YELLOW: "tile--yellow", GREY: "tile--grey" };

export type BoardOptions = {
  /** The row being typed. */
  current: readonly string[];
  /** The index of a just-played row to flip over, or null. */
  revealRow: number | null;
  /** Whether the typed row shakes, after a refused key or guess. */
  shake: boolean;
};

function tile(letter: string | undefined, mark: Mark | undefined, revealIndex: number | null): HTMLElement {
  const element = document.createElement("div");
  element.className = "tile";
  if (letter !== undefined) {
    element.textContent = letter.toUpperCase();
    element.classList.add("tile--filled");
    if (letter.length > 1) element.classList.add(letter.length > 2 ? "tile--three" : "tile--two");
  }
  if (mark !== undefined) element.classList.add(MARK_CLASS[mark]);
  if (revealIndex !== null) {
    element.classList.add("tile--reveal");
    element.style.setProperty("--i", String(revealIndex));
  }
  return element;
}

/** The grid: played rows with their marks, then the row being typed, then empty rows. */
export function renderBoard(game: GameView, options: BoardOptions): HTMLElement {
  const board = document.createElement("div");
  board.className = "board";
  board.style.setProperty("--columns", String(game.wordLength));
  for (let row = 0; row < game.maxAttempts; row++) {
    const attempt = game.attempts[row];
    const typing = row === game.attempts.length && game.status === "IN_PROGRESS";
    const rowElement = document.createElement("div");
    rowElement.className = typing && options.shake ? "row row--shake" : "row";
    for (let column = 0; column < game.wordLength; column++) {
      const letter = attempt?.letters[column] ?? (typing ? options.current[column] : undefined);
      const revealIndex = row === options.revealRow ? column : null;
      rowElement.append(tile(letter, attempt?.marks[column], revealIndex));
    }
    board.append(rowElement);
  }
  return board;
}
