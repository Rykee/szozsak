/**
 * The player's own zoom on top of the automatic sizing in style.css: Ctrl+wheel or a trackpad pinch, and
 * Ctrl+plus, Ctrl+minus and Ctrl+0 as in a browser. The page is sized in rem, so the zoom scales the root
 * font size through --zoom. The choice is kept in localStorage where the page may use it.
 */
const STORAGE_KEY = "szozsak.zoom";
export const MIN_ZOOM = 0.6;
export const MAX_ZOOM = 2;
const KEY_STEP = 1.1;
/** How strongly a wheel delta zooms: about 15% per notch of a mouse wheel. */
const WHEEL_RATE = 0.0015;

export function clampZoom(zoom: number): number {
  if (!Number.isFinite(zoom)) return 1;
  return Math.round(Math.min(MAX_ZOOM, Math.max(MIN_ZOOM, zoom)) * 100) / 100;
}

/** The zoom after one wheel event: scrolling up zooms in. */
export function wheelZoom(zoom: number, deltaY: number): number {
  return clampZoom(zoom * Math.exp(-deltaY * WHEEL_RATE));
}

/** The zoom after a key, or null when the key does not zoom. */
export function keyZoom(zoom: number, key: string): number | null {
  switch (key) {
    case "+":
    case "=":
      return clampZoom(zoom * KEY_STEP);
    case "-":
      return clampZoom(zoom / KEY_STEP);
    case "0":
      return 1;
    default:
      return null;
  }
}

function readZoom(): number {
  try {
    return clampZoom(Number(window.localStorage.getItem(STORAGE_KEY) ?? "1"));
  } catch {
    return 1;
  }
}

/** Applies the saved zoom and listens for the zoom gestures for as long as the page is open. */
export function installZoom(root: HTMLElement): void {
  let zoom = readZoom();

  function apply(next: number): void {
    zoom = next;
    root.style.setProperty("--zoom", String(zoom));
    try {
      window.localStorage.setItem(STORAGE_KEY, String(zoom));
    } catch {
      // Storage can be blocked in an iframe. The zoom then lasts until the page closes.
    }
  }

  apply(zoom);
  window.addEventListener(
    "wheel",
    (event) => {
      if (!event.ctrlKey) return;
      event.preventDefault();
      apply(wheelZoom(zoom, event.deltaY));
    },
    { passive: false },
  );
  window.addEventListener("keydown", (event) => {
    if (!(event.ctrlKey || event.metaKey) || event.altKey) return;
    const next = keyZoom(zoom, event.key);
    if (next === null) return;
    event.preventDefault();
    apply(next);
  });
}
