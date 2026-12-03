import type { Mark } from "./game";
import { el } from "./dom";
import type { Player } from "./match";
import { playerKeys } from "./match-logic";

const MARK_CLASS: Record<Mark, string> = { GREEN: "mini-cell--green", YELLOW: "mini-cell--yellow", GREY: "mini-cell--grey" };

/** Played rows in their colors, and the row being typed as filled cells without letters. */
function miniGrid(player: Player, wordLength: number, maxAttempts: number): HTMLElement {
  const grid = el("div", "mini");
  grid.style.setProperty("--columns", String(wordLength));
  for (let row = 0; row < maxAttempts; row++) {
    const marks = player.marks[row];
    const typing = row === player.marks.length && player.status === "IN_PROGRESS";
    for (let column = 0; column < wordLength; column++) {
      const mark = marks?.[column];
      const cell = mark !== undefined ? `mini-cell ${MARK_CLASS[mark]}` : typing && column < player.typed ? "mini-cell mini-cell--typed" : "mini-cell";
      grid.append(el("span", cell));
    }
  }
  return grid;
}

function stateMark(player: Player): string {
  switch (player.status) {
    case "WON":
      return "✓";
    case "LOST":
      return "✕";
    case "IN_PROGRESS":
      return "";
    default: {
      const _exhaustive: never = player.status;
      return _exhaustive;
    }
  }
}

export type OpponentsOptions = {
  players: readonly Player[];
  wordLength: number;
  maxAttempts: number;
  /** Opens a player's board by their key. Null while the viewer may not see boards, which makes the cards plain. */
  onFocus: ((key: string) => void) | null;
  /** The key of the player whose board is on show, if it is not the viewer's own. */
  focusedKey: string | null;
};

/**
 * The other players' progress as small grids of marks. The grids stay marks only, because a letter in a cell
 * this size cannot be read. Once the viewer sees all, a card opens that player's real board.
 */
export function renderOpponents(options: OpponentsOptions): HTMLElement {
  const strip = el("div", "opponents");
  const keys = playerKeys(options.players);
  options.players.forEach((player, index) => {
    if (player.you) return;
    const key = keys[index] ?? player.name;
    const opens = options.onFocus !== null && player.letters !== null;
    const card = el(opens ? "button" : "div", `opponent opponent--${player.status.toLowerCase().replace("_", "-")}`);
    const name = el("div", "opponent-name");
    name.append(el("span", "opponent-label", player.name), el("span", "opponent-state", stateMark(player)));
    card.append(name, miniGrid(player, options.wordLength, options.maxAttempts));
    if (card instanceof HTMLButtonElement && options.onFocus !== null) {
      const onFocus = options.onFocus;
      card.type = "button";
      card.classList.add("opponent--opens");
      card.classList.toggle("opponent--focused", key === options.focusedKey);
      card.setAttribute("aria-pressed", String(key === options.focusedKey));
      card.setAttribute("aria-label", `${player.name} táblája`);
      card.addEventListener("click", () => {
        onFocus(key);
        card.blur();
      });
    }
    strip.append(card);
  });
  return strip;
}
