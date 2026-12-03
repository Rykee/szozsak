import type { Mark } from "./game";
import { el } from "./dom";
import type { Player } from "./match";

const MARK_CLASS: Record<Mark, string> = { GREEN: "mini-cell--green", YELLOW: "mini-cell--yellow", GREY: "mini-cell--grey" };

function miniGrid(player: Player, wordLength: number, maxAttempts: number): HTMLElement {
  const grid = el("div", "mini");
  grid.style.setProperty("--columns", String(wordLength));
  for (let row = 0; row < maxAttempts; row++) {
    const marks = player.marks[row];
    for (let column = 0; column < wordLength; column++) {
      const mark = marks?.[column];
      grid.append(el("span", mark === undefined ? "mini-cell" : `mini-cell ${MARK_CLASS[mark]}`));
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

/** The other players' progress as small grids of marks. Letters stay hidden until the match ends. */
export function renderOpponents(players: readonly Player[], wordLength: number, maxAttempts: number): HTMLElement {
  const strip = el("div", "opponents");
  for (const player of players) {
    if (player.you) continue;
    const card = el("div", `opponent opponent--${player.status.toLowerCase().replace("_", "-")}`);
    const name = el("div", "opponent-name");
    name.append(el("span", "opponent-label", player.name), el("span", "opponent-state", stateMark(player)));
    card.append(name, miniGrid(player, wordLength, maxAttempts));
    strip.append(card);
  }
  return strip;
}
