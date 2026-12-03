import { renderBoard } from "./board";
import { button, el } from "./dom";
import type { Board } from "./game";
import type { Player } from "./match";
import { boardCaption, boardTitle } from "./match-logic";

export type BackLink = { label: string; onClick: () => void };

/**
 * Another player's real board, read only: who it is, a way back when there is one, the grid with letters and
 * colors, and how that game went. The bar has the height of the message slot above your own board.
 */
export function renderFocusedBoard(player: Player, board: Board, back: BackLink | null): HTMLElement {
  const view = el("div", "focus-view");
  const bar = el("div", "focus-bar");
  bar.append(el("span", "focus-title", boardTitle(player)));
  if (back !== null) bar.append(button(back.label, "focus-back", back.onClick));
  const current = (player.draft ?? []).map((letter) => ({ letter, double: false }));
  view.append(bar, renderBoard(board, { current, revealRow: null, shake: false }), el("p", "status", boardCaption(player)));
  return view;
}
