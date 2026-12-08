import { ApiError } from "./api";
import { button, el } from "./dom";

export type OpenInAppActions = {
  /** The link that opens the match in the Android app, or null where there is no app to open. */
  appLink: string | null;
  /** Joins the match here in the browser instead. Navigates away on success, throws on failure. */
  join: () => Promise<void>;
};

/**
 * An invite opened in a phone's browser, such as Messenger's own: the way into the match in the app, or here in
 * the browser. The browser joins only when asked, so the player does not end up in the match twice, once as
 * this browser's guest and once with their account in the app.
 */
export function renderOpenInApp(root: HTMLElement, code: string, actions: OpenInAppActions): void {
  const screen = el("div", "home");
  const error = el("p", "form-error");
  error.setAttribute("role", "alert");
  const shown = el("div", "match-code", code);
  shown.setAttribute("aria-label", `A játék kódja: ${code.split("").join(" ")}`);
  screen.append(el("p", "lobby-hint", "Meghívtak egy játékba"), shown);
  if (actions.appLink !== null) {
    const open = el("a", "primary home-button", "Megnyitás az alkalmazásban");
    open.href = actions.appLink;
    screen.append(open, el("p", "lobby-hint", "Ha nincs meg az alkalmazás, ez a gomb letölti."));
  }
  const browser = button("Folytatás a böngészőben", "primary secondary home-button", () => {
    browser.disabled = true;
    error.textContent = "";
    actions.join().catch((failure: unknown) => {
      browser.disabled = false;
      error.textContent = failure instanceof ApiError ? failure.message : "Nem sikerült csatlakozni. Próbáld újra.";
    });
  });
  screen.append(browser, error);
  root.replaceChildren(screen);
}
