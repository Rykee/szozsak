import { button, el } from "./dom";
import { spectatorsLine } from "./match-logic";
import type { LobbyView, Player } from "./match";

/** The time limits the host can pick, in minutes. */
export const TIME_LIMIT_MINUTES: readonly number[] = [1, 2, 3, 5, 10, 15, 20, 30];
/** The numbers of guesses the host can pick. */
export const ATTEMPT_CHOICES: readonly number[] = [3, 4, 5, 6, 7, 8, 9, 10];

export type LobbyState = {
  /** The start request is in flight. */
  starting: boolean;
  /** A message under the button, such as why starting failed. */
  error: string;
  /** What the last invite said, such as that its link was copied. */
  note: string;
  /** The player the host clicked to kick, waiting for the host to confirm. */
  kickPending: string | null;
  onStart: () => void;
  /** Invites others: Discord's invite dialog or a link to share. Null where there is no way. */
  onInvite: (() => void) | null;
  /** The host picked new settings. */
  onSettings: (timeLimitSeconds: number, maxAttempts: number) => void;
  /** The host clicked a player's kick button, confirmed it, or took it back (null). */
  onKickAsk: (playerId: string | null) => void;
  onKick: (playerId: string) => void;
};

/** "10 perc". The server only allows whole minutes. Only the preview's short matches need the seconds. */
export function minutesLabel(seconds: number): string {
  return seconds % 60 === 0 ? `${seconds / 60} perc` : `${seconds} mp`;
}

function picker(label: string, choices: readonly number[], current: number, text: (choice: number) => string, onPick: (choice: number) => void): HTMLElement {
  const field = el("label", "lobby-setting");
  const select = el("select", "lobby-select");
  // A value outside the list, which only another client could have set, still shows as it is.
  const values = choices.includes(current) ? choices : [...choices, current].sort((a, b) => a - b);
  for (const value of values) {
    const option = el("option", "", text(value));
    option.value = String(value);
    option.selected = value === current;
    select.append(option);
  }
  select.addEventListener("change", () => onPick(Number(select.value)));
  field.append(el("span", "lobby-setting-label", label), select);
  return field;
}

function renderSettings(view: LobbyView, state: LobbyState): HTMLElement {
  if (!view.youAreHost) {
    return el("p", "lobby-count", `Időkorlát: ${minutesLabel(view.timeLimitSeconds)} · Tippek: ${view.maxAttempts}`);
  }
  const settings = el("div", "lobby-settings");
  settings.append(
    picker("Időkorlát", TIME_LIMIT_MINUTES, Math.round(view.timeLimitSeconds / 60), (minutes) => `${minutes} perc`, (minutes) => state.onSettings(minutes * 60, view.maxAttempts)),
    picker("Tippek", ATTEMPT_CHOICES, view.maxAttempts, String, (attempts) => state.onSettings(view.timeLimitSeconds, attempts)),
  );
  return settings;
}

function renderPlayer(view: LobbyView, player: Player, state: LobbyState): HTMLElement {
  const item = el("li", player.you ? "player player--you" : "player");
  item.append(el("span", "player-name", player.name));
  if (player.host) item.append(el("span", "badge", "házigazda"));
  if (player.you) item.append(el("span", "badge badge--you", "te"));
  if (!view.youAreHost || player.host) return item;
  if (state.kickPending === player.id) {
    item.append(button("Kirúgod?", "kick kick--confirm", () => state.onKick(player.id)), button("Mégse", "kick", () => state.onKickAsk(null)));
  } else {
    const kick = button("✕", "kick", () => state.onKickAsk(player.id));
    kick.title = `${player.name} kirúgása`;
    kick.setAttribute("aria-label", `${player.name} kirúgása`);
    item.append(kick);
  }
  return item;
}

/** The waiting room: the code to share, the settings, who has joined, and the host's start and kick buttons. */
export function renderLobby(view: LobbyView, state: LobbyState): HTMLElement {
  const lobby = el("div", "lobby");
  const code = el("div", "match-code", view.code);
  code.setAttribute("aria-label", `A játék kódja: ${view.code.split("").join(" ")}`);

  const players = el("ul", "players");
  for (const player of view.players) players.append(renderPlayer(view, player, state));

  lobby.append(
    el("p", "lobby-hint", "Mondd el a kódot a többieknek"),
    code,
    renderSettings(view, state),
    el("p", "lobby-count", `Játékosok: ${view.players.length}/${view.maxPlayers}`),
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
