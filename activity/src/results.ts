import type { GameView, Stats } from "./game";

function headline(game: GameView): string {
  switch (game.status) {
    case "WON":
      return `Kitaláltad ${game.attempts.length}/${game.maxAttempts} tippből!`;
    case "LOST":
      return `A megfejtés: ${game.answer?.word.toUpperCase() ?? ""}`;
    case "IN_PROGRESS":
      return "A mai játék még tart.";
    default: {
      const _exhaustive: never = game.status;
      return _exhaustive;
    }
  }
}

function figure(value: string, label: string): HTMLElement {
  const element = document.createElement("div");
  element.className = "figure";
  const number = document.createElement("strong");
  number.textContent = value;
  const caption = document.createElement("span");
  caption.textContent = label;
  element.append(number, caption);
  return element;
}

/** Opens the results window over the page. Closes on the button, the backdrop, or Escape. */
export function openResults(game: GameView, stats: Stats): void {
  const overlay = document.createElement("div");
  overlay.className = "overlay";
  const dialog = document.createElement("div");
  dialog.className = "dialog";
  dialog.setAttribute("role", "dialog");
  dialog.setAttribute("aria-modal", "true");
  dialog.setAttribute("aria-labelledby", "results-title");

  const title = document.createElement("h2");
  title.id = "results-title";
  title.textContent = "Statisztika";
  const summary = document.createElement("p");
  summary.className = "dialog-headline";
  summary.textContent = headline(game);
  const figures = document.createElement("div");
  figures.className = "figures";
  figures.append(
    figure(String(stats.played), "Játszott"),
    figure(`${stats.winRate}%`, "Nyerési arány"),
    figure(String(stats.currentStreak), "Jelenlegi sorozat"),
    figure(String(stats.longestStreak), "Leghosszabb sorozat"),
  );
  const note = document.createElement("p");
  note.className = "dialog-note";
  note.textContent = "Sorozat: egymást követő napok, mindegyik nyerve.";
  const close = document.createElement("button");
  close.type = "button";
  close.className = "dialog-close";
  close.textContent = "Bezár";

  dialog.append(title, summary, figures, note, close);
  overlay.append(dialog);

  function dismiss(): void {
    overlay.remove();
    window.removeEventListener("keydown", onKey, true);
  }
  function onKey(event: KeyboardEvent): void {
    event.stopPropagation();
    if (event.key === "Escape" || event.key === "Enter") {
      event.preventDefault();
      dismiss();
    }
  }
  close.addEventListener("click", dismiss);
  overlay.addEventListener("click", (event) => {
    if (event.target === overlay) dismiss();
  });
  window.addEventListener("keydown", onKey, true);
  document.body.append(overlay);
  close.focus();
}
