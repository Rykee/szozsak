import type { Me } from "./account";
import { ApiError } from "./api";
import { button, el } from "./dom";
import type { OpenMatch } from "./match";
import { CODE_LENGTH, isCompleteCode, normalizeCode, openMatchLabel } from "./match-logic";
import { sleep } from "./signal";

/** Each action navigates away on success and throws on failure. */
export type HomeActions = {
  daily: () => Promise<void>;
  createMatch: () => Promise<void>;
  joinMatch: (code: string) => Promise<void>;
  history: () => void;
  leaderboard: () => void;
  /** The open matches of this Activity instance, or null where there is no instance to list. */
  openMatches: (() => Promise<OpenMatch[]>) | null;
  me: () => Promise<Me>;
  account: () => void;
};

export const OPEN_MATCHES_REFRESH_MS = 3000;

/**
 * The first screen after login: the daily puzzle, a new match, the matches already open in this channel,
 * or a code to join one. The channel's list refreshes until signal aborts.
 */
export function renderHome(root: HTMLElement, actions: HomeActions, signal: AbortSignal): void {
  const home = el("div", "home");
  const error = el("p", "form-error");
  error.setAttribute("role", "alert");
  let busy = false;

  const daily = button("Napi feladvány", "primary home-button", () => void run(actions.daily()));
  const create = button("Új többjátékos játék", "primary secondary home-button", () => void run(actions.createMatch()));
  const open = el("section", "open-matches");
  open.hidden = true;

  const code = el("input", "code-input");
  code.type = "text";
  code.placeholder = "KÓD";
  code.maxLength = CODE_LENGTH + 4;
  code.autocomplete = "off";
  code.spellcheck = false;
  code.setAttribute("autocapitalize", "characters");
  code.setAttribute("aria-label", "A játék kódja");
  const join = el("button", "primary");
  join.type = "submit";
  join.textContent = "Csatlakozás";
  join.disabled = true;
  const form = el("form", "join");
  form.append(code, join);
  const past = button("Korábbi játékok", "primary secondary home-link", actions.history);
  const ranks = button("Ranglista", "primary secondary home-link", actions.leaderboard);
  const links = el("div", "home-links");
  links.append(past, ranks);

  const controls = [daily, create, code, join, past, ranks];
  code.addEventListener("input", () => {
    code.value = normalizeCode(code.value).slice(0, CODE_LENGTH);
    join.disabled = !isCompleteCode(code.value);
  });
  form.addEventListener("submit", (event) => {
    event.preventDefault();
    if (isCompleteCode(code.value)) void run(actions.joinMatch(code.value));
  });

  function setBusy(next: boolean): void {
    busy = next;
    for (const control of controls) control.disabled = next;
    join.disabled = next || !isCompleteCode(code.value);
    for (const row of open.querySelectorAll("button")) row.disabled = next;
  }

  async function run(action: Promise<void>): Promise<void> {
    error.textContent = "";
    setBusy(true);
    try {
      await action;
    } catch (failure) {
      error.textContent = failure instanceof ApiError ? failure.message : "Nem sikerült a kérés. Próbáld újra később.";
      setBusy(false);
    }
  }

  function drawOpenMatches(matches: readonly OpenMatch[]): void {
    open.hidden = matches.length === 0;
    const list = el("ul", "open-list");
    for (const match of matches) {
      const label = openMatchLabel(match);
      const item = el("li", "open-match");
      const text = el("div", "open-text");
      text.append(el("span", "open-title", label.title), el("span", "open-detail", label.detail));
      const action = button(label.action, "primary open-action", () => void run(actions.joinMatch(match.code)));
      action.disabled = busy;
      item.append(text, action);
      list.append(item);
    }
    open.replaceChildren(el("h2", "open-heading", "Játékok ebben a csatornában"), list);
  }

  async function keepListed(load: () => Promise<OpenMatch[]>): Promise<void> {
    let shown = "";
    while (!signal.aborted) {
      try {
        const matches = await load();
        const key = JSON.stringify(matches);
        if (!signal.aborted && key !== shown) {
          shown = key;
          drawOpenMatches(matches);
        }
      } catch {
        // The list is a convenience. The next refresh tries again.
      }
      await sleep(OPEN_MATCHES_REFRESH_MS, signal);
    }
  }

  const who = el("p", "home-who");
  home.append(daily, create, open, el("p", "home-divider", "vagy csatlakozz egy játékhoz"), form, links, error, who);
  root.replaceChildren(home);
  actions.me().then(
    (me) => {
      if (signal.aborted) return;
      const link = button(me.guest ? "Bejelentkezés" : "Fiók", "link-button", actions.account);
      who.replaceChildren(document.createTextNode(me.guest ? "Vendégként játszol · " : `${me.name} · `), link);
    },
    () => undefined,
  );
  if (actions.openMatches !== null) void keepListed(actions.openMatches);
}
