import "./style.css";
import { ApiError, fetchToday } from "./api";
import { renderBoard } from "./board";
import { isInsideDiscord, login } from "./discord";
import type { GameView } from "./game";

type Screen =
  | { kind: "loading" }
  | { kind: "outside-discord" }
  | { kind: "error"; message: string }
  | { kind: "ready"; game: GameView };

const app = document.querySelector<HTMLElement>("#app");

function statusLine(game: GameView): string {
  switch (game.status) {
    case "IN_PROGRESS":
      return `${game.attempts.length}/${game.maxAttempts} tipp`;
    case "WON":
      return `Kitaláltad ${game.attempts.length}/${game.maxAttempts} tippből!`;
    case "LOST":
      return `A megfejtés: ${game.answer?.word.toUpperCase() ?? ""}`;
    default: {
      const _exhaustive: never = game.status;
      return _exhaustive;
    }
  }
}

function render(screen: Screen): void {
  if (app === null) return;
  const header = document.createElement("header");
  header.innerHTML = `<img class="logo" src="/icon-192.png" alt="" width="44" height="44"><h1>Szózsák</h1>`;
  const body = document.createElement("section");
  body.className = "screen";
  switch (screen.kind) {
    case "loading":
      body.textContent = "Betöltés…";
      break;
    case "outside-discord":
      body.innerHTML = `<p>A Szózsák egy Discord-játék. Indítsd el egy Discord-szerveren az alkalmazások közül.</p>
        <p class="links"><a href="/api/legal/terms">Felhasználási feltételek</a> · <a href="/api/legal/privacy">Adatkezelési tájékoztató</a></p>`;
      break;
    case "error":
      body.classList.add("screen--error");
      body.textContent = screen.message;
      break;
    case "ready": {
      const number = document.createElement("span");
      number.className = "puzzle-number";
      number.textContent = `#${screen.game.puzzleNumber}`;
      header.append(number);
      const status = document.createElement("p");
      status.className = "status";
      status.textContent = statusLine(screen.game);
      body.append(renderBoard(screen.game), status);
      break;
    }
    default: {
      const _exhaustive: never = screen;
      return _exhaustive;
    }
  }
  app.replaceChildren(header, body);
}

async function start(): Promise<void> {
  if (!isInsideDiscord(window.location.search)) {
    render({ kind: "outside-discord" });
    return;
  }
  render({ kind: "loading" });
  try {
    const accessToken = await login(import.meta.env.VITE_DISCORD_CLIENT_ID);
    render({ kind: "ready", game: await fetchToday(accessToken) });
  } catch (error) {
    const message = error instanceof ApiError ? error.message : "Nem sikerült betölteni a játékot. Próbáld újra később.";
    render({ kind: "error", message });
  }
}

void start();
