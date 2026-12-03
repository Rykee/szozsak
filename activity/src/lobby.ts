import { button, el } from "./dom";
import { formatDuration, spectatorsLine } from "./match-logic";
import type { LobbyView } from "./match";

export type LobbyState = {
  /** The start request is in flight. */
  starting: boolean;
  /** A message under the button, such as why starting failed. */
  error: string;
  /** What the last invite said, such as that its link was copied. */
  note: string;
  onStart: () => void;
  /** Invites others: Discord's invite dialog or a link to share. Null where there is no way. */
  onInvite: (() => void) | null;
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
  const watching = spectatorsLine(view.spectators);
  if (watching !== "") lobby.append(el("p", "lobby-count", watching));

  const actions = el("div", "lobby-actions");
  if (state.onInvite !== null) actions.append(button("Meghívás", "primary secondary", state.onInvite));
  if (view.youAreHost) {
    const start = button(state.starting ? "Indítás…" : "Indítás", "primary", state.onStart);
    start.disabled = state.starting;
    actions.append(start);
  }
  if (actions.childElementCount > 0) lobby.append(actions);
  if (!view.youAreHost) lobby.append(el("p", "lobby-waiting", "Várakozás a házigazdára…"));
  if (state.note !== "") lobby.append(el("p", "lobby-note", state.note));
  const error = el("p", "form-error", state.error);
  error.setAttribute("role", "alert");
  lobby.append(error);
  return lobby;
}
