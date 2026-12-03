import "./style.css";
import { ApiError, fetchStats, fetchToday, submitAttempt } from "./api";
import { isInsideDiscord, login } from "./discord";
import type { GameView } from "./game";
import { renderHeader, soundButton, statsButton } from "./header";
import { startPlay } from "./play";

type Screen =
  | { kind: "loading" }
  | { kind: "outside-discord" }
  | { kind: "error"; message: string }
  | { kind: "ready"; game: GameView; accessToken: string };

const app = document.querySelector<HTMLElement>("#app");

function render(screen: Screen): void {
  if (app === null) return;
  const header = renderHeader(screen.kind === "ready" ? screen.game.puzzleNumber : null);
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
      const { accessToken } = screen;
      const controls = startPlay(body, screen.game, {
        submit: (puzzleNumber, letters) => submitAttempt(accessToken, puzzleNumber, letters),
        reload: () => fetchToday(accessToken),
        stats: () => fetchStats(accessToken),
      });
      header.actions.append(soundButton(), statsButton(controls.showResults));
      break;
    }
    default: {
      const _exhaustive: never = screen;
      return _exhaustive;
    }
  }
  app.replaceChildren(header.element, body);
}

async function start(): Promise<void> {
  if (!isInsideDiscord(window.location.search)) {
    render({ kind: "outside-discord" });
    return;
  }
  render({ kind: "loading" });
  try {
    const accessToken = await login(import.meta.env.VITE_DISCORD_CLIENT_ID);
    render({ kind: "ready", game: await fetchToday(accessToken), accessToken });
  } catch (error) {
    const message = error instanceof ApiError ? error.message : "Nem sikerült betölteni a játékot. Próbáld újra később.";
    render({ kind: "error", message });
  }
}

void start();
