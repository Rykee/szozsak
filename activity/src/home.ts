import { ApiError } from "./api";
import { button, el } from "./dom";
import { CODE_LENGTH, isCompleteCode, normalizeCode } from "./match-logic";

/** Each action navigates away on success and throws on failure. */
export type HomeActions = {
  daily: () => Promise<void>;
  createMatch: () => Promise<void>;
  joinMatch: (code: string) => Promise<void>;
};

/** The first screen after login: the daily puzzle, a new match, or a code to join one. */
export function renderHome(root: HTMLElement, actions: HomeActions): void {
  const home = el("div", "home");
  const error = el("p", "form-error");
  error.setAttribute("role", "alert");

  const daily = button("Napi feladvány", "primary home-button", () => void run(actions.daily()));
  const create = button("Új többjátékos játék", "primary secondary home-button", () => void run(actions.createMatch()));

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

  const controls = [daily, create, code, join];
  code.addEventListener("input", () => {
    code.value = normalizeCode(code.value).slice(0, CODE_LENGTH);
    join.disabled = !isCompleteCode(code.value);
  });
  form.addEventListener("submit", (event) => {
    event.preventDefault();
    if (isCompleteCode(code.value)) void run(actions.joinMatch(code.value));
  });

  async function run(action: Promise<void>): Promise<void> {
    error.textContent = "";
    for (const control of controls) control.disabled = true;
    try {
      await action;
    } catch (failure) {
      error.textContent = failure instanceof ApiError ? failure.message : "Nem sikerült a kérés. Próbáld újra később.";
      for (const control of controls) control.disabled = false;
      join.disabled = !isCompleteCode(code.value);
    }
  }

  home.append(daily, create, el("p", "home-divider", "vagy csatlakozz egy játékhoz"), form, error);
  root.replaceChildren(home);
}
