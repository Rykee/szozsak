import { isMuted, setMuted } from "./sound";

const CHART = `<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path fill="currentColor" d="M4 20h4V10H4v10zm6 0h4V4h-4v16zm6 0h4v-7h-4v7z"/></svg>`;
const HOME = `<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path fill="currentColor" d="M12 3 2 12h3v8h5v-6h4v6h5v-8h3L12 3z"/></svg>`;
const INVITE = `<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path fill="currentColor" d="M15 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm-9-2V7H4v3H1v2h3v3h2v-3h3v-2H6zm9 4c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z"/></svg>`;
const PERSON = `<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path fill="currentColor" d="M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z"/></svg>`;
const SPEAKER =`<path fill="currentColor" d="M4 9v6h4l5 4V5L8 9H4z"/>`;
const HELP = `<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path fill="currentColor" d="M11 18h2v-2h-2v2zm1-16C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8zm0-14c-2.21 0-4 1.79-4 4h2c0-1.1.9-2 2-2s2 .9 2 2c0 2-3 1.75-3 5h2c0-2.25 3-2.5 3-5 0-2.21-1.79-4-4-4z"/></svg>`;
const SOUND_ON = `<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true">${SPEAKER}<path fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" d="M16 9a4 4 0 0 1 0 6M18.5 6.5a7.5 7.5 0 0 1 0 11"/></svg>`;
const SOUND_OFF = `<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true">${SPEAKER}<path fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" d="M16 9l5 6M21 9l-5 6"/></svg>`;

export type Header = {
  element: HTMLElement;
  /** The buttons on the right. */
  actions: HTMLElement;
  /** Next to the title: the match countdown. Empty, and so hidden, until something sets its text. */
  clock: HTMLElement;
};

export type HeaderOptions = {
  /** Shown as "#3" next to the title. */
  puzzleNumber?: number;
  /** Adds a button on the left that goes back to the home screen. */
  onHome?: () => void;
};

/** The page header: icon, title, and optional puzzle number, with a slot for buttons on the right. */
export function renderHeader(options: HeaderOptions = {}): Header {
  const element = document.createElement("header");
  const brand = document.createElement("div");
  brand.className = "brand";
  brand.innerHTML = `<img class="logo" src="/icon-192.png" alt="" width="44" height="44"><h1>Szózsák</h1>`;
  if (options.puzzleNumber !== undefined) {
    const number = document.createElement("span");
    number.className = "puzzle-number";
    number.textContent = `#${options.puzzleNumber}`;
    brand.append(number);
  }
  const clock = document.createElement("span");
  clock.className = "clock";
  clock.setAttribute("role", "timer");
  clock.setAttribute("aria-label", "Hátralévő idő");
  brand.append(clock);
  const actions = document.createElement("div");
  actions.className = "header-actions";
  if (options.onHome !== undefined) {
    const home = homeButton(options.onHome);
    home.classList.add("header-home");
    element.append(home);
  }
  element.append(brand, actions);
  return { element, actions, clock };
}

function iconButton(label: string, icon: string, onClick: (button: HTMLButtonElement) => void): HTMLButtonElement {
  const button = document.createElement("button");
  button.type = "button";
  button.className = "icon-button";
  button.setAttribute("aria-label", label);
  button.innerHTML = icon;
  button.addEventListener("click", () => {
    onClick(button);
    // Give focus back to the page, so Enter and letters go to the game.
    button.blur();
  });
  return button;
}

/** The button that goes back to the home screen. */
function homeButton(onClick: () => void): HTMLButtonElement {
  return iconButton("Főoldal", HOME, onClick);
}

/** The button that invites others to the match. */
export function inviteButton(onClick: (button: HTMLButtonElement) => void): HTMLButtonElement {
  return iconButton("Meghívás", INVITE, onClick);
}

/** The button that opens the account screen. */
export function accountButton(onClick: () => void): HTMLButtonElement {
  return iconButton("Fiók", PERSON, onClick);
}

/** The button that opens the how-to-play guide. */
export function helpButton(onClick: () => void): HTMLButtonElement {
  return iconButton("Hogyan játssz?", HELP, onClick);
}

/** The button that opens the results window. */
export function statsButton(onClick: () => void): HTMLButtonElement {
  return iconButton("Statisztika", CHART, onClick);
}

/** The button that turns the sound effects on and off. */
export function soundButton(): HTMLButtonElement {
  const button = iconButton(isMuted() ? "Hang bekapcsolása" : "Hang kikapcsolása", isMuted() ? SOUND_OFF : SOUND_ON, (self) => {
    setMuted(!isMuted());
    self.innerHTML = isMuted() ? SOUND_OFF : SOUND_ON;
    self.setAttribute("aria-label", isMuted() ? "Hang bekapcsolása" : "Hang kikapcsolása");
  });
  return button;
}
