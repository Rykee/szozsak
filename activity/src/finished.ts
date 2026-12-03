import { renderWord } from "./board";
import { button, el } from "./dom";
import { isWinner, rankingRows, resultHeadline } from "./match-logic";
import type { FinishedView } from "./match";

/** The results of a finished match: the answer and the ranking, with a way back to the home screen. */
export function renderFinished(view: FinishedView, onHome: () => void): HTMLElement {
  const root = el("div", "finished");
  const me = view.players.find((player) => player.you);
  root.append(el("h2", isWinner(view.players) ? "finished-title finished-title--won" : "finished-title", me === undefined ? "Vége a játéknak." : resultHeadline(me)));

  root.append(el("p", "finished-label", "A megfejtés"), renderWord(view.you.answer.letters));

  const table = el("div", "ranking");
  table.setAttribute("role", "table");
  const head = el("div", "ranking-row ranking-row--head");
  head.append(el("span", "", "#"), el("span", "", "Játékos"), el("span", "", "Tipp"), el("span", "", "Idő"));
  table.append(head);
  for (const row of rankingRows(view.players)) {
    const line = el("div", "ranking-row");
    line.classList.toggle("ranking-row--you", row.you);
    line.classList.toggle("ranking-row--unsolved", !row.solved);
    line.append(el("span", "ranking-place", row.place), el("span", "ranking-name", row.name), el("span", "", String(row.attempts)), el("span", "", row.time));
    table.append(line);
  }
  root.append(table, button("Vissza a főoldalra", "primary", onHome));
  return root;
}
