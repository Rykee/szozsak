/**
 * Dev-only page (vite dev, /preview.html) that runs the real screens against an in-memory server, so the
 * UI can be tried outside Discord. The production build includes only index.html.
 *
 * ?mode=daily            the daily game, answer "torna"
 * ?mode=match            a match you host: share the code, press Indítás, simulated players guess
 * ?mode=match&role=guest a match someone else hosts (code ABCDE), which starts after a few seconds
 * (no mode)              the home screen, with the daily game and both kinds of match behind it
 *
 * ?answer=a|sz|t|a|l sets the daily answer, ?matchAnswer=... the match answer, ?limit=60 the match time
 * limit in seconds.
 */
import "./style.css";
import { createApp } from "./app";
import { createFakeBackend } from "./fake-backend";

const params = new URLSearchParams(window.location.search);
const letters = (name: string, fallback: string): string[] => (params.get(name) ?? fallback).split("|");

const backend = createFakeBackend({
  dailyAnswer: letters("answer", "t|o|r|n|a"),
  matchAnswer: letters("matchAnswer", "sz|e|r|d|a"),
  limitSeconds: Number(params.get("limit") ?? 600),
  instanceId: params.get("instance") === "none" ? null : "preview-instance",
});

const app = document.querySelector<HTMLElement>("#app");
if (app !== null) {
  const render = createApp(app, backend);
  const mode = params.get("mode");
  if (mode === "daily") {
    void backend.today().then((game) => render({ kind: "daily", game }));
  } else if (mode === "match") {
    const view = params.get("role") === "guest" ? backend.joinMatch("ABCDE") : backend.createMatch(null);
    void view.then((match) => render({ kind: "match", view: match }));
  } else {
    render({ kind: "home" });
  }
}
