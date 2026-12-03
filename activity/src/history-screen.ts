import { ApiError } from "./api";
import { renderBoard, renderWord } from "./board";
import { button, el } from "./dom";
import {
  appendPage,
  dailyBoard,
  dailyCaption,
  dailyCursor,
  dailyRowText,
  formatDay,
  type DailyHistoryItem,
  type HistoryRowText,
  matchCursor,
  matchRowText,
  type MatchHistoryItem,
  type Page,
} from "./history";

export type HistoryTab = "matches" | "daily";

export type HistoryServices = {
  matches: (before: string | null) => Promise<Page<MatchHistoryItem>>;
  daily: (before: number | null) => Promise<Page<DailyHistoryItem>>;
};

/** Opening a row leaves the history screen. Opening a match asks the server for it, so it can fail. */
export type HistoryHooks = {
  openMatch: (code: string) => Promise<void>;
  openDaily: (item: DailyHistoryItem) => void;
};

type ListOptions<T> = {
  /** Loads the page after the items shown so far. */
  load: (items: readonly T[]) => Promise<Page<T>>;
  keyOf: (item: T) => string | number;
  words: (item: T, now: Date) => HistoryRowText;
  open: (item: T) => Promise<void> | void;
  empty: string;
};

type HistoryList = {
  element: HTMLElement;
  /** Loads the first page, once. */
  ensureLoaded: () => void;
};

/** One tab's list: pages in on demand, and keeps what it has loaded while the screen is open. */
function createList<T>(options: ListOptions<T>, signal: AbortSignal): HistoryList {
  const element = el("div", "history-list");
  let page: Page<T> = { items: [], more: false };
  let loaded = false;
  let loading = false;
  let opening = false;
  let loadFailed = false;
  let error = "";

  function failureOf(failure: unknown, fallback: string): string {
    return failure instanceof ApiError ? failure.message : fallback;
  }

  function openRow(item: T): void {
    if (opening) return;
    opening = true;
    error = "";
    Promise.resolve(options.open(item)).then(
      () => undefined,
      (failure: unknown) => {
        opening = false;
        error = failureOf(failure, "Nem sikerült megnyitni. Próbáld újra.");
        if (!signal.aborted) draw();
      },
    );
  }

  /** The note or button under the rows: loading, nothing here, or the way to the next page. */
  function footer(): HTMLElement | null {
    if (loading && !loaded) return el("p", "history-note", "Betöltés…");
    if (loaded && page.items.length === 0) return el("p", "history-note", options.empty);
    if (!page.more && !loadFailed) return null;
    const next = button(loading ? "Betöltés…" : loadFailed ? "Újra" : "Továbbiak", "primary secondary history-more", () => void more());
    next.disabled = loading;
    return next;
  }

  function draw(): void {
    const now = new Date();
    const rows = page.items.map((item) => {
      const words = options.words(item, now);
      const row = button("", "history-row", () => openRow(item));
      row.append(el("span", "history-title", words.title), el("span", "history-outcome", words.outcome), el("span", "history-detail", words.detail));
      return row;
    });
    const failure = el("p", "form-error", error);
    failure.setAttribute("role", "alert");
    const end = footer();
    element.replaceChildren(...rows, failure, ...(end === null ? [] : [end]));
  }

  async function more(): Promise<void> {
    if (loading) return;
    loading = true;
    loadFailed = false;
    error = "";
    draw();
    try {
      const next = await options.load(page.items);
      if (signal.aborted) return;
      page = appendPage(page, next, options.keyOf);
      loaded = true;
    } catch (failure) {
      if (signal.aborted) return;
      loadFailed = true;
      error = failureOf(failure, "Nem sikerült betölteni a listát.");
    }
    loading = false;
    draw();
  }

  draw();
  return {
    element,
    ensureLoaded: () => {
      if (!loaded && !loading) void more();
    },
  };
}

const TAB_LABELS: Record<HistoryTab, string> = { matches: "Többjátékos", daily: "Napi" };

/**
 * The history screen: finished multiplayer matches and past daily puzzles, newest first, 20 to a page. Each tab
 * loads when first shown and keeps its list while the screen is open.
 */
export function startHistory(root: HTMLElement, initialTab: HistoryTab, services: HistoryServices, hooks: HistoryHooks, signal: AbortSignal): void {
  let tab = initialTab;
  const lists: Record<HistoryTab, HistoryList> = {
    matches: createList<MatchHistoryItem>(
      {
        load: (items) => services.matches(matchCursor(items)),
        keyOf: (item) => item.code,
        words: matchRowText,
        open: (item) => hooks.openMatch(item.code),
        empty: "Még nem fejeztél be többjátékos játékot.",
      },
      signal,
    ),
    daily: createList<DailyHistoryItem>(
      {
        load: (items) => services.daily(dailyCursor(items)),
        keyOf: (item) => item.puzzleNumber,
        words: dailyRowText,
        open: (item) => hooks.openDaily(item),
        empty: "Még nem játszottál napi feladványt.",
      },
      signal,
    ),
  };

  const tabs = el("div", "tabs");
  tabs.setAttribute("role", "tablist");
  const tabButtons = (Object.keys(TAB_LABELS) as HistoryTab[]).map((name) => {
    const tabButton = button(TAB_LABELS[name], "tab", () => select(name));
    tabButton.setAttribute("role", "tab");
    return { name, tabButton };
  });
  tabs.append(...tabButtons.map(({ tabButton }) => tabButton));

  const screen = el("div", "history");
  screen.append(el("h2", "history-heading", "Korábbi játékok"), tabs, lists.matches.element, lists.daily.element);
  root.replaceChildren(screen);

  function select(next: HistoryTab): void {
    tab = next;
    for (const { name, tabButton } of tabButtons) {
      tabButton.setAttribute("aria-selected", String(name === tab));
      tabButton.classList.toggle("tab--active", name === tab);
      lists[name].element.hidden = name !== tab;
    }
    lists[tab].ensureLoaded();
  }
  select(tab);
}

/** A past daily puzzle, read only: its day, the board with its letters and colors, the answer, and the way back. */
export function renderPastDaily(item: DailyHistoryItem, back: () => void): HTMLElement {
  const root = el("div", "finished");
  root.append(el("h2", "finished-title", `#${item.puzzleNumber} · ${formatDay(item.date, new Date())}`));
  root.append(renderBoard(dailyBoard(item), { current: [], revealRow: null, shake: false }), el("p", "status", dailyCaption(item)));
  root.append(el("p", "finished-label", "A megfejtés"), renderWord(item.answer.letters), button("Vissza a listához", "primary", back));
  return root;
}
