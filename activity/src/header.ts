import { isMuted, setMuted } from "./sound";

const CHART = `<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path fill="currentColor" d="M4 20h4V10H4v10zm6 0h4V4h-4v16zm6 0h4v-7h-4v7z"/></svg>`;
const SPEAKER = `<path fill="currentColor" d="M4 9v6h4l5 4V5L8 9H4z"/>`;
const SOUND_ON = `<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true">${SPEAKER}<path fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" d="M16 9a4 4 0 0 1 0 6M18.5 6.5a7.5 7.5 0 0 1 0 11"/></svg>`;
const SOUND_OFF = `<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true">${SPEAKER}<path fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" d="M16 9l5 6M21 9l-5 6"/></svg>`;

export type Header = { element: HTMLElement; actions: HTMLElement };

/** The page header: icon, title, and optional puzzle number, with a slot for buttons on the right. */
export function renderHeader(puzzleNumber: number | null): Header {
  const element = document.createElement("header");
  const brand = document.createElement("div");
  brand.className = "brand";
  brand.innerHTML = `<img class="logo" src="/icon-192.png" alt="" width="44" height="44"><h1>Szózsák</h1>`;
  if (puzzleNumber !== null) {
    const number = document.createElement("span");
    number.className = "puzzle-number";
    number.textContent = `#${puzzleNumber}`;
    brand.append(number);
  }
  const actions = document.createElement("div");
  actions.className = "header-actions";
  element.append(brand, actions);
  return { element, actions };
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
