import type { GameView, Mark } from "./game";

const MARK_CLASS: Record<Mark, string> = { GREEN: "tile--green", YELLOW: "tile--yellow", GREY: "tile--grey" };

function tile(letter: string | undefined, mark: Mark | undefined): HTMLElement {
  const element = document.createElement("div");
  element.className = "tile";
  if (letter !== undefined) {
    element.textContent = letter.toUpperCase();
    element.classList.add("tile--filled");
    if (letter.length > 1) element.classList.add(letter.length > 2 ? "tile--three" : "tile--two");
  }
  if (mark !== undefined) element.classList.add(MARK_CLASS[mark]);
  return element;
}

/** The grid: one row per allowed attempt, played rows filled with their letters and marks. */
export function renderBoard(game: GameView): HTMLElement {
  const board = document.createElement("div");
  board.className = "board";
  board.style.setProperty("--columns", String(game.wordLength));
  for (let row = 0; row < game.maxAttempts; row++) {
    const attempt = game.attempts[row];
    const rowElement = document.createElement("div");
    rowElement.className = "row";
    for (let column = 0; column < game.wordLength; column++) {
      rowElement.append(tile(attempt?.letters[column], attempt?.marks[column]));
    }
    board.append(rowElement);
  }
  return board;
}
