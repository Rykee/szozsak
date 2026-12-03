import { ApiError } from "./api";
import { renderBoard } from "./board";
import { renderEggDecor, showPageEgg } from "./egg-art";
import { type Egg, EGG_GREETINGS, eggOf } from "./eggs";
import type { Board } from "./game";
import { backspace, collapseLast, letterCount, letterFromKey, lettersOf, type Row, typeLetter } from "./input";
import { type KeyAction, keyMarks, renderKeyboard } from "./keyboard";
import { sound } from "./sound";

/**
 * What the board needs from its host screen. An ApiError with code GAME_OVER or ATTEMPT_CONFLICT from
 * submit makes the board reload and show the error's message.
 */
export type PlayServices = {
  submit: (letters: readonly string[]) => Promise<Board>;
  reload: () => Promise<Board>;
  /** Called once the row that ended the game has finished flipping. */
  onFinish: (board: Board) => void;
  /** Called with the row being typed whenever it changes. `row` counts the attempts played before it. */
  onType?: (row: number, letters: string[]) => void;
};

export type PlayHandle = {
  /** Shows a short message in the slot above the board. */
  say: (message: string) => void;
  /** Replaces the status line under the board, or restores it with an empty string. */
  setNote: (text: string) => void;
};

const REVEAL_STEP_MS = 300;
const REVEAL_TILE_MS = 500;
const TOAST_MS = 1800;

function statusText(game: Board): string {
  switch (game.status) {
    case "IN_PROGRESS":
      return "";
    case "WON":
      return `Kitaláltad, ${game.attempts.length}/${game.maxAttempts} tippből!`;
    case "LOST":
      return game.answer === null ? "Nem találtad ki." : `A megfejtés: ${game.answer.word.toUpperCase()}`;
    default: {
      const _exhaustive: never = game.status;
      return _exhaustive;
    }
  }
}

/** Runs the interactive board in root until signal aborts, which also removes its keyboard listener. */
export function startPlay(root: HTMLElement, initial: Board, services: PlayServices, signal: AbortSignal): PlayHandle {
  let game = initial;
  let note = "";
  let row: Row = [];
  let busy = false;
  let shake = false;
  let revealRow: number | null = null;
  // The keyboard shows a row's colors only once its tiles have flipped.
  let coloredAttempts = initial.attempts.length;
  let toastTimer: number | undefined;
  // The easter egg of your guesses so far. It shows once its row has flipped, like the keyboard's colors.
  let egg: Egg | null = null;
  let drawn = false;

  const toast = document.createElement("div");
  toast.className = "toast";
  toast.setAttribute("role", "status");
  const boardHost = document.createElement("div");
  // Holds the board and the egg's decoration, which is laid over the board's box and drawn around it.
  const stage = document.createElement("div");
  stage.className = "board-stage";
  stage.append(boardHost);
  const status = document.createElement("p");
  status.className = "status";
  const keyboardHost = document.createElement("div");
  root.replaceChildren(toast, stage, status, keyboardHost);
  signal.addEventListener("abort", () => showPageEgg(null), { once: true });

  function later(ms: number, action: () => void): void {
    window.setTimeout(() => {
      if (!signal.aborted) action();
    }, ms);
  }

  function drawStatus(): void {
    status.textContent = revealRow !== null ? "" : note === "" ? statusText(game) : note;
  }

  function draw(): void {
    boardHost.replaceChildren(renderBoard(game, { current: row, revealRow, shake }));
    drawStatus();
    keyboardHost.replaceChildren(renderKeyboard(keyMarks(game.attempts.slice(0, coloredAttempts)), act));
    drawEgg(eggOf(game.attempts.slice(0, coloredAttempts)));
    drawn = true;
  }

  /** Dresses the board up for a new egg. One that appears after the first draw was just guessed, so it says hello. */
  function drawEgg(next: Egg | null): void {
    if (next === egg) return;
    egg = next;
    stage.querySelector(".egg-decor")?.remove();
    if (next !== null) stage.append(renderEggDecor(next));
    showPageEgg(next);
    if (next !== null && drawn) say(EGG_GREETINGS[next]);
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
    later(400, () => {
      shake = false;
      draw();
    });
  }

  function show(next: Board, revealed: number | null): void {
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
    later(REVEAL_STEP_MS * (game.wordLength - 1) + REVEAL_TILE_MS, () => {
      revealRow = null;
      coloredAttempts = game.attempts.length;
      draw();
      if (game.status !== "IN_PROGRESS") services.onFinish(game);
    });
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
      const next = await services.submit(lettersOf(row));
      show(next, next.attempts.length - 1);
    } catch (error) {
      if (!(error instanceof ApiError)) {
        refuse("Nem sikerült elküldeni. Próbáld újra.");
      } else if (error.code === "NOT_IN_WORD_LIST" || error.code === "INVALID_WORD") {
        refuse(error.message);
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
    services.onType?.(game.attempts.length, lettersOf(row));
  }

  window.addEventListener(
    "keydown",
    (event) => {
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
    },
    { signal },
  );

  draw();
  return {
    say,
    setNote: (text) => {
      note = text;
      drawStatus();
    },
  };
}
