import { ApiError } from "./api";
import { button, el } from "./dom";
import { renderFinished } from "./finished";
import { launchFireworks } from "./fireworks";
import type { Board } from "./game";
import { renderLobby } from "./lobby";
import { boardShape, formatCountdown, isWinner, remainingNow } from "./match-logic";
import type { MatchStatus, MatchView, PlayingView } from "./match";
import { renderOpponents } from "./opponents";
import { InvalidResponse } from "./parse";
import { startPlay } from "./play";
import { sound } from "./sound";

export type MatchServices = {
  fetch: () => Promise<MatchView>;
  start: () => Promise<MatchView>;
  submit: (letters: readonly string[]) => Promise<MatchView>;
};

export const POLL_MS = 2000;
const LOW_TIME_MS = 60_000;
const AFTER_FINISH_MS = 900;
const WAITING_NOTE = "Várakozás a többiekre…";

/** A match only moves forward, so a response that arrives late never takes the screen back. */
const ORDER: Record<MatchStatus, number> = { LOBBY: 0, PLAYING: 1, FINISHED: 2 };

function sleep(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve) => {
    const timer = window.setTimeout(resolve, ms);
    signal.addEventListener(
      "abort",
      () => {
        window.clearTimeout(timer);
        resolve();
      },
      { once: true },
    );
  });
}

function boardOf(view: MatchView): Board {
  if (view.you === null) throw new InvalidResponse("this match has no board for you");
  return view.you;
}

/**
 * Runs a match in root until signal aborts: the lobby, then the board with the opponents' progress, then
 * the results. Polls the server every POLL_MS until the match is FINISHED. The countdown shows in clock.
 */
export function startMatch(root: HTMLElement, clock: HTMLElement, initial: MatchView, services: MatchServices, onHome: () => void, signal: AbortSignal): void {
  let view = initial;
  let receivedAt = performance.now();
  let lobbyError = "";
  let starting = false;
  // True from the guess that ends your game until its row has flipped, so the results never cut the reveal short.
  let finishing = false;
  let deferred: MatchView | null = null;
  let opponentsHost: HTMLElement | null = null;

  function later(ms: number, action: () => void): void {
    window.setTimeout(() => {
      if (!signal.aborted) action();
    }, ms);
  }

  function drawClock(): void {
    const left = view.status === "PLAYING" ? remainingNow(view.remainingMs, receivedAt, performance.now()) : null;
    clock.textContent = left === null ? "" : formatCountdown(left);
    clock.classList.toggle("clock--low", left !== null && left <= LOW_TIME_MS);
  }
  const ticker = window.setInterval(drawClock, 250);
  signal.addEventListener("abort", () => window.clearInterval(ticker), { once: true });

  function drawLobby(next: Extract<MatchView, { status: "LOBBY" }>): void {
    root.replaceChildren(
      renderLobby(next, {
        starting,
        error: lobbyError,
        onStart: () => {
          starting = true;
          lobbyError = "";
          draw();
          services.start().then(
            (started) => {
              starting = false;
              apply(started);
            },
            (error: unknown) => {
              starting = false;
              lobbyError = error instanceof ApiError ? error.message : "Nem sikerült elindítani. Próbáld újra.";
              draw();
            },
          );
        },
      }),
    );
  }

  function drawPlaying(next: PlayingView): void {
    if (next.role !== "PLAYER") return;
    const side = el("aside", "match-side");
    opponentsHost = el("div", "opponents-host");
    side.append(opponentsHost);
    const boardHost = el("div", "match-board");
    const layout = el("div", "match-play");
    layout.append(side, boardHost);
    root.replaceChildren(layout);
    drawOpponents(next);

    const play = startPlay(
      boardHost,
      next.you,
      {
        submit: async (letters) => {
          try {
            const after = await services.submit(letters);
            const board = boardOf(after);
            finishing = board.status !== "IN_PROGRESS";
            apply(after);
            return board;
          } catch (error) {
            // The board reloads on GAME_OVER and shows the message.
            if (error instanceof ApiError && error.code === "MATCH_OVER") throw new ApiError(error.status, "GAME_OVER", error.message);
            throw error;
          }
        },
        reload: async () => {
          const fresh = await services.fetch();
          apply(fresh);
          return boardOf(fresh);
        },
        onFinish: () => {
          finishing = false;
          play.setNote(WAITING_NOTE);
          if (deferred !== null) {
            const results = deferred;
            deferred = null;
            later(AFTER_FINISH_MS, () => apply(results));
          }
        },
      },
      signal,
    );
    if (next.you.status !== "IN_PROGRESS") play.setNote(WAITING_NOTE);
  }

  function drawOpponents(next: PlayingView): void {
    const { wordLength, maxAttempts } = boardShape(next);
    opponentsHost?.replaceChildren(renderOpponents(next.players, wordLength, maxAttempts));
  }

  function drawFinished(next: Extract<MatchView, { status: "FINISHED" }>): void {
    root.replaceChildren(renderFinished(next, onHome));
    if (isWinner(next.players)) {
      launchFireworks();
      sound.win();
    }
  }

  /** Builds the screen for the view's status from scratch. */
  function draw(): void {
    switch (view.status) {
      case "LOBBY":
        drawLobby(view);
        break;
      case "PLAYING":
        drawPlaying(view);
        break;
      case "FINISHED":
        drawFinished(view);
        break;
      default: {
        const _exhaustive: never = view;
        return _exhaustive;
      }
    }
  }

  function apply(next: MatchView): void {
    if (signal.aborted || ORDER[next.status] < ORDER[view.status]) return;
    if (next.status === "FINISHED" && finishing) {
      deferred = next;
      return;
    }
    const previous = view.status;
    view = next;
    receivedAt = performance.now();
    drawClock();
    if (next.status !== previous) {
      draw();
    } else if (next.status === "LOBBY") {
      drawLobby(next);
    } else if (next.status === "PLAYING") {
      drawOpponents(next);
    }
  }

  function leave(message: string): void {
    root.replaceChildren(el("p", "form-error", message), button("Vissza a főoldalra", "primary", onHome));
  }

  async function poll(): Promise<void> {
    while (!signal.aborted && view.status !== "FINISHED") {
      await sleep(POLL_MS, signal);
      if (signal.aborted) return;
      try {
        apply(await services.fetch());
      } catch (error) {
        if (error instanceof ApiError && (error.code === "MATCH_NOT_FOUND" || error.code === "NOT_IN_MATCH")) {
          leave(error.message);
          return;
        }
        // Any other failure is probably the network. The next poll tries again.
      }
    }
  }

  draw();
  drawClock();
  void poll();
}
