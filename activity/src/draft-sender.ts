import { sleep } from "./signal";

/** The gap between two drafts sent, so fast typing does not flood the server. */
export const DRAFT_GAP_MS = 150;

type Draft = { row: number; letters: readonly string[] };

/**
 * Sends the row being typed, one request at a time: while one is on its way, only the newest draft waits, and
 * a draft equal to the last one sent is skipped. A failed send is dropped, because the next key sends again.
 */
export function createDraftSender(send: (row: number, letters: readonly string[]) => Promise<void>, signal: AbortSignal, gapMs = DRAFT_GAP_MS): (row: number, letters: readonly string[]) => void {
  let waiting: Draft | null = null;
  let lastSent = "";
  let running = false;

  async function drain(): Promise<void> {
    running = true;
    while (waiting !== null && !signal.aborted) {
      const draft = waiting;
      waiting = null;
      const key = JSON.stringify(draft);
      if (key === lastSent) continue;
      try {
        await send(draft.row, draft.letters);
        lastSent = key;
      } catch {
        // The row shows again with the next key.
      }
      await sleep(gapMs, signal);
    }
    running = false;
  }

  return (row, letters) => {
    waiting = { row, letters: [...letters] };
    if (!running) void drain();
  };
}
