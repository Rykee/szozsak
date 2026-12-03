import { el } from "./dom";
import type { Reaction } from "./match";
import { REACTION_EMOJIS } from "./match-logic";

const FLOAT_MS = 2200;
const MAX_FLOATING = 12;
/** Enough to match the server's half-second limit, so a tap that would be refused is not sent. */
const COOLDOWN_MS = 500;
const HINT_MS = 1500;

/** Where a reaction rises, as a share of the width. The same id always rises in the same place. */
export function floatLeft(id: number): number {
  return 8 + ((Math.abs(id) * 37) % 62);
}

export type ReactionBar = {
  element: HTMLElement;
  /** Says something short and quiet above the buttons, such as that they are too quick. It fades by itself. */
  hint: (message: string) => void;
};

/** A row of the eight emoji. Tapping one calls send. Buttons rest briefly after a tap, and never keep the focus. */
export function renderReactionBar(send: (emoji: string) => void, signal: AbortSignal): ReactionBar {
  const element = el("div", "reaction-bar");
  const hint = el("p", "reaction-hint");
  hint.setAttribute("role", "status");
  const buttons: HTMLButtonElement[] = [];
  function rest(): void {
    for (const button of buttons) button.disabled = true;
    window.setTimeout(() => {
      if (!signal.aborted) for (const button of buttons) button.disabled = false;
    }, COOLDOWN_MS);
  }
  for (const emoji of REACTION_EMOJIS) {
    const reaction = el("button", "reaction-button", emoji);
    reaction.type = "button";
    reaction.setAttribute("aria-label", `Reakció: ${emoji}`);
    reaction.addEventListener("click", () => {
      reaction.blur();
      send(emoji);
      rest();
    });
    buttons.push(reaction);
  }
  element.append(hint, ...buttons);

  let hintTimer: number | undefined;
  signal.addEventListener("abort", () => window.clearTimeout(hintTimer), { once: true });
  return {
    element,
    hint: (message) => {
      hint.textContent = message;
      window.clearTimeout(hintTimer);
      hintTimer = window.setTimeout(() => {
        hint.textContent = "";
      }, HINT_MS);
    },
  };
}

export type ReactionFloats = {
  element: HTMLElement;
  /** Lets each reaction rise from the bottom with its sender's name and fade out. */
  show: (reactions: readonly Reaction[]) => void;
};

/** The layer the reactions float up in. It never takes a tap. */
export function createFloats(signal: AbortSignal): ReactionFloats {
  const element = el("div", "floats");
  element.setAttribute("aria-hidden", "true");
  return {
    element,
    show: (reactions) => {
      if (signal.aborted) return;
      for (const reaction of reactions) {
        const floating = el("div", "float");
        floating.style.left = `${floatLeft(reaction.id)}%`;
        floating.append(el("span", "float-emoji", reaction.emoji), el("span", "float-name", reaction.name));
        element.append(floating);
        window.setTimeout(() => floating.remove(), FLOAT_MS + 100);
      }
      while (element.childElementCount > MAX_FLOATING) element.firstElementChild?.remove();
    },
  };
}
