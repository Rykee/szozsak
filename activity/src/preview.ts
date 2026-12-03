/**
 * Dev-only page (vite dev, /preview.html) that runs the real screens against an in-memory server, so the
 * UI can be tried outside Discord. The production build includes only index.html.
 *
 * (no mode)              the home screen, with the daily game, the matches of the "channel", and the code field
 * ?mode=daily            the daily game, answer "torna"
 * ?mode=match            a match you host: share the code, press Indítás, simulated players guess
 * ?mode=match&role=guest a match someone else hosts (code ABCDE), which starts after a few seconds
 * ?mode=spectate         a running match you joined late, so you watch it (code GABOR)
 * ?mode=history          the history screen, ?tab=daily for the daily tab
 * ?mode=leaderboard      the leaderboard, ?tab=matches for the multiplayer tab
 *
 * ?answer=a|sz|t|a|l sets the daily answer, ?matchAnswer=... the match answer, ?limit=60 the match time
 * limit in seconds, ?instance=none turns off the channel (no match list, no invite button).
 */
import "./style.css";
import { createApp } from "./app";
import type { DiscordContext } from "./discord";
import { createFakeBackend } from "./fake-backend";
import { installZoom } from "./zoom";

const params = new URLSearchParams(window.location.search);
const letters = (name: string, fallback: string): string[] => (params.get(name) ?? fallback).split("|");
const instanceId = params.get("instance") === "none" ? null : "preview-instance";

const backend = createFakeBackend({
  dailyAnswer: letters("answer", "t|o|r|n|a"),
  matchAnswer: letters("matchAnswer", "sz|e|r|d|a"),
  limitSeconds: Number(params.get("limit") ?? 600),
  instanceId,
});

const discord: DiscordContext = {
  instanceId,
  invite: instanceId === null ? null : async () => window.alert("Itt nyílna meg a Discord meghívó ablaka."),
};

installZoom(document.documentElement);
const app = document.querySelector<HTMLElement>("#app");
if (app !== null) {
  const render = createApp(app, backend, discord);
  const mode = params.get("mode");
  if (mode === "daily") {
    void backend.today().then((game) => render({ kind: "daily", game }));
  } else if (mode === "match") {
    const view = params.get("role") === "guest" ? backend.joinMatch("ABCDE") : backend.createMatch(instanceId);
    void view.then((match) => render({ kind: "match", view: match }));
  } else if (mode === "history") {
    render({ kind: "history", tab: params.get("tab") === "daily" ? "daily" : "matches" });
  } else if (mode === "leaderboard") {
    render({ kind: "leaderboard", tab: params.get("tab") === "matches" ? "matches" : "daily" });
  } else if (mode === "spectate") {
    void backend.joinMatch("GABOR").then((match) => render({ kind: "match", view: match }));
  } else {
    render({ kind: "home" });
  }
}
