import { describe, expect, it } from "vitest";
import { lobby } from "./match-fixtures";
import type { MatchView } from "./match";
import { ANDROID_APP_URL, appIntentUrl, firstScreen, isAndroidBrowser, isInAppBrowser, type WebStart } from "./web";

describe("the screen the website opens with", () => {
  const start = (overrides: Partial<WebStart> = {}): WebStart => ({ session: "tok", match: null, showAccount: false, notice: null, ...overrides });
  const invited: MatchView = { ...lobby(), code: "ABCDE" };
  /** A server where the player's page closed in `current`, and which lets them join any match. */
  const server = (current: MatchView | null) => ({ currentMatch: async () => current, joinMatch: async (code: string) => ({ ...invited, code }) });

  it("is the match the page closed in, or home when there is none", async () => {
    expect(await firstScreen(start(), false, server(lobby()))).toEqual({ kind: "match", view: lobby() });
    expect(await firstScreen(start(), false, server(null))).toEqual({ kind: "home" });
  });

  it("is home when the server cannot say which match that is", async () => {
    const unreachable = { ...server(null), currentMatch: () => Promise.reject(new Error("no network")) };
    expect(await firstScreen(start(), false, unreachable)).toEqual({ kind: "home" });
  });

  it("is the invited match even when the page closed in another one", async () => {
    expect(await firstScreen(start({ match: "ABCDE" }), false, server(lobby()))).toEqual({ kind: "match", view: invited });
  });

  it("offers the app for an invite on an Android phone, unless the player is already in that match", async () => {
    expect(await firstScreen(start({ match: "ABCDE" }), true, server(null))).toEqual({ kind: "open-in-app", code: "ABCDE" });
    expect(await firstScreen(start({ match: "ABCDE" }), true, server(invited))).toEqual({ kind: "match", view: invited });
  });

  it("is the account right after a login, with what to say about it", async () => {
    expect(await firstScreen(start({ showAccount: true }), false, server(lobby()))).toEqual({ kind: "account", notice: null });
    expect(await firstScreen(start({ notice: "Lejárt." }), false, server(lobby()))).toEqual({ kind: "account", notice: "Lejárt." });
  });
});

describe("opening an invite in the Android app", () => {
  it("names the match, the site and the app, and downloads the app where it is missing", () => {
    const url = appIntentUrl("https://szozsak.deaths-coffer.com", "AB CD");
    expect(url.startsWith("intent://szozsak.deaths-coffer.com/?match=AB%20CD#Intent;")).toBe(true);
    expect(url).toContain(";scheme=https;");
    expect(url).toContain(";package=com.deathscoffer.szozsak;");
    expect(url).toContain(`;S.browser_fallback_url=${encodeURIComponent(ANDROID_APP_URL)};`);
    expect(url.endsWith(";end")).toBe(true);
  });

  it("is offered only in a browser on an Android phone", () => {
    expect(isAndroidBrowser("Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")).toBe(true);
    expect(isAndroidBrowser("Mozilla/5.0 (Linux; Android 15; Pixel 8; wv) [FB_IAB/MESSENGER;FBAV/480.0;]")).toBe(true);
    expect(isAndroidBrowser("Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) Safari/604.1")).toBe(false);
    expect(isAndroidBrowser("Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/131.0")).toBe(false);
  });
  it("falls back to a page of our choosing when it is opened without a tap", () => {
    const url = appIntentUrl("https://szozsak.deaths-coffer.com", "ABCDE", "https://szozsak.deaths-coffer.com/?match=ABCDE&noapp=1");
    expect(url).toContain(`;S.browser_fallback_url=${encodeURIComponent("https://szozsak.deaths-coffer.com/?match=ABCDE&noapp=1")};`);
  });

  it("knows an app's own browser from a phone's browser", () => {
    expect(isInAppBrowser("Mozilla/5.0 (Linux; Android 15; Pixel 8; wv) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36 [FB_IAB/Orca-Android;FBAV/480.0;]")).toBe(true);
    expect(isInAppBrowser("Mozilla/5.0 (Linux; Android 15; Pixel 8; wv) AppleWebKit/537.36 Instagram 350.0 Android")).toBe(true);
    expect(isInAppBrowser("Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")).toBe(false);
  });
});
