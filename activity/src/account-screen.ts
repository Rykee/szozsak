import { EXTERNAL_LOGINS, type ExternalLogin, isApiError, LOGIN_NAMES, type Me, type Providers } from "./account";
import { ApiError, type Backend } from "./api";
import { button, el } from "./dom";
import type { AccountPlatform } from "./platform";

/** What the account screen needs: the signed-in backend, and how this place signs in. */
export type AccountServices = {
  backend: Backend;
  platform: AccountPlatform;
};

function messageOf(error: unknown, fallback: string): string {
  return error instanceof ApiError ? error.message : fallback;
}

function field(label: string, type: "text" | "password", autocomplete: string): { wrap: HTMLElement; input: HTMLInputElement } {
  const wrap = el("label", "account-field");
  const input = el("input", "account-input");
  input.type = type;
  input.setAttribute("autocomplete", autocomplete);
  input.spellcheck = false;
  input.setAttribute("autocapitalize", "none");
  wrap.append(el("span", "account-label", label), input);
  return { wrap, input };
}

/** A small form with an error line, which runs one request at a time. */
function form(className: string, fields: HTMLElement[], submitLabel: string, onSubmit: () => Promise<void>): HTMLFormElement {
  const element = el("form", `account-form ${className}`);
  const error = el("p", "form-error");
  error.setAttribute("role", "alert");
  const submit = el("button", "primary");
  submit.type = "submit";
  submit.textContent = submitLabel;
  element.append(...fields, submit, error);
  element.addEventListener("submit", (event) => {
    event.preventDefault();
    if (submit.disabled) return;
    submit.disabled = true;
    error.textContent = "";
    onSubmit().then(
      () => {
        submit.disabled = false;
      },
      (failure: unknown) => {
        submit.disabled = false;
        error.textContent = messageOf(failure, "Nem sikerült. Próbáld újra.");
      },
    );
  });
  return element;
}

/** The username and password forms: log in to an account, or add a username and password to this one. */
function passwordForms(me: Me, services: AccountServices): HTMLElement {
  const section = el("section", "account-section");
  const user = field("Felhasználónév", "text", "username");
  const password = field("Jelszó", "password", "current-password");
  const logIn = form("account-login", [user.wrap, password.wrap], "Bejelentkezés", async () => {
    services.platform.signedIn(await services.backend.logIn(user.input.value, password.input.value));
  });

  const newUser = field("Felhasználónév", "text", "username");
  const newPassword = field("Jelszó (legalább 8 karakter)", "password", "new-password");
  const again = field("Jelszó újra", "password", "new-password");
  const register = form("account-register", [newUser.wrap, newPassword.wrap, again.wrap], me.guest ? "Regisztráció" : "Hozzáadás", async () => {
    if (newPassword.input.value !== again.input.value) throw new ApiError(422, "PASSWORDS_DIFFER", "A két jelszó nem egyezik.");
    services.platform.signedIn(await services.backend.register(newUser.input.value, newPassword.input.value));
  });

  section.append(el("h3", "account-subheading", "Bejelentkezés felhasználónévvel"), logIn);
  section.append(
    el("h3", "account-subheading", me.guest ? "Új fiók" : "Felhasználónév és jelszó hozzáadása"),
    el("p", "account-note", me.guest ? "Az eddigi eredményeid megmaradnak." : "Így ezzel is be tudsz lépni, például a weboldalon."),
    register,
  );
  return section;
}

/** Buttons for the provider logins that are set up and not yet on this account. */
function providerButtons(me: Me, providers: Providers, services: AccountServices): HTMLElement | null {
  const missing = EXTERNAL_LOGINS.filter((login: ExternalLogin) => providers[login] !== null && !me.logins.includes(login));
  if (missing.length === 0) return null;
  const section = el("section", "account-section");
  section.append(el("h3", "account-subheading", me.guest ? "Bejelentkezés más fiókkal" : "Másik bejelentkezési mód hozzáadása"));
  const row = el("div", "account-providers");
  for (const login of missing) {
    row.append(button(LOGIN_NAMES[login], `primary secondary provider provider--${login.toLowerCase()}`, () => services.platform.startExternal(login)));
  }
  section.append(row);
  return section;
}

function renameForm(me: Me, services: AccountServices, onRenamed: (me: Me) => void): HTMLElement {
  const name = field("A neved a játékban", "text", "nickname");
  name.input.value = me.name;
  name.input.maxLength = 24;
  return form("account-rename", [name.wrap], "Mentés", async () => {
    onRenamed(await services.backend.rename(name.input.value));
  });
}

/** Deleting asks twice: the first press only shows what it will do. */
function deleteSection(services: AccountServices): HTMLElement {
  const section = el("section", "account-section account-danger");
  const error = el("p", "form-error");
  const ask = button("Fiók törlése", "primary secondary danger", () => {
    ask.hidden = true;
    confirm.hidden = false;
    warning.hidden = false;
  });
  const warning = el("p", "account-note", "A fiókod, a bejelentkezéseid és a napi játékaid véglegesen törlődnek. A többjátékos meccsekben „Törölt játékos” néven maradsz. Ez nem vonható vissza.");
  warning.hidden = true;
  const confirm = button("Igen, véglegesen törlöm", "primary danger", () => {
    confirm.disabled = true;
    services.backend.deleteAccount().then(
      () => services.platform.signOut?.(),
      (failure: unknown) => {
        confirm.disabled = false;
        error.textContent = messageOf(failure, "Nem sikerült törölni. Próbáld újra.");
      },
    );
  });
  confirm.hidden = true;
  section.append(ask, warning, confirm, error);
  return section;
}

function loginsLine(me: Me): string {
  if (me.guest) return "Vendégként játszol. Ha bejelentkezel vagy regisztrálsz, megmaradnak az eredményeid, és más eszközön is folytathatod.";
  const names = me.logins.map((login) => (login === "PASSWORD" && me.username !== null ? `${LOGIN_NAMES.PASSWORD} (${me.username})` : LOGIN_NAMES[login]));
  return `Bejelentkezve: ${names.join(", ")}`;
}

/** The account screen: who you are, your name, the ways in, signing out and deleting the account. */
export function startAccount(root: HTMLElement, services: AccountServices, notice: string | null, signal: AbortSignal): void {
  const screen = el("div", "account");
  screen.append(el("h2", "history-heading", "Fiók"));
  if (notice !== null) screen.append(el("p", "account-notice", notice));
  const body = el("div", "account-body");
  body.append(el("p", "history-note", "Betöltés…"));
  screen.append(body);
  root.replaceChildren(screen);

  function draw(me: Me, providers: Providers): void {
    const parts: HTMLElement[] = [el("p", "account-status", loginsLine(me)), renameForm(me, services, (renamed) => draw(renamed, providers))];
    const external = providerButtons(me, providers, services);
    if (external !== null) parts.push(external);
    if (!me.logins.includes("PASSWORD")) parts.push(passwordForms(me, services));
    const { signOut, androidApp } = services.platform;
    if (signOut !== null && !me.guest) parts.push(button("Kijelentkezés", "primary secondary", signOut));
    if (androidApp !== null) {
      const link = el("a", "account-android", "Szózsák Android alkalmazás letöltése");
      link.href = androidApp;
      parts.push(link);
    }
    if (signOut !== null) parts.push(deleteSection(services));
    const legal = el("p", "links account-legal");
    legal.innerHTML = `<a href="/api/legal/terms" target="_blank" rel="noopener">Felhasználási feltételek</a> · <a href="/api/legal/privacy" target="_blank" rel="noopener">Adatkezelési tájékoztató</a>`;
    parts.push(legal);
    body.replaceChildren(...parts);
  }

  Promise.all([services.backend.me(), services.platform.providers()]).then(
    ([me, providers]) => {
      if (!signal.aborted) draw(me, providers);
    },
    (failure: unknown) => {
      if (signal.aborted) return;
      body.replaceChildren(el("p", "form-error", isApiError(failure, "HTTP_401") ? "Nem vagy bejelentkezve." : messageOf(failure, "Nem sikerült betölteni a fiókot.")));
    },
  );
}
