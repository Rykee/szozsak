import { describe, expect, it } from "vitest";
import { authorizeUrl, matchCallback, parseMe, parseProviders, parseSignedIn, readCallback, savePending, takePending } from "./account";
import { InvalidResponse } from "./parse";
import { startWebsite } from "./web";
import type { AuthApi, SignedIn } from "./account";

function memoryStorage(): Storage {
  const items = new Map<string, string>();
  return {
    get length() {
      return items.size;
    },
    clear: () => items.clear(),
    getItem: (key) => items.get(key) ?? null,
    key: (index) => [...items.keys()][index] ?? null,
    removeItem: (key) => void items.delete(key),
    setItem: (key, value) => void items.set(key, value),
  };
}

describe("account responses", () => {
  it("parses who is signed in", () => {
    expect(parseMe({ id: "7", name: "Kata", guest: false, logins: ["GOOGLE", "PASSWORD"], username: "kata" })).toEqual({
      id: "7",
      name: "Kata",
      guest: false,
      logins: ["GOOGLE", "PASSWORD"],
      username: "kata",
    });
    expect(() => parseMe({ id: "7", name: "Kata", guest: false, logins: ["MYSPACE"], username: null })).toThrow(InvalidResponse);
  });

  it("parses the providers that are set up and the sign-in result", () => {
    expect(parseProviders({ discord: "123", google: null, facebook: "fb" })).toEqual({ DISCORD: "123", GOOGLE: null, FACEBOOK: "fb" });
    expect(parseSignedIn({ session: "s", discordAccessToken: null })).toEqual({ session: "s", discordAccessToken: null });
    expect(() => parseSignedIn({ session: 5, discordAccessToken: null })).toThrow(InvalidResponse);
  });
});

describe("provider logins", () => {
  it("asks each provider for the person's id and name only", () => {
    const google = new URL(authorizeUrl("GOOGLE", "g-id", "https://szozsak.example/", "abc"));
    expect(google.origin + google.pathname).toBe("https://accounts.google.com/o/oauth2/v2/auth");
    expect(google.searchParams.get("scope")).toBe("openid profile");
    expect(google.searchParams.get("redirect_uri")).toBe("https://szozsak.example/");
    expect(google.searchParams.get("state")).toBe("abc");
    expect(new URL(authorizeUrl("DISCORD", "d", "https://x/", "s")).searchParams.get("scope")).toBe("identify");
    expect(new URL(authorizeUrl("FACEBOOK", "f", "https://x/", "s")).searchParams.get("scope")).toBe("public_profile");
  });

  it("accepts a return only with the state it was sent with", () => {
    const pending = { state: "abc", provider: "GOOGLE" as const, match: null };
    expect(matchCallback(readCallback("?code=xyz&state=abc"), pending)).toEqual({ code: "xyz", pending });
    expect(matchCallback(readCallback("?code=xyz&state=forged"), pending)).toBeNull();
    expect(matchCallback(readCallback("?code=xyz&state=abc"), null)).toBeNull();
    expect(readCallback("?error=access_denied&state=abc")).toEqual({ kind: "refused", state: "abc" });
    expect(readCallback("?match=K7M2Q")).toBeNull();
  });

  it("remembers a pending login once", () => {
    const storage = memoryStorage();
    savePending(storage, { state: "s", provider: "FACEBOOK", match: "K7M2Q" });
    expect(takePending(storage)).toEqual({ state: "s", provider: "FACEBOOK", match: "K7M2Q" });
    expect(takePending(storage)).toBeNull();
    storage.setItem("szozsak.pending-login", "{broken");
    expect(takePending(storage)).toBeNull();
  });
});

function fakeAuth(calls: string[]): AuthApi {
  const signedIn = (session: string): SignedIn => ({ session, discordAccessToken: null });
  return {
    providers: async () => ({ DISCORD: null, GOOGLE: "g", FACEBOOK: null }),
    guest: async () => {
      calls.push("guest");
      return signedIn("guest-session");
    },
    external: async (provider, code, redirectUri, session) => {
      calls.push(`${provider} ${code} ${redirectUri} ${session}`);
      return signedIn("provider-session");
    },
    register: async () => signedIn("registered"),
    logIn: async () => signedIn("logged-in"),
    logOut: async () => undefined,
  };
}

describe("startWebsite", () => {
  it("starts a guest on the first visit and keeps that session afterwards", async () => {
    const calls: string[] = [];
    const storage = memoryStorage();
    const first = await startWebsite(fakeAuth(calls), "", "https://szozsak.example", storage, memoryStorage());
    expect(first).toEqual({ session: "guest-session", match: null, showAccount: false, notice: null });
    const second = await startWebsite(fakeAuth(calls), "?match=K7M2Q", "https://szozsak.example", storage, memoryStorage());
    expect(second.session).toBe("guest-session");
    expect(second.match).toBe("K7M2Q");
    expect(calls).toEqual(["guest"]);
  });

  it("finishes a provider login on the signed-in account and opens the account screen", async () => {
    const calls: string[] = [];
    const storage = memoryStorage();
    storage.setItem("szozsak.session", "guest-session");
    const pending = memoryStorage();
    savePending(pending, { state: "abc", provider: "GOOGLE", match: null });
    const start = await startWebsite(fakeAuth(calls), "?code=xyz&state=abc", "https://szozsak.example", storage, pending);
    expect(calls).toEqual(["GOOGLE xyz https://szozsak.example/ guest-session"]);
    expect(start).toEqual({ session: "provider-session", match: null, showAccount: true, notice: null });
    expect(storage.getItem("szozsak.session")).toBe("provider-session");
  });

  it("ignores a forged return and says the login failed", async () => {
    const calls: string[] = [];
    const pending = memoryStorage();
    savePending(pending, { state: "abc", provider: "GOOGLE", match: null });
    const start = await startWebsite(fakeAuth(calls), "?code=xyz&state=evil", "https://szozsak.example", memoryStorage(), pending);
    expect(calls).toEqual(["guest"]);
    expect(start.notice).toBe("A bejelentkezés nem sikerült. Próbáld újra.");
  });
});
