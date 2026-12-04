import { renderWord } from "./board";
import { button, el } from "./dom";
import { type BackLink, renderFocusedBoard } from "./focus-view";
import type { FinishedView } from "./match";
import { type Focus, isWinner, OVERVIEW, rankingRows, resultHeadline, shownBoard, spectatorsLine, winnersLine } from "./match-logic";

/**
 * Playing again with the same people. The host starts the follow-up. Anyone else who asks waits for the
 * host and joins once the follow-up exists.
 */
export type RematchActions = {
  /** A request is in flight. */
  busy: boolean;
  /** You asked to play again and the host has not started the follow-up yet. */
  waiting: boolean;
  /** Why the last request failed, or an empty string. */
  error: string;
  create: () => void;
  join: (code: string) => void;
};

export type ResultsActions = {
  /** Opens a player's board (or, with OVERVIEW, the ranking). */
  focus: (focus: Focus) => void;
  /** The way out of the results, such as back to the home screen. */
  leave: BackLink;
  /** Null for a match that is only being looked back on. */
  rematch: RematchActions | null;
};

function renderRematch(view: FinishedView, rematch: RematchActions): HTMLElement {
  const panel = el("div", "rematch");
  const offer = view.rematch;
  if (offer === null && rematch.waiting) {
    panel.append(el("p", "rematch-offer", "Várakozás a házigazdára…"));
  } else if (offer === null) {
    const again = button(rematch.busy ? "Új kör…" : "Új kör", "primary", rematch.create);
    again.disabled = rematch.busy;
    panel.append(again);
  } else {
    const join = button(rematch.busy ? "Csatlakozás…" : "Csatlakozás", "primary", () => rematch.join(offer.code));
    join.disabled = rematch.busy;
    panel.append(el("p", "rematch-offer", `${offer.hostName} új kört indított`), join);
  }
  const error = el("p", "form-error", rematch.error);
  error.setAttribute("role", "alert");
  panel.append(error);
  return panel;
}

function headline(view: FinishedView): string {
  const me = view.players.find((player) => player.you);
  return me === undefined ? winnersLine(view.players) : resultHeadline(me);
}

function renderRanking(view: FinishedView, actions: ResultsActions): HTMLElement {
  const root = el("div", "finished");
  root.append(el("h2", isWinner(view.players) ? "finished-title finished-title--won" : "finished-title", headline(view)));
  root.append(el("p", "finished-label", "A megfejtés"), renderWord(view.answer.letters));

  const table = el("div", "ranking");
  table.setAttribute("role", "table");
  const head = el("div", "ranking-row ranking-row--head");
  head.append(el("span", "", "#"), el("span", "", "Játékos"), el("span", "", "Tipp"), el("span", "", "Idő"));
  table.append(head);
  for (const row of rankingRows(view.players)) {
    const key = row.key;
    const line = key === null ? el("div", "ranking-row") : button("", "ranking-row ranking-row--opens", () => actions.focus({ kind: "player", key }));
    line.classList.toggle("ranking-row--you", row.you);
    line.classList.toggle("ranking-row--unsolved", !row.solved);
    line.append(el("span", "ranking-place", row.place), el("span", "ranking-name", row.name), el("span", "", String(row.attempts)), el("span", "", row.time));
    table.append(line);
  }
  root.append(table);
  if (rankingRows(view.players).some((row) => row.key !== null)) root.append(el("p", "finished-hint", "Kattints egy játékosra a táblája megtekintéséhez."));
  const watching = spectatorsLine(view.spectators);
  if (watching !== "") root.append(el("p", "finished-spectators", watching));
  if (actions.rematch !== null) root.append(renderRematch(view, actions.rematch));
  root.append(button(actions.leave.label, actions.rematch === null ? "primary" : "primary secondary", actions.leave.onClick));
  return root;
}

/**
 * The results of a finished match: the ranking with the answer, or one player's whole board when the viewer
 * has opened it. The way back is to the ranking from a board, and out of the results from the ranking.
 */
export function renderResults(view: FinishedView, focus: Focus, actions: ResultsActions): HTMLElement {
  const shown = shownBoard(view, focus);
  if (shown.kind !== "player") return renderRanking(view, actions);
  const root = el("div", "finished finished--board");
  root.append(renderFocusedBoard(shown.player, shown.board, { label: "↩ Eredmények", onClick: () => actions.focus(OVERVIEW) }));
  return root;
}

/**
 * Shows the results of a match that is over for good, such as one opened from the history: no polling, no
 * fireworks, no reactions. The focused board is the screen's one piece of state.
 */
export function startArchive(root: HTMLElement, view: FinishedView, leave: BackLink): void {
  let focus: Focus = OVERVIEW;
  function draw(): void {
    root.replaceChildren(
      renderResults(view, focus, {
        focus: (next) => {
          focus = next;
          draw();
        },
        leave,
        rematch: null,
      }),
    );
  }
  draw();
}
