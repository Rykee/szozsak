import { ApiError } from "./api";
import { renderBoard } from "./board";
import type { GameView } from "./game";
import { backspace, collapseLast, letterFromKey, type Row, typeLetter } from "./input";
import { type KeyAction, keyMarks, renderKeyboard } from "./keyboard";

export type PlayServices = {
  submit: (puzzleNumber: number, letters: Row) => Promise<GameView>;
  reload: () => Promise<GameView>;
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
export function startPlay(root: HTMLElement, initial: GameView, services: PlayServices): void {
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
    window.setTimeout(() => {
      revealRow = null;
      coloredAttempts = game.attempts.length;
      draw();
    }, REVEAL_STEP_MS * (game.wordLength - 1) + REVEAL_TILE_MS);
  }

  async function reload(message: string): Promise<void> {
    say(message);
    show(await services.reload(), null);
  }

  async function submit(): Promise<void> {
    if (row.length < game.wordLength) {
      refuse("Túl rövid.");
      return;
    }
    busy = true;
    try {
      const next = await services.submit(game.puzzleNumber, row);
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
        break;
      }
      case "collapse":
        row = collapseLast(row);
        break;
      case "backspace":
        row = backspace(row);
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
}
