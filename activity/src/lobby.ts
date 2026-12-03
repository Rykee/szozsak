import { button, el } from "./dom";
import { formatDuration } from "./match-logic";
import type { LobbyView } from "./match";

export type LobbyState = {
  /** The start request is in flight. */
  starting: boolean;
  /** A message under the button, such as why starting failed. */
  error: string;
  onStart: () => void;
};

/** The waiting room: the code to share, who has joined, and the host's start button. */
export function renderLobby(view: LobbyView, state: LobbyState): HTMLElement {
  const lobby = el("div", "lobby");
  const code = el("div", "match-code", view.code);
  code.setAttribute("aria-label", `A játék kódja: ${view.code.split("").join(" ")}`);

  const players = el("ul", "players");
  for (const player of view.players) {
    const item = el("li", player.you ? "player player--you" : "player");
    item.append(el("span", "player-name", player.name));
    if (player.host) item.append(el("span", "badge", "házigazda"));
    if (player.you) item.append(el("span", "badge badge--you", "te"));
    players.append(item);
  }

  lobby.append(
    el("p", "lobby-hint", "Mondd el a kódot a többieknek"),
    code,
    el("p", "lobby-count", `Játékosok: ${view.players.length}/${view.maxPlayers} · Időkorlát: ${formatDuration(view.timeLimitSeconds * 1000)}`),
    players,
  );
  if (view.youAreHost) {
    const start = button(state.starting ? "Indítás…" : "Indítás", "primary", state.onStart);
    start.disabled = state.starting;
    lobby.append(start);
  } else {
    lobby.append(el("p", "lobby-waiting", "Várakozás a házigazdára…"));
  }
  const error = el("p", "form-error", state.error);
  error.setAttribute("role", "alert");
  lobby.append(error);
  return lobby;
}
