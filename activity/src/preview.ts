/**
 * Dev-only page (vite dev, /preview.html) that runs the real game screen against an in-memory game,
 * so the UI can be tried outside Discord. The production build includes only index.html.
 */
import "./style.css";
import { ApiError } from "./api";
import type { GameView, Mark } from "./game";
import { startPlay } from "./play";
import { statsButton } from "./header";

// ?answer=a|sz|t|a|l picks the answer; the default is torna.
const answer = (new URLSearchParams(window.location.search).get("answer") ?? "t|o|r|n|a").split("|");

function score(guess: readonly string[]): Mark[] {
  const marks: Mark[] = guess.map((letter, i) => (letter === answer[i] ? "GREEN" : "GREY"));
  const left = answer.filter((letter, i) => guess[i] !== letter);
  guess.forEach((letter, i) => {
    const at = left.indexOf(letter);
    if (marks[i] !== "GREEN" && at >= 0) {
      marks[i] = "YELLOW";
      left.splice(at, 1);
    }
  });
  return marks;
}

let game: GameView = { puzzleNumber: 3, wordLength: 5, maxAttempts: 6, status: "IN_PROGRESS", attemptsLeft: 6, attempts: [], answer: null };

const app = document.querySelector<HTMLElement>("#app");
if (app !== null) {
  const header = document.createElement("header");
  header.innerHTML = `<img class="logo" src="/icon-192.png" alt="" width="44" height="44"><h1>Szózsák</h1><span class="puzzle-number">#3</span>`;
  const body = document.createElement("section");
  body.className = "screen";
  app.replaceChildren(header, body);
  const controls = startPlay(body, game, {
    submit: async (_number, letters) => {
      if (letters.join("") === "xxxxx") throw new ApiError(422, "NOT_IN_WORD_LIST", "Nincs ilyen szó a szólistában.");
      const marks = score(letters);
      const attempts = [...game.attempts, { letters: [...letters], marks }];
      const won = marks.every((mark) => mark === "GREEN");
      const status = won ? "WON" : attempts.length === 6 ? "LOST" : "IN_PROGRESS";
      game = { ...game, attempts, status, attemptsLeft: status === "IN_PROGRESS" ? 6 - attempts.length : 0, answer: status === "IN_PROGRESS" ? null : { word: answer.join(""), letters: answer } };
      return game;
    },
    reload: async () => game,
    stats: async () => ({ played: 12, wins: 10, winRate: 83, currentStreak: 4, longestStreak: 6 }),
  });
  header.append(statsButton(controls.showResults));
}
