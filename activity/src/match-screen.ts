import { ApiError } from "./api";
import { button, el } from "./dom";
import { createDraftSender } from "./draft-sender";
import { renderResults } from "./finished";
import { launchFireworks } from "./fireworks";
import { renderFocusedBoard } from "./focus-view";
import type { Board } from "./game";
import { renderLobby } from "./lobby";
import type { FinishedView, LobbyView, MatchStatus, MatchView, PlayingView } from "./match";
import { boardShape, type Focus, formatCountdown, freshReactions, isWinner, OVERVIEW, remainingNow, seesAll, shownBoard, spectatorsLine, stageKey } from "./match-logic";
import { renderOpponents } from "./opponents";
import { InvalidResponse } from "./parse";
import { startPlay } from "./play";
import { createFloats, renderReactionBar } from "./reactions";
import { either, sleep } from "./signal";
import { sound } from "./sound";

export type MatchServices = {
  fetch: () => Promise<MatchView>;
  start: () => Promise<MatchView>;
  submit: (letters: readonly string[]) => Promise<MatchView>;
  /** Shows the others the row you are typing. `row` counts your attempts so far. */
  draft: (row: number, letters: readonly string[]) => Promise<void>;
  react: (emoji: string) => Promise<MatchView>;
  /** Starts the follow-up of this finished match as its host, or joins the one the host started. Returns the follow-up. */
  rematch: () => Promise<MatchView>;
  /** Joins another match by code. */
  join: (code: string) => Promise<MatchView>;
  /** The host's lobby settings. */
  configure: (timeLimitSeconds: number, maxAttempts: number) => Promise<MatchView>;
  /** The host removes a player from the lobby. */
  kick: (playerId: string) => Promise<MatchView>;
  /** Tells the server you left this match's screen. */
  leave: () => Promise<void>;
};

export type MatchHooks = {
  onHome: () => void;
  /** Moves on to another match, such as the follow-up. */
  onEnter: (view: MatchView) => void;
  /** Invites others to this match. Resolves to what to tell the player, or null. Null where there is no way. */
  invite: (() => Promise<string | null>) | null;
};

export const POLL_MS = 2000;
/** Faster while the match is played, so the rows others are typing show as they type. */
export const PLAYING_POLL_MS = 1000;
const LOW_TIME_MS = 60_000;
const AFTER_FINISH_MS = 900;
const WAITING_NOTE = "Várakozás a többiekre…";
const WATCHING_NOTE = "Nézőként figyeled a játékot";
/** Errors after which this screen has nothing left to show. */
const GONE = new Set(["MATCH_NOT_FOUND", "NOT_IN_MATCH", "KICKED"]);

/** A match only moves forward, so a response that arrives late never takes the screen back. */
const ORDER: Record<MatchStatus, number> = { LOBBY: 0, PLAYING: 1, FINISHED: 2 };

function boardOf(view: MatchView): Board {
  if (view.you === null) throw new InvalidResponse("this match has no board for you");
  return view.you;
}

/** The parts of the running-match screen that change with the view, so a poll redraws only these. */
type PlayingParts = {
  opponents: HTMLElement;
  spectators: HTMLElement;
  /** Your own board, played with the keyboard. Hidden while another player's board is on show. */
  own: HTMLElement;
  /** Another player's board, read only. */
  other: HTMLElement;
};

/**
 * Runs a match in root until signal aborts: the lobby, then the board with the other players' progress, then
 * the results. Polls the server every PLAYING_POLL_MS while the match is played and every POLL_MS otherwise,
 * until the screen is left. The countdown shows in clock.
 */
export function startMatch(root: HTMLElement, clock: HTMLElement, initial: MatchView, services: MatchServices, hooks: MatchHooks, signal: AbortSignal): void {
  let view = initial;
  let receivedAt = performance.now();
  /** Whose board the big board area shows: the one piece of state behind the clicks on cards and ranking rows. */
  let focus: Focus = OVERVIEW;
  let lobbyError = "";
  let starting = false;
  let rematchBusy = false;
  let rematchError = "";
  // You asked to play again before the host did: join the follow-up as soon as it appears.
  let rematchWaiting = false;
  let kickPending: string | null = null;
  // True from the guess that ends your game until its row has flipped, so the results never cut the reveal short.
  let finishing = false;
  let deferred: MatchView | null = null;
  let parts: PlayingParts | null = null;
  // What the current stage started, such as the keyboard listener of your board. Ends when the stage changes.
  let stageEnd = new AbortController();
  // The largest reaction id shown so far. What the first view already holds counts as shown.
  let lastReaction = freshReactions(initial.reactions, null).lastSeen;
  const stage = el("div", "match-stage");
  const bar = renderReactionBar((emoji) => void sendReaction(emoji), signal);
  const floats = createFloats(signal);
  root.replaceChildren(stage, bar.element, floats.element);
  const { invite } = hooks;
  let lobbyNote = "";
  const onInvite =
    invite === null
      ? null
      : () =>
          void invite().then(
            (message) => {
              lobbyNote = message ?? "";
              if (view.status === "LOBBY") redraw();
            },
            () => undefined,
          );
  const sendDraft = createDraftSender(services.draft, signal);
  // Leaving the screen, for home or for the next match, lets the server give up your seat or hand the host on.
  signal.addEventListener("abort", () => void services.leave().catch(() => undefined), { once: true });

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

  function setFocus(next: Focus): void {
    focus = next;
    redraw();
  }

  /** Runs one of the host's lobby actions and shows the lobby it returns, or why it failed. */
  function hostAction(request: () => Promise<MatchView>): void {
    lobbyError = "";
    request().then(apply, (error: unknown) => {
      if (error instanceof ApiError && GONE.has(error.code)) return leave(error.message);
      lobbyError = error instanceof ApiError ? error.message : "Nem sikerült. Próbáld újra.";
      if (!signal.aborted) redraw();
    });
  }

  function drawLobby(next: LobbyView): void {
    stage.replaceChildren(
      renderLobby(next, {
        starting,
        error: lobbyError,
        note: lobbyNote,
        kickPending,
        onInvite,
        onSettings: (timeLimitSeconds, maxAttempts) => hostAction(() => services.configure(timeLimitSeconds, maxAttempts)),
        onKickAsk: (playerId) => {
          kickPending = playerId;
          redraw();
        },
        onKick: (playerId) => {
          kickPending = null;
          hostAction(() => services.kick(playerId));
        },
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

  /** Builds the running-match screen: the other players beside or above the big board area. */
  function drawPlaying(next: PlayingView): void {
    const side = el("aside", "match-side");
    const opponents = el("div", "opponents-host");
    const spectators = el("p", "spectators");
    side.append(opponents, spectators);
    const own = el("div", "own-host");
    const other = el("div", "other-host");
    const column = el("div", "match-board");
    // On a wide screen the reactions belong under the board, not centered under the whole match.
    column.append(own, other, bar.element);
    const layout = el("div", "match-play");
    layout.append(side, column);
    stage.replaceChildren(layout);
    parts = { opponents, spectators, own, other };

    if (next.role === "PLAYER") {
      const play = startPlay(
        own,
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
          onType: sendDraft,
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
        either(signal, stageEnd.signal),
      );
      if (next.you.status !== "IN_PROGRESS") play.setNote(WAITING_NOTE);
    }
    drawPlayingParts(next);
  }

  /** Redraws what a poll can change: the cards, who is watching, and which board is on show. */
  function drawPlayingParts(next: PlayingView): void {
    if (parts === null) return;
    const shown = shownBoard(next, focus);
    const { wordLength, maxAttempts } = boardShape(next);
    parts.opponents.replaceChildren(
      renderOpponents({
        players: next.players,
        wordLength,
        maxAttempts,
        onFocus: seesAll(next) ? (key) => setFocus({ kind: "player", key }) : null,
        focusedKey: shown.kind === "player" ? shown.key : null,
      }),
    );
    parts.spectators.textContent = spectatorsLine(next.spectators);
    parts.own.hidden = shown.kind !== "own";
    const watching = next.role === "SPECTATOR" ? [el("p", "spectator-note", WATCHING_NOTE)] : [];
    parts.other.replaceChildren(
      ...(shown.kind === "player" ? [renderFocusedBoard(shown.player, shown.board, next.role === "PLAYER" ? { label: "↩ Saját táblám", onClick: () => setFocus(OVERVIEW) } : null)] : []),
      ...watching,
    );
  }

  /** Runs a request that ends in another match, and moves there. */
  function enter(request: () => Promise<MatchView>): void {
    rematchBusy = true;
    rematchError = "";
    redraw();
    request().then(
      (next) => {
        if (!signal.aborted) hooks.onEnter(next);
      },
      (error: unknown) => {
        rematchBusy = false;
        if (error instanceof ApiError && error.code === "WAITING_FOR_HOST") rematchWaiting = true;
        else rematchError = error instanceof ApiError ? error.message : "Nem sikerült. Próbáld újra.";
        if (!signal.aborted) redraw();
      },
    );
  }

  function drawResults(next: FinishedView): void {
    stage.replaceChildren(
      renderResults(next, focus, {
        focus: setFocus,
        leave: { label: "Vissza a főoldalra", onClick: hooks.onHome },
        rematch: { busy: rematchBusy, waiting: rematchWaiting, error: rematchError, create: () => enter(services.rematch), join: (code) => enter(() => services.join(code)) },
      }),
    );
  }

  /** Builds the screen for the view's status from scratch. */
  function draw(): void {
    stageEnd.abort();
    stageEnd = new AbortController();
    // Out of the running-match layout and back under the stage, unless that layout takes it again.
    root.insertBefore(bar.element, floats.element);
    switch (view.status) {
      case "LOBBY":
        drawLobby(view);
        break;
      case "PLAYING":
        drawPlaying(view);
        break;
      case "FINISHED":
        drawResults(view);
        if (isWinner(view.players)) {
          launchFireworks();
          sound.win();
        }
        break;
      default: {
        const _exhaustive: never = view;
        return _exhaustive;
      }
    }
  }

  /** Redraws what changed within the same status. */
  function redraw(): void {
    switch (view.status) {
      case "LOBBY":
        drawLobby(view);
        break;
      case "PLAYING":
        drawPlayingParts(view);
        break;
      case "FINISHED":
        drawResults(view);
        break;
      default: {
        const _exhaustive: never = view;
        return _exhaustive;
      }
    }
  }

  async function sendReaction(emoji: string): Promise<void> {
    try {
      apply(await services.react(emoji));
    } catch (error) {
      if (!(error instanceof ApiError)) return;
      if (error.code === "TOO_MANY_REACTIONS") bar.hint(error.message);
      else if (GONE.has(error.code)) leave(error.message);
      // Anything else is not worth interrupting the game for. The next tap tries again.
    }
  }

  function apply(next: MatchView): void {
    if (signal.aborted) return;
    // Reactions do not depend on the stage, so a response that is too old for the stage still carries new ones.
    const reactions = freshReactions(next.reactions, lastReaction);
    lastReaction = reactions.lastSeen;
    floats.show(reactions.fresh);
    if (ORDER[next.status] < ORDER[view.status]) return;
    if (next.status === "FINISHED" && finishing) {
      deferred = next;
      return;
    }
    const previous = view;
    view = next;
    receivedAt = performance.now();
    if (next.status === "FINISHED" && next.rematch !== null && rematchWaiting && !rematchBusy) {
      rematchWaiting = false;
      const followUp = next.rematch.code;
      enter(() => services.join(followUp));
      return;
    }
    drawClock();
    if (next.status !== previous.status) {
      focus = OVERVIEW;
      draw();
    } else if (stageKey(next) !== stageKey(previous)) {
      redraw();
    }
  }

  function leave(message: string): void {
    root.replaceChildren(el("p", "form-error", message), button("Vissza a főoldalra", "primary", hooks.onHome));
  }

  async function poll(): Promise<void> {
    while (!signal.aborted) {
      await sleep(view.status === "PLAYING" ? PLAYING_POLL_MS : POLL_MS, signal);
      if (signal.aborted) return;
      try {
        apply(await services.fetch());
      } catch (error) {
        if (error instanceof ApiError && GONE.has(error.code)) {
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
