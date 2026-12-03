import type { Attempt, Mark } from "./game";

/** A Hungarian QWERTZ keyboard with a row for the multi-letter letters. */
export const KEY_ROWS: readonly (readonly string[])[] = [
  ["cs", "dz", "dzs", "gy", "ly", "ny", "sz", "ty", "zs"],
  ["q", "w", "e", "r", "t", "z", "u", "i", "o", "p", "ő", "ú"],
  ["a", "s", "d", "f", "g", "h", "j", "k", "l", "é", "á", "ű"],
  ["í", "y", "x", "c", "v", "b", "n", "m", "ö", "ü", "ó"],
];

export type KeyAction = { kind: "letter"; letter: string } | { kind: "enter" } | { kind: "backspace" };

const RANK: Record<Mark, number> = { GREEN: 3, YELLOW: 2, GREY: 1 };
const MARK_CLASS: Record<Mark, string> = { GREEN: "key--green", YELLOW: "key--yellow", GREY: "key--grey" };

/** The best mark each letter has earned so far: GREEN beats YELLOW beats GREY. */
export function keyMarks(attempts: readonly Attempt[]): Map<string, Mark> {
  const best = new Map<string, Mark>();
  for (const attempt of attempts) {
    attempt.letters.forEach((letter, index) => {
      const mark = attempt.marks[index];
      if (mark === undefined) return;
      const current = best.get(letter);
      if (current === undefined || RANK[mark] > RANK[current]) best.set(letter, mark);
    });
  }
  return best;
}

function key(label: string, className: string, action: KeyAction, onKey: (action: KeyAction) => void): HTMLButtonElement {
  const button = document.createElement("button");
  button.type = "button";
  button.className = className;
  button.textContent = label;
  button.addEventListener("click", (event) => {
    event.preventDefault();
    onKey(action);
  });
  return button;
}

export function renderKeyboard(marks: ReadonlyMap<string, Mark>, onKey: (action: KeyAction) => void): HTMLElement {
  const keyboard = document.createElement("div");
  keyboard.className = "keyboard";
  for (const letters of KEY_ROWS) {
    const row = document.createElement("div");
    row.className = "keyboard-row";
    for (const letter of letters) {
      const mark = marks.get(letter);
      const className = ["key", letter.length > 1 ? "key--multi" : "", mark === undefined ? "" : MARK_CLASS[mark]].join(" ").trim();
      row.append(key(letter.toUpperCase(), className, { kind: "letter", letter }, onKey));
    }
    keyboard.append(row);
  }
  const actions = document.createElement("div");
  actions.className = "keyboard-row";
  actions.append(
    key("BEKÜLD", "key key--wide", { kind: "enter" }, onKey),
    key("⌫", "key key--wide", { kind: "backspace" }, onKey),
  );
  keyboard.append(actions);
  return keyboard;
}
