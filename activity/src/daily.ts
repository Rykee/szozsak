import { ApiError } from "./api";
import { launchFireworks } from "./fireworks";
import type { GameView, Stats } from "./game";
import { startPlay } from "./play";
import { openResults } from "./results";
import { sound } from "./sound";

export type DailyServices = {
  submit: (puzzleNumber: number, letters: readonly string[]) => Promise<GameView>;
  reload: () => Promise<GameView>;
  stats: () => Promise<Stats>;
};

export type DailyControls = {
  /** Opens the results window with fresh stats. */
  showResults: () => void;
};

/** Runs the daily game in root until signal aborts: the board, then fireworks and the stats window at the end. */
export function startDaily(root: HTMLElement, initial: GameView, services: DailyServices, signal: AbortSignal): DailyControls {
  let game = initial;

  function showResults(): void {
    services.stats().then(
      (stats) => {
        if (!signal.aborted) openResults(game, stats);
      },
      () => play.say("Nem sikerült betölteni a statisztikát."),
    );
  }

  const play = startPlay(
    root,
    game,
    {
      submit: async (letters) => {
        try {
          game = await services.submit(game.puzzleNumber, letters);
        } catch (error) {
          // The board reloads on GAME_OVER and shows the message.
          if (error instanceof ApiError && error.code === "PUZZLE_EXPIRED") throw new ApiError(error.status, "GAME_OVER", "Új nap, új feladvány!");
          throw error;
        }
        return game;
      },
      reload: async () => {
        game = await services.reload();
        return game;
      },
      onFinish: () => {
        if (game.status === "WON") {
          launchFireworks();
          sound.win();
        } else {
          sound.lose();
        }
        window.setTimeout(() => {
          if (!signal.aborted) showResults();
        }, game.status === "WON" ? 1400 : 600);
      },
    },
    signal,
  );
  if (game.status !== "IN_PROGRESS") showResults();
  return { showResults };
}
