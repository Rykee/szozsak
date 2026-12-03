/** Resolves after ms, or at once when signal aborts, so a loop that sleeps ends when its screen is left. */
export function sleep(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve) => {
    if (signal.aborted) {
      resolve();
      return;
    }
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

/** A signal that aborts when either of two does. AbortSignal.any is too new for some phones' webviews. */
export function either(first: AbortSignal, second: AbortSignal): AbortSignal {
  const both = new AbortController();
  if (first.aborted || second.aborted) both.abort();
  first.addEventListener("abort", () => both.abort(), { once: true });
  second.addEventListener("abort", () => both.abort(), { once: true });
  return both.signal;
}
