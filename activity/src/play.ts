import { ApiError } from "./api";
import { renderBoard } from "./board";
import { launchFireworks } from "./fireworks";
import type { GameView, Stats } from "./game";
import { backspace, collapseLast, letterCount, letterFromKey, lettersOf, type Row, typeLetter } from "./input";
import { type KeyAction, keyMarks, renderKeyboard } from "./keyboard";
import { openResults } from "./results";
import { sound } from "./sound";

export type PlayServices = {
  submit: (puzzleNumber: number, letters: readonly string[]) => Promise<GameView>;
  reload: () => Promise<GameView>;
  stats: () => Promise<Stats>;
};

export type PlayControls = {
  /** Opens the results window with fresh stats. */
  showResults: () => void;
};

const REVEAL_STEP_MS = 300;
const REVEAL_TILE_MS = 500;
const TOAST_MS = 1800;

function statusText(game: GameView): string {
  switch (game.status) {
    case "IN_PROGRESS":
      return "";
    case "WON":
      return `Kitaláltad, ${game.attempts.length}/${game.maxAttempts} tippből!`;
    case "LOST":
      return `A megfejtés: ${game.answer?.word.toUpperCase() ?? ""}`;
    default: {
      const _exhaustive: never = game.status;
      return _exhaustive;
    }
  }
}

/** Runs the interactive game in root until the page closes. */
export function startPlay(root: HTMLElement, initial: GameView, services: PlayServices): PlayControls {
  let game = initial;
  let row: Row = [];
  let busy = false;
  let shake = false;
  let revealRow: number | null = null;
  // The keyboard shows a row's colors only once its tiles have flipped.
  let coloredAttempts = initial.attempts.length;
  let toastTimer: number | undefined;

  const toast = document.createElement("div");
  toast.className = "toast";
  toast.setAttribute("role", "status");
  const boardHost = document.createElement("div");
  const status = document.createElement("p");
  status.className = "status";
  const keyboardHost = document.createElement("div");
  root.replaceChildren(toast, boardHost, status, keyboardHost);

  function draw(): void {
    boardHost.replaceChildren(renderBoard(game, { current: row, revealRow, shake }));
    status.textContent = revealRow === null ? statusText(game) : "";
    keyboardHost.replaceChildren(renderKeyboard(keyMarks(game.attempts.slice(0, coloredAttempts)), act));
  }

  function say(message: string): void {
    toast.textContent = message;
    toast.classList.add("toast--visible");
    window.clearTimeout(toastTimer);
    toastTimer = window.setTimeout(() => toast.classList.remove("toast--visible"), TOAST_MS);
  }

  function refuse(message?: string): void {
    if (message !== undefined) say(message);
    sound.refuse();
    shake = true;
    draw();
    window.setTimeout(() => {
      shake = false;
      draw();
    }, 400);
  }

  function show(next: GameView, revealed: number | null): void {
    game = next;
    row = [];
    revealRow = revealed;
    if (revealed === null) {
      coloredAttempts = game.attempts.length;
      draw();
      return;
    }
    draw();
    const played = game.attempts[revealed];
    if (played !== undefined) sound.reveal(played.marks, REVEAL_STEP_MS / 1000, REVEAL_TILE_MS / 2000);
    window.setTimeout(() => {
      revealRow = null;
      coloredAttempts = game.attempts.length;
      draw();
      if (game.status === "WON") {
        launchFireworks();
        sound.win();
      }
      if (game.status === "LOST") sound.lose();
      if (game.status !== "IN_PROGRESS") window.setTimeout(showResults, game.status === "WON" ? 1400 : 600);
    }, REVEAL_STEP_MS * (game.wordLength - 1) + REVEAL_TILE_MS);
  }

  function showResults(): void {
    services.stats().then(
      (stats) => openResults(game, stats),
      () => say("Nem sikerült betölteni a statisztikát."),
    );
  }

  async function reload(message: string): Promise<void> {
    say(message);
    show(await services.reload(), null);
  }

  async function submit(): Promise<void> {
    if (letterCount(row) < game.wordLength) {
      refuse("Túl rövid.");
      return;
    }
    busy = true;
    try {
      const next = await services.submit(game.puzzleNumber, lettersOf(row));
      show(next, next.attempts.length - 1);
    } catch (error) {
      if (!(error instanceof ApiError)) {
        refuse("Nem sikerült elküldeni. Próbáld újra.");
      } else if (error.code === "NOT_IN_WORD_LIST" || error.code === "INVALID_WORD") {
        refuse(error.message);
      } else if (error.code === "PUZZLE_EXPIRED") {
        await reload("Új nap, új feladvány!");
      } else if (error.code === "GAME_OVER" || error.code === "ATTEMPT_CONFLICT") {
        await reload(error.message);
      } else if (error.status === 401) {
        refuse("Lejárt a bejelentkezés. Indítsd újra a játékot.");
      } else {
        refuse("Hiba történt. Próbáld újra.");
      }
    } finally {
      busy = false;
    }
  }

  function act(action: KeyAction | { kind: "collapse" }): void {
    if (busy || revealRow !== null || game.status !== "IN_PROGRESS") return;
    switch (action.kind) {
      case "letter": {
        const next = typeLetter(row, action.letter, game.wordLength);
        if (next === null) {
          refuse();
          return;
        }
        row = next;
        sound.key();
        break;
      }
      case "collapse":
        row = collapseLast(row);
        sound.key();
        break;
      case "backspace":
        row = backspace(row);
        sound.backspace();
        break;
      case "enter":
        void submit();
        return;
      default: {
        const _exhaustive: never = action;
        return _exhaustive;
      }
    }
    draw();
  }

  window.addEventListener("keydown", (event) => {
    if (event.ctrlKey || event.metaKey || event.repeat) return;
    if (event.key === "Enter") act({ kind: "enter" });
    else if (event.key === "Backspace") act({ kind: "backspace" });
    else if (event.key === "ArrowUp") act({ kind: "collapse" });
    else {
      const letter = letterFromKey(event.key);
      if (letter === null) return;
      act({ kind: "letter", letter });
    }
    event.preventDefault();
  });

  draw();
  if (game.status !== "IN_PROGRESS") showResults();
  return { showResults };
}
