import { ApiError } from "./api";
import { button, el } from "./dom";
import { dailyRowText, type DailyEntry, type LeaderboardRowText, type LeaderboardTab, matchRowText, type MatchEntry, type Standings } from "./leaderboard";

export type LeaderboardServices = {
  daily: () => Promise<Standings<DailyEntry>>;
  matches: () => Promise<Standings<MatchEntry>>;
};

type Board = {
  element: HTMLElement;
  /** Loads the board, once. */
  ensureLoaded: () => void;
};

const PODIUM = 3;

function row(words: LeaderboardRowText, entry: { place: number; you: boolean }): HTMLElement {
  const { you } = entry;
  const item = el("li", "leader-row");
  item.classList.toggle("leader-row--you", you);
  item.classList.toggle("leader-row--podium", entry.place <= PODIUM);
  const who = el("div", "leader-who");
  who.append(el("span", "leader-name", you ? `${words.name} (te)` : words.name), el("span", "leader-detail", words.detail));
  const score = el("div", "leader-score");
  score.append(el("span", "leader-score-value", words.score), el("span", "leader-score-label", words.scoreLabel));
  item.append(el("span", "leader-place", words.place), who, score);
  return item;
}

function createBoard<E extends { place: number; you: boolean }>(load: () => Promise<Standings<E>>, words: (entry: E) => LeaderboardRowText, empty: string, rule: string, signal: AbortSignal): Board {
  const element = el("div", "leader-board");
  let state: "idle" | "loading" | "loaded" | "failed" = "idle";

  function show(standings: Standings<E>): void {
    if (standings.entries.length === 0) {
      element.replaceChildren(el("p", "history-note", empty));
      return;
    }
    const list = el("ol", "leader-list");
    list.append(...standings.entries.map((entry) => row(words(entry), entry)));
    if (standings.you !== null) list.append(el("li", "leader-gap", "…"), row(words(standings.you), standings.you));
    element.replaceChildren(list, el("p", "leader-rule", rule));
  }

  async function fetchBoard(): Promise<void> {
    state = "loading";
    element.replaceChildren(el("p", "history-note", "Betöltés…"));
    try {
      const standings = await load();
      if (signal.aborted) return;
      state = "loaded";
      show(standings);
    } catch (failure) {
      if (signal.aborted) return;
      state = "failed";
      const message = el("p", "form-error", failure instanceof ApiError ? failure.message : "Nem sikerült betölteni a ranglistát.");
      message.setAttribute("role", "alert");
      element.replaceChildren(message, button("Újra", "primary secondary history-more", () => void fetchBoard()));
    }
  }

  return {
    element,
    ensureLoaded: () => {
      if (state === "idle") void fetchBoard();
    },
  };
}

const TAB_LABELS: Record<LeaderboardTab, string> = { daily: "Napi", matches: "Többjátékos" };

/** Everyone's records in two tabs, each loaded when first shown. */
export function startLeaderboard(root: HTMLElement, initialTab: LeaderboardTab, services: LeaderboardServices, signal: AbortSignal): void {
  const boards: Record<LeaderboardTab, Board> = {
    daily: createBoard(services.daily, dailyRowText, "Még senki nem fejezett be napi feladványt.", "Az áll előrébb, aki több napi feladványt fejtett meg. Egyenlő számnál az, aki átlagosan kevesebb tippből találta ki őket.", signal),
    matches: createBoard(services.matches, matchRowText, "Még nincs befejezett többjátékos játék.", "Győzelemnek az első hely számít, ha legalább ketten játszottak. Egyenlő számú győzelemnél az áll előrébb, aki kevesebb játékból szerezte őket.", signal),
  };

  const tabs = el("div", "tabs");
  tabs.setAttribute("role", "tablist");
  const tabButtons = (Object.keys(TAB_LABELS) as LeaderboardTab[]).map((name) => {
    const tabButton = button(TAB_LABELS[name], "tab", () => select(name));
    tabButton.setAttribute("role", "tab");
    return { name, tabButton };
  });
  tabs.append(...tabButtons.map(({ tabButton }) => tabButton));

  const screen = el("div", "history");
  screen.append(el("h2", "history-heading", "Ranglista"), tabs, boards.daily.element, boards.matches.element);
  root.replaceChildren(screen);

  function select(tab: LeaderboardTab): void {
    for (const { name, tabButton } of tabButtons) {
      tabButton.setAttribute("aria-selected", String(name === tab));
      tabButton.classList.toggle("tab--active", name === tab);
      boards[name].element.hidden = name !== tab;
    }
    boards[tab].ensureLoaded();
  }
  select(initialTab);
}
