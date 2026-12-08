import { describe, expect, it } from "vitest";
import { ANDROID_APP_URL, appIntentUrl, isAndroidBrowser } from "./web";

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
});
