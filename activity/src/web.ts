import { type AuthApi, authorizeUrl, type ExternalLogin, matchCallback, readCallback, savePending, takePending } from "./account";
import { ApiError, type Backend } from "./api";
import type { Screen } from "./app";

const SESSION_KEY = "szozsak.session";

/** The latest Android app, as the release workflow publishes it. */
export const ANDROID_APP_URL = "https://github.com/Rykee/szozsak/releases/latest/download/szozsak.apk";

/** The Android app's package, which an intent link names so that the phone opens the app, not a browser. */
const APP_PACKAGE = "com.deathscoffer.szozsak";

/** Whether the page runs in a browser on an Android phone, where the app can take over an invite. */
export function isAndroidBrowser(userAgent: string): boolean {
  return /Android/i.test(userAgent);
}

/**
 * Whether the page runs in an app's own browser, such as Messenger's or Instagram's, which opens links itself
 * instead of handing them to the app that owns them.
 */
export function isInAppBrowser(userAgent: string): boolean {
  return /; wv\)|FBAN|FBAV|FB_IAB|Instagram/.test(userAgent);
}

/**
 * A link that opens the match with this code in the Android app. In-app browsers such as Messenger's never hand
 * an ordinary link to the app, but they pass an intent link on to the phone. A phone without the app goes to
 * `fallback` instead: by default the app's download.
 */
export function appIntentUrl(origin: string, code: string, fallback: string = ANDROID_APP_URL): string {
  const { host } = new URL(origin);
  return `intent://${host}/?match=${encodeURIComponent(code)}#Intent;scheme=https;package=${APP_PACKAGE};S.browser_fallback_url=${encodeURIComponent(fallback)};end`;
}

/** Marks the page an in-app browser falls back to when the app did not open, so it does not try again. */
export const NO_APP_PARAM = "noapp";

/** Every provider sends the player back to the site's root. Each provider must list this address. */
export function redirectUri(origin: string): string {
  return `${origin}/`;
}

export function savedSession(storage: Storage): string | null {
  try {
    return storage.getItem(SESSION_KEY);
  } catch {
    return null;
  }
}

export function saveSession(storage: Storage, session: string | null): void {
  try {
    if (session === null) storage.removeItem(SESSION_KEY);
    else storage.setItem(SESSION_KEY, session);
  } catch {
    // Storage can be blocked. The session then lasts until the page closes.
  }
}

/** How the website starts: with which session, which match to open, and what to tell the player. */
export type WebStart = {
  session: string;
  /** A match code from an invite link, or from before a provider login. */
  match: string | null;
  /** True right after a provider login, so the account screen shows the result. */
  showAccount: boolean;
  notice: string | null;
};

/**
 * Finishes a provider login that is coming back, else keeps the saved session, else starts a guest.
 * A provider login made while signed in adds that login to the account.
 */
export async function startWebsite(auth: AuthApi, search: string, origin: string, storage: Storage, pendingStorage: Storage): Promise<WebStart> {
  const callback = readCallback(search);
  const saved = savedSession(storage);
  let match = new URLSearchParams(search).get("match");
  let notice: string | null = null;
  if (callback !== null) {
    const finished = matchCallback(callback, takePending(pendingStorage));
    if (finished !== null) {
      match = finished.pending.match;
      try {
        const signedIn = await auth.external(finished.pending.provider, finished.code, redirectUri(origin), saved);
        saveSession(storage, signedIn.session);
        return { session: signedIn.session, match, showAccount: match === null, notice: null };
      } catch (error) {
        notice = error instanceof ApiError ? error.message : "A bejelentkezés nem sikerült. Próbáld újra.";
      }
    } else if (callback.kind === "code") {
      notice = "A bejelentkezés nem sikerült. Próbáld újra.";
    }
  }
  if (saved !== null) return { session: saved, match, showAccount: notice !== null, notice };
  const guest = await auth.guest();
  saveSession(storage, guest.session);
  return { session: guest.session, match, showAccount: notice !== null, notice };
}

/**
 * The screen the website opens with: the account after a login, the match from an invite, else the match the
 * player's page closed in, else home. On an Android phone an invite may belong in the app, so the browser joins
 * it only once the player says so, unless they are already in it.
 */
export async function firstScreen(start: WebStart, android: boolean, backend: Pick<Backend, "currentMatch" | "joinMatch">): Promise<Screen> {
  if (start.match === null && (start.showAccount || start.notice !== null)) return { kind: "account", notice: start.notice };
  const current = await backend.currentMatch().catch(() => null);
  if (current !== null && (start.match === null || start.match === current.code)) return { kind: "match", view: current };
  if (start.match === null) return { kind: "home" };
  if (android) return { kind: "open-in-app", code: start.match };
  const joined = await backend.joinMatch(start.match).catch(() => null);
  return joined === null ? { kind: "home" } : { kind: "match", view: joined };
}

/** Leaves for the provider's login page, remembering where to come back to. */
export function leaveForProvider(provider: ExternalLogin, clientId: string, match: string | null, origin: string, pendingStorage: Storage): void {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  const state = Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
  savePending(pendingStorage, { state, provider, match });
  window.location.assign(authorizeUrl(provider, clientId, redirectUri(origin), state));
}

/** A link that opens the match with this code on the website, or in the Android app where it is installed. */
export function inviteLink(origin: string, code: string): string {
  return `${origin}${invitePath(code)}`;
}

/**
 * The address the page shows once it has started: the bare root, or the invite it was opened with. An in-app
 * browser's "open in browser" opens the address as it is now, so dropping the code there loses the invite.
 */
export function invitePath(code: string | null): string {
  return code === null ? "/" : `/?match=${encodeURIComponent(code)}`;
}

/**
 * Invites by link: the phone's share sheet where there is one, else the clipboard. Returns what to tell the
 * player, or null when the share sheet said it all.
 */
export async function shareInvite(origin: string, code: string): Promise<string | null> {
  const url = inviteLink(origin, code);
  if (typeof navigator.share === "function") {
    try {
      await navigator.share({ title: "Szózsák", text: `Gyere, játsszunk Szózsákot! Kód: ${code}`, url });
      return null;
    } catch (error) {
      if (error instanceof DOMException && error.name === "AbortError") return null;
    }
  }
  await navigator.clipboard.writeText(url);
  return "Meghívó link kimásolva.";
}

/** Whether the page runs inside the Android app, which opens the site with an android-app:// referrer. */
export function insideAndroidApp(referrer: string, storage: Storage): boolean {
  const key = "szozsak.android-app";
  try {
    if (referrer.startsWith("android-app://")) storage.setItem(key, "1");
    return storage.getItem(key) === "1";
  } catch {
    return referrer.startsWith("android-app://");
  }
}
