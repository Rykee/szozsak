import { describe, expect, it } from "vitest";
import { ANSWER, board, finished, guessing, lobby, player, playing, watching } from "./match-fixtures";
import {
  boardCaption,
  boardShape,
  boardTitle,
  freshReactions,
  openMatchLabel,
  OVERVIEW,
  playerBoard,
  playerKeys,
  REACTION_EMOJIS,
  seesAll,
  shownBoard,
  spectatorsLine,
  stageKey,
  winnersLine,
} from "./match-logic";

describe("playerKeys", () => {
  it("keeps names as they are and numbers namesakes", () => {
    expect(playerKeys([player({ name: "Anna" }), player({ name: "Bence" }), player({ name: "Anna" }), player({ name: "Anna" })])).toEqual(["Anna", "Bence", "Anna#2", "Anna#3"]);
  });
});

describe("seesAll", () => {
  it("is false in a lobby and while you are still playing", () => {
    expect(seesAll(lobby())).toBe(false);
    expect(seesAll(playing([guessing("Anna")]))).toBe(false);
  });

  it("is true once your own game is over, won or lost", () => {
    expect(seesAll(playing([guessing("Anna")], board({ status: "WON", attemptsLeft: 0 })))).toBe(true);
    expect(seesAll(playing([guessing("Anna")], board({ status: "LOST", attemptsLeft: 0 })))).toBe(true);
  });

  it("is true for a spectator and for everyone when the match is finished", () => {
    expect(seesAll(watching([guessing("Anna")]))).toBe(true);
    expect(seesAll(finished([player({ name: "Anna" })]))).toBe(true);
  });
});

describe("shownBoard", () => {
  const anna = guessing("Anna");
  const bence = guessing("Bence", { letters: [["b", "e", "n", "c", "e"]] });
  const hidden = guessing("Cili", { letters: null });
  const mine = guessing("Márk", { you: true });
  const over = board({ status: "WON", attemptsLeft: 0, answer: ANSWER });

  it("is your own board for a player who is still playing, whatever they click", () => {
    const view = playing([mine, anna]);
    expect(shownBoard(view, OVERVIEW)).toEqual({ kind: "own" });
    expect(shownBoard(view, { kind: "player", key: "Anna" })).toEqual({ kind: "own" });
  });

  it("shows the focused player's real board once your own game is over", () => {
    const shown = shownBoard(playing([mine, bence], over, ANSWER), { kind: "player", key: "Bence" });
    if (shown.kind !== "player") throw new Error("expected a player's board");
    expect(shown.player.name).toBe("Bence");
    expect(shown.key).toBe("Bence");
    expect(shown.board.attempts).toEqual([{ letters: ["b", "e", "n", "c", "e"], marks: ["GREEN", "GREY", "YELLOW", "GREY", "GREY"] }]);
    expect(shown.board.answer).toEqual(ANSWER);
  });

  it("returns to your own board when you pick overview, or the focus is unknown or unreadable", () => {
    const view = playing([mine, bence, hidden], over, ANSWER);
    expect(shownBoard(view, OVERVIEW)).toEqual({ kind: "own" });
    expect(shownBoard(view, { kind: "player", key: "Nobody" })).toEqual({ kind: "own" });
    expect(shownBoard(view, { kind: "player", key: "Cili" })).toEqual({ kind: "own" });
  });

  it("starts a spectator on the first readable player and follows their clicks", () => {
    const view = watching([hidden, anna, bence]);
    const first = shownBoard(view, OVERVIEW);
    expect(first.kind === "player" && first.player.name).toBe("Anna");
    const second = shownBoard(view, { kind: "player", key: "Bence" });
    expect(second.kind === "player" && second.player.name).toBe("Bence");
  });

  it("tells namesakes apart by their key", () => {
    const view = watching([guessing("Anna"), guessing("Anna", { letters: [["x", "y", "z", "w", "v"]] })]);
    const second = shownBoard(view, { kind: "player", key: "Anna#2" });
    expect(second.kind === "player" && second.board.attempts[0]?.letters).toEqual(["x", "y", "z", "w", "v"]);
  });

  it("has nothing to show a spectator when no board is readable, or in a lobby", () => {
    expect(shownBoard(watching([hidden]), OVERVIEW)).toEqual({ kind: "empty" });
    expect(shownBoard(lobby([mine]), OVERVIEW)).toEqual({ kind: "empty" });
  });

  it("shows the ranking once the match is finished, and any row's board when asked", () => {
    const view = finished([
      player({ name: "Anna", letters: [["a", "b", "c", "d", "e"]], marks: [["GREY", "GREY", "GREY", "GREY", "GREY"]] }),
      player({ name: "Márk", you: true, letters: [["t", "o", "r", "n", "a"]], marks: [["GREEN", "GREEN", "GREEN", "GREEN", "GREEN"]] }),
    ]);
    expect(shownBoard(view, OVERVIEW)).toEqual({ kind: "ranking" });
    expect(shownBoard(view, { kind: "player", key: "Nobody" })).toEqual({ kind: "ranking" });
    const own = shownBoard(view, { kind: "player", key: "Márk" });
    expect(own.kind === "player" && own.player.you).toBe(true);
  });
});

describe("boardShape", () => {
  it("reads your own board", () => {
    expect(boardShape(playing([], board({ wordLength: 4, maxAttempts: 7 })))).toEqual({ wordLength: 4, maxAttempts: 7 });
  });

  it("gives a spectator the answer's length and the standard six attempts", () => {
    expect(boardShape(watching([guessing("Anna")]))).toEqual({ wordLength: 5, maxAttempts: 6 });
  });
});

describe("playerBoard", () => {
  it("is null while the letters are hidden", () => {
    expect(playerBoard(guessing("Anna", { letters: null }), { wordLength: 5, maxAttempts: 6 }, null)).toBeNull();
  });

  it("builds a board from the letters and marks", () => {
    const built = playerBoard(guessing("Anna"), { wordLength: 5, maxAttempts: 6 }, null);
    expect(built).toMatchObject({ status: "IN_PROGRESS", attemptsLeft: 5, wordLength: 5, maxAttempts: 6 });
    expect(built?.attempts).toHaveLength(1);
    expect(playerBoard(player({ letters: [], status: "LOST" }), { wordLength: 5, maxAttempts: 6 }, ANSWER)).toMatchObject({ attemptsLeft: 0, answer: ANSWER });
  });
});

describe("board texts", () => {
  it("titles your board and other players' boards", () => {
    expect(boardTitle(player({ you: true }))).toBe("A te táblád");
    expect(boardTitle(player({ name: "Anna" }))).toBe("Anna táblája");
  });

  it("describes how a player's game went", () => {
    expect(boardCaption(player({ attempts: 4, solvedInMs: 83000 }))).toBe("Megoldotta 4 tippből · 1:23");
    expect(boardCaption(player({ you: true, attempts: 4, solvedInMs: null }))).toBe("Megoldottad 4 tippből");
    expect(boardCaption(player({ status: "LOST" }))).toBe("Nem találta ki");
    expect(boardCaption(player({ status: "LOST", you: true }))).toBe("Nem találtad ki");
    expect(boardCaption(guessing("Anna"))).toBe("Még tippel · 1 tipp");
    expect(boardCaption(guessing("Anna", { attempts: 0 }))).toBe("Még nem tippelt");
  });
});

describe("winnersLine", () => {
  it("names one winner, several tied winners, or nobody", () => {
    expect(winnersLine([player({ name: "Anna", place: 1 }), player({ name: "Bence", place: 2 })])).toBe("Nyertes: Anna");
    expect(winnersLine([player({ name: "Anna", place: 1 }), player({ name: "Bence", place: 1 })])).toBe("Nyertesek: Anna, Bence");
    expect(winnersLine([player({ name: "Anna", place: null, status: "LOST" })])).toBe("Senki sem találta ki a szót.");
  });
});

describe("freshReactions", () => {
  const first = { id: 41, name: "Bob", emoji: "😂" };
  const second = { id: 42, name: "Anna", emoji: "🔥" };

  it("shows nothing on the first view, only remembers the newest id", () => {
    expect(freshReactions([first, second], null)).toEqual({ fresh: [], lastSeen: 42 });
    expect(freshReactions([], null)).toEqual({ fresh: [], lastSeen: 0 });
  });

  it("shows only the reactions above the largest id seen", () => {
    expect(freshReactions([first, second], 41)).toEqual({ fresh: [second], lastSeen: 42 });
  });

  it("never shows a reaction twice, however often the server repeats it", () => {
    let seen: number | null = null;
    const shown: number[] = [];
    for (const batch of [[first], [first, second], [first, second], [second], []]) {
      const step = freshReactions(batch, seen);
      seen = step.lastSeen;
      shown.push(...step.fresh.map((reaction) => reaction.id));
    }
    expect(shown).toEqual([42]);
    expect(seen).toBe(42);
  });

  it("keeps the largest id when the list shrinks to nothing", () => {
    expect(freshReactions([], 42)).toEqual({ fresh: [], lastSeen: 42 });
  });

  it("lists the eight emoji in the server's order", () => {
    expect(REACTION_EMOJIS).toEqual(["👏", "😂", "😮", "😱", "🔥", "💀", "🤯", "😭"]);
  });
});

describe("stageKey", () => {
  it("ignores the countdown and the reactions, which change on every poll", () => {
    const view = playing([guessing("Anna")]);
    expect(stageKey({ ...view, remainingMs: 1000, reactions: [{ id: 1, name: "Bob", emoji: "🔥" }] })).toBe(stageKey(view));
  });

  it("changes when anyone's progress, a spectator or the rematch changes", () => {
    const view = playing([guessing("Anna")]);
    expect(stageKey(playing([guessing("Anna", { attempts: 2 })]))).not.toBe(stageKey(view));
    expect(stageKey({ ...view, spectators: [{ name: "Dani", you: false }] })).not.toBe(stageKey(view));
    const done = finished([player({ name: "Anna" })]);
    expect(stageKey({ ...done, rematch: { code: "R2D2X", hostName: "Anna" } })).not.toBe(stageKey(done));
  });
});

describe("spectatorsLine", () => {
  it("lists who watches and marks you", () => {
    expect(spectatorsLine([])).toBe("");
    expect(
      spectatorsLine([
        { name: "Dani", you: false },
        { name: "Réka", you: true },
      ]),
    ).toBe("Nézők: Dani, Réka (te)");
  });
});

describe("openMatchLabel", () => {
  it("offers to join a lobby", () => {
    expect(openMatchLabel({ code: "K7M2Q", hostName: "Alíz", status: "LOBBY", players: 3 })).toEqual({ title: "Alíz játéka", detail: "3 játékos", action: "Csatlakozás" });
  });

  it("offers to watch a running match", () => {
    expect(openMatchLabel({ code: "K7M2Q", hostName: "Alíz", status: "PLAYING", players: 4 })).toEqual({ title: "Alíz játéka", detail: "4 játékos · folyamatban", action: "Nézőként csatlakozás" });
  });
});
