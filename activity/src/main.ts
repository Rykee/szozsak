import "./style.css";
import { ApiError, httpBackend, loggedOut } from "./api";
import { createApp } from "./app";
import { isInsideDiscord, login, noDiscord } from "./discord";
import { installZoom } from "./zoom";

const app = document.querySelector<HTMLElement>("#app");

async function start(app: HTMLElement): Promise<void> {
  const before = createApp(app, loggedOut, noDiscord);
  if (!isInsideDiscord(window.location.search)) {
    before({ kind: "outside-discord" });
    return;
  }
  before({ kind: "loading" });
  try {
    const { accessToken, context } = await login(import.meta.env.VITE_DISCORD_CLIENT_ID);
    createApp(app, httpBackend(accessToken), context)({ kind: "home" });
  } catch (error) {
    const message = error instanceof ApiError ? error.message : "Nem sikerült betölteni a játékot. Próbáld újra később.";
    before({ kind: "error", message });
  }
}

installZoom(document.documentElement);
if (app !== null) void start(app);
