import { renderBoard } from "./board";
import { el } from "./dom";
import type { Attempt, Board, Mark } from "./game";
import { collapseLast, lettersOf, type Row, typeLetter } from "./input";
import { sleep } from "./signal";

/** One row of a demo: the keys typed, a space for the space bar, and the marks it gets when played, if it is. */
export type DemoRow = { keys: string; marks?: Mark[] };

/** A line of the guide, with a colored tile before it when it explains a mark. */
export type GuideLine = { text: string; mark?: Mark };

export type GuideSection = { title: string; lines: GuideLine[]; demo: DemoRow[] | null };

/** The same sections, lines and demos as the Android app's Guide.kt. */
export const GUIDE: GuideSection[] = [
  {
    title: "Találd ki a napi szót",
    lines: [
      { text: "Minden nap mindenki ugyanazt az ötbetűs szót kapja, és hat tippje van rá." },
      { text: "Minden tipp egy létező szó. Éjfélkor jön az új feladvány." },
    ],
    demo: null,
  },
  {
    title: "Mit jelentenek a színek?",
    lines: [
      { text: "Zöld: a betű jó helyen van.", mark: "GREEN" },
      { text: "Sárga: a betű benne van a szóban, de máshol.", mark: "YELLOW" },
      { text: "Szürke: a betű nincs benne a szóban.", mark: "GREY" },
      { text: "Itt a megfejtés CUKOR. A K benne van, csak máshol, az O és az R a helyén van." },
    ],
    demo: [
      { keys: "kapor", marks: ["YELLOW", "GREY", "GREY", "GREEN", "GREEN"] },
      { keys: "cukor", marks: ["GREEN", "GREEN", "GREEN", "GREEN", "GREEN"] },
    ],
  },
  {
    title: "Magyar betűk",
    lines: [
      { text: "A cs, dz, dzs, gy, ly, ny, sz, ty és zs egy betűnek számít, és egy mezőbe kerül." },
      { text: "Gépeld be a két betűt, majd nyomj szóközt: az s és a z összeolvad, és sz lesz belőle." },
      { text: "Ha elfelejted a szóközt, az sem baj: ha több betűt írsz, mint amennyi elfér, a játék magától összevonja őket." },
    ],
    demo: [{ keys: "asz tal" }, { keys: "asztal" }],
  },
  {
    title: "Dupla betűk",
    lines: [
      { text: "Két egyforma betű, például sz és sz, egy széles mezőbe kerül: ssz. Ez két betűnek számít." },
      { text: "Írd be mindkettőt, és nyomj még egy szóközt." },
    ],
    demo: [{ keys: "visz sz  a" }],
  },
  {
    title: "Többjátékos játék",
    lines: [
      { text: "Indíts egy új játékot, és küldd el a kódját a többieknek, vagy csatlakozz valaki más kódjával." },
      { text: "A házigazda beállítja az időkorlátot és a tippek számát, aztán indul a játék." },
      { text: "Mindenki ugyanazt a szót kapja. Az nyer, aki a legkevesebb tippből kitalálja, egyenlő tippszámnál a gyorsabb." },
    ],
    demo: null,
  },
];

const WORD_LENGTH = 5;
const KEY_MS = 320;
const SPACE_MS = 700;
const REVEAL_STEP_MS = 300;
const REVEAL_TILE_MS = 500;
const AFTER_REVEAL_MS = 900;
const HOLD_MS = 1400;
const END_MS = 2200;

/** One picture of a demo: the board, the row being typed, the row flipping over, and the key just pressed. */
export type DemoFrame = { board: Board; current: Row; revealRow: number | null; key: string | null; ms: number };

/**
 * Plays a demo's keys through the game's own typing rules, one frame per key and one for each played row. A row
 * without marks is typed and then cleared, so the next one is typed again on the same line.
 */
export function demoFrames(demo: readonly DemoRow[]): DemoFrame[] {
  const frames: DemoFrame[] = [];
  const attempts: Attempt[] = [];
  const rows = Math.max(1, demo.filter((row) => row.marks !== undefined).length);
  const board = (): Board => ({
    wordLength: WORD_LENGTH,
    maxAttempts: rows,
    status: "IN_PROGRESS",
    attemptsLeft: rows - attempts.length,
    attempts: [...attempts],
    answer: null,
  });
  for (const row of demo) {
    let current: Row = [];
    for (const key of row.keys) {
      const before = current;
      current = key === " " ? collapseLast(current) : (typeLetter(current, key, WORD_LENGTH) ?? current);
      const label = key === " " ? "Szóköz" : current.length > before.length ? null : "Magától összeolvad";
      frames.push({ board: board(), current, revealRow: null, key: label, ms: label === null ? KEY_MS : SPACE_MS });
    }
    if (row.marks !== undefined) {
      attempts.push({ letters: lettersOf(current), marks: row.marks });
      const flip = (WORD_LENGTH - 1) * REVEAL_STEP_MS + REVEAL_TILE_MS;
      frames.push({ board: board(), current: [], revealRow: attempts.length - 1, key: null, ms: flip + AFTER_REVEAL_MS });
    } else {
      const typed = frames.at(-1);
      if (typed !== undefined) typed.ms = Math.max(typed.ms, HOLD_MS);
    }
  }
  const last = frames.at(-1);
  if (last !== undefined) last.ms = Math.max(last.ms, END_MS);
  return frames;
}

/** A demo that loops until signal aborts. With reduced motion it shows only its last picture. */
async function playDemo(target: HTMLElement, frames: readonly DemoFrame[], signal: AbortSignal): Promise<void> {
  const draw = (frame: DemoFrame): void => {
    const hint = el("span", frame.key === null ? "guide-key" : "guide-key guide-key--shown", frame.key ?? "");
    target.replaceChildren(renderBoard(frame.board, { current: frame.current, revealRow: frame.revealRow, shake: false }), hint);
  };
  const last = frames.at(-1);
  if (last === undefined) return;
  if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
    draw({ ...last, revealRow: null });
    return;
  }
  while (!signal.aborted) {
    for (const frame of frames) {
      if (signal.aborted) return;
      draw(frame);
      await sleep(frame.ms, signal);
    }
  }
}

/** The how-to-play screen. Its demos stop when signal aborts. */
export function renderGuide(root: HTMLElement, signal: AbortSignal): void {
  const guide = el("div", "guide");
  guide.append(el("h2", "guide-title", "Hogyan játssz?"));
  for (const section of GUIDE) {
    const part = el("section", "guide-section");
    part.append(el("h3", "guide-heading", section.title));
    for (const line of section.lines) {
      const paragraph = el("p", "guide-line");
      if (line.mark !== undefined) paragraph.append(el("span", `guide-swatch tile--${line.mark.toLowerCase()}`));
      paragraph.append(line.text);
      part.append(paragraph);
    }
    if (section.demo !== null) {
      const demo = el("div", "guide-demo");
      demo.setAttribute("aria-hidden", "true");
      part.append(demo);
      void playDemo(demo, demoFrames(section.demo), signal);
    }
    guide.append(part);
  }
  root.replaceChildren(guide);
}
