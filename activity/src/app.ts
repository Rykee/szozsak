import { ApiError, type Backend } from "./api";
import { startDaily } from "./daily";
import { startAccount } from "./account-screen";
import { startArchive } from "./finished";
import type { GameView } from "./game";
import type { DailyHistoryItem } from "./history";
import { type HistoryTab, renderPastDaily, startHistory } from "./history-screen";
import { renderGuide } from "./guide";
import { accountButton, type HeaderOptions, helpButton, inviteButton, renderHeader, soundButton, statsButton } from "./header";
import { renderHome } from "./home";
import { renderOpenInApp } from "./open-in-app";
import type { LeaderboardTab } from "./leaderboard";
import { startLeaderboard } from "./leaderboard-screen";
import type { FinishedView, MatchView } from "./match";
import { startMatch } from "./match-screen";
import type { Platform } from "./platform";

export type Screen =
  | { kind: "loading" }
  | { kind: "error"; message: string }
  | { kind: "home" }
  | { kind: "daily"; game: GameView }
  | { kind: "match"; view: MatchView }
  | { kind: "history"; tab: HistoryTab }
  | { kind: "leaderboard"; tab: LeaderboardTab }
  | { kind: "past-match"; view: FinishedView }
  | { kind: "past-daily"; item: DailyHistoryItem }
  | { kind: "account"; notice: string | null }
  | { kind: "open-in-app"; code: string }
  | { kind: "guide" };

function headerOptions(screen: Screen, home: () => void): HeaderOptions {
  switch (screen.kind) {
    case "loading":
    case "error":
    case "home":
      return {};
    case "daily":
      return { puzzleNumber: screen.game.puzzleNumber, onHome: home };
    case "match":
    case "history":
    case "leaderboard":
    case "past-match":
    case "past-daily":
    case "account":
    case "open-in-app":
    case "guide":
      return { onHome: home };
    default: {
      const _exhaustive: never = screen;
      return _exhaustive;
    }
  }
}

/** Briefly says something on a header button, such as that the invite link was copied. */
function flash(target: HTMLButtonElement, message: string): void {
  target.dataset.flash = message;
  window.setTimeout(() => delete target.dataset.flash, 2200);
}

/** Draws screens into app. Showing a screen first stops everything the previous one started. */
export function createApp(app: HTMLElement, backend: Backend, platform: Platform): (screen: Screen) => void {
  const { instanceId, invite } = platform;
  let leaving = new AbortController();

  function render(screen: Screen): void {
    leaving.abort();
    leaving = new AbortController();
    const { signal } = leaving;
    const home = (): void => render({ kind: "home" });
    const header = renderHeader(headerOptions(screen, home));
    const body = document.createElement("section");
    body.className = "screen";
    switch (screen.kind) {
      case "loading":
        body.textContent = "Betöltés…";
        break;
      case "error":
        body.classList.add("screen--error");
        body.textContent = screen.message;
        break;
      case "home":
        renderHome(
          body,
          {
            daily: async () => render({ kind: "daily", game: await backend.today() }),
            createMatch: async () => render({ kind: "match", view: await backend.createMatch(instanceId) }),
            joinMatch: async (code) => render({ kind: "match", view: await backend.joinMatch(code) }),
            history: () => render({ kind: "history", tab: "matches" }),
            leaderboard: () => render({ kind: "leaderboard", tab: "daily" }),
            me: backend.me,
            account: () => render({ kind: "account", notice: null }),
            openMatches: instanceId === null ? null : () => backend.instanceMatches(instanceId),
          },
          signal,
        );
        header.actions.append(
          helpButton(() => render({ kind: "guide" })),
          soundButton(),
          accountButton(() => render({ kind: "account", notice: null })),
        );
        break;
      case "daily": {
        const controls = startDaily(
          body,
          screen.game,
          { submit: (puzzleNumber, letters) => backend.submitAttempt(puzzleNumber, letters, instanceId), reload: backend.today, stats: backend.stats },
          signal,
        );
        header.actions.append(soundButton(), statsButton(controls.showResults));
        break;
      }
      case "match": {
        const { code } = screen.view;
        signal.addEventListener("abort", platform.leftMatch, { once: true });
        startMatch(
          body,
          header.clock,
          screen.view,
          {
            fetch: () => backend.matchView(code),
            start: () => backend.startMatch(code),
            submit: (letters) => backend.submitMatchAttempt(code, letters),
            draft: (row, letters) => backend.sendDraft(code, row, letters),
            react: (emoji) => backend.react(code, emoji),
            rematch: () => backend.rematch(code),
            join: (other) => backend.joinMatch(other),
            configure: (timeLimitSeconds, maxAttempts) => backend.configureMatch(code, timeLimitSeconds, maxAttempts),
            kick: (playerId) => backend.kickPlayer(code, playerId),
            leave: () => backend.leaveMatch(code),
          },
          { onHome: home, onEnter: (view) => render({ kind: "match", view }), invite: invite === null ? null : () => invite(code) },
          signal,
        );
        if (invite !== null) {
          header.actions.append(
            inviteButton((self) => {
              invite(code).then(
                (message) => message !== null && flash(self, message),
                () => flash(self, "Nem sikerült meghívni."),
              );
            }),
          );
        }
        header.actions.append(soundButton());
        break;
      }
      case "history":
        startHistory(
          body,
          screen.tab,
          { matches: backend.matchHistory, daily: backend.dailyHistory },
          {
            openMatch: async (code) => {
              const view = await backend.matchView(code);
              if (view.status !== "FINISHED") throw new ApiError(409, "MATCH_NOT_FINISHED", "A játék még tart.");
              render({ kind: "past-match", view });
            },
            openDaily: (item) => render({ kind: "past-daily", item }),
          },
          signal,
        );
        header.actions.append(soundButton());
        break;
      case "leaderboard":
        startLeaderboard(body, screen.tab, { daily: backend.dailyLeaderboard, matches: backend.matchLeaderboard }, signal);
        header.actions.append(soundButton());
        break;
      case "past-match":
        startArchive(body, screen.view, { label: "Vissza a listához", onClick: () => render({ kind: "history", tab: "matches" }) });
        header.actions.append(soundButton());
        break;
      case "past-daily":
        body.replaceChildren(renderPastDaily(screen.item, () => render({ kind: "history", tab: "daily" })));
        header.actions.append(soundButton());
        break;
      case "account":
        startAccount(body, { backend, platform: platform.account }, screen.notice, signal);
        header.actions.append(soundButton());
        break;
      case "open-in-app": {
        const { code } = screen;
        renderOpenInApp(body, code, {
          appLink: platform.openInApp?.(code) ?? null,
          join: async () => render({ kind: "match", view: await backend.joinMatch(code) }),
        });
        break;
      }
      case "guide":
        renderGuide(body, signal);
        header.actions.append(soundButton());
        break;
      default: {
        const _exhaustive: never = screen;
        return _exhaustive;
      }
    }
    app.replaceChildren(header.element, body);
  }

  return render;
}
