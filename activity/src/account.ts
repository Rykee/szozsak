import { ApiError } from "./api";
import { bool, field, InvalidResponse, isRecord, list, nullable, oneOf, text } from "./parse";

/** A way into an account. PASSWORD is a username and password of ours. */
export type Login = "DISCORD" | "GOOGLE" | "FACEBOOK" | "PASSWORD";
export type ExternalLogin = Exclude<Login, "PASSWORD">;

const LOGINS: readonly Login[] = ["DISCORD", "GOOGLE", "FACEBOOK", "PASSWORD"];
export const EXTERNAL_LOGINS: readonly ExternalLogin[] = ["DISCORD", "GOOGLE", "FACEBOOK"];

/** The signed-in account. A guest has no login, so losing this device's session loses it. */
export type Me = { id: string; name: string; guest: boolean; logins: Login[]; username: string | null };

/** The public client id of each provider login that is set up on the server. */
export type Providers = Record<ExternalLogin, string | null>;

/** What every sign-in returns. `discordAccessToken` comes only from a Discord login, for the Activity's SDK. */
export type SignedIn = { session: string; discordAccessToken: string | null };

export function parseMe(value: unknown): Me {
  if (!isRecord(value)) throw new InvalidResponse("me is not an object");
  return {
    id: text(field(value, "id"), "id"),
    name: text(field(value, "name"), "name"),
    guest: bool(field(value, "guest"), "guest"),
    logins: list(field(value, "logins"), "logins").map((login) => oneOf(LOGINS, login, "login")),
    username: nullable(field(value, "username"), (name) => text(name, "username")),
  };
}

export function parseProviders(value: unknown): Providers {
  if (!isRecord(value)) throw new InvalidResponse("providers is not an object");
  const id = (key: string) => nullable(field(value, key), (clientId) => text(clientId, key));
  return { DISCORD: id("discord"), GOOGLE: id("google"), FACEBOOK: id("facebook") };
}

export function parseSignedIn(value: unknown): SignedIn {
  if (!isRecord(value)) throw new InvalidResponse("sign-in is not an object");
  return {
    session: text(field(value, "session"), "session"),
    discordAccessToken: nullable(field(value, "discordAccessToken"), (token) => text(token, "discordAccessToken")),
  };
}

export const LOGIN_NAMES: Record<Login, string> = { DISCORD: "Discord", GOOGLE: "Google", FACEBOOK: "Facebook", PASSWORD: "Felhasználónév és jelszó" };

/** Where a provider's login page is, and what it is asked for: the person's id and name, nothing more. */
export function authorizeUrl(provider: ExternalLogin, clientId: string, redirectUri: string, state: string): string {
  const common = { client_id: clientId, redirect_uri: redirectUri, response_type: "code", state };
  switch (provider) {
    case "DISCORD":
      return `https://discord.com/oauth2/authorize?${new URLSearchParams({ ...common, scope: "identify", prompt: "none" })}`;
    case "GOOGLE":
      return `https://accounts.google.com/o/oauth2/v2/auth?${new URLSearchParams({ ...common, scope: "openid profile", prompt: "select_account" })}`;
    case "FACEBOOK":
      return `https://www.facebook.com/v23.0/dialog/oauth?${new URLSearchParams({ ...common, scope: "public_profile" })}`;
    default: {
      const _exhaustive: never = provider;
      return _exhaustive;
    }
  }
}

/** A login that left for the provider's page, remembered until it comes back. */
export type PendingLogin = { state: string; provider: ExternalLogin; match: string | null };

const PENDING_KEY = "szozsak.pending-login";

export function savePending(storage: Storage, pending: PendingLogin): void {
  storage.setItem(PENDING_KEY, JSON.stringify(pending));
}

/** Takes the pending login out of storage, whatever it holds. */
export function takePending(storage: Storage): PendingLogin | null {
  const raw = storage.getItem(PENDING_KEY);
  storage.removeItem(PENDING_KEY);
  if (raw === null) return null;
  try {
    const value: unknown = JSON.parse(raw);
    if (!isRecord(value)) return null;
    return {
      state: text(field(value, "state"), "state"),
      provider: oneOf(EXTERNAL_LOGINS, field(value, "provider"), "provider"),
      match: nullable(field(value, "match"), (code) => text(code, "match")),
    };
  } catch {
    return null;
  }
}

/** What a provider's return to our page carries: a code, or the reason there is none. */
export type Callback = { kind: "code"; code: string; state: string } | { kind: "refused"; state: string } | null;

export function readCallback(search: string): Callback {
  const params = new URLSearchParams(search);
  const state = params.get("state");
  if (state === null) return null;
  const code = params.get("code");
  if (code !== null) return { kind: "code", code, state };
  return params.has("error") ? { kind: "refused", state } : null;
}

/** The provider login a callback finishes, if its state matches the one we sent. Anything else is a forgery or stale. */
export function matchCallback(callback: Callback, pending: PendingLogin | null): { code: string; pending: PendingLogin } | null {
  if (callback === null || callback.kind !== "code" || pending === null || pending.state !== callback.state) return null;
  return { code: callback.code, pending };
}

/** The sign-in calls, which need no session; one that carries a session adds the login to that account. */
export type AuthApi = {
  providers: () => Promise<Providers>;
  guest: () => Promise<SignedIn>;
  external: (provider: ExternalLogin, code: string, redirectUri: string | null, session: string | null) => Promise<SignedIn>;
  register: (username: string, password: string, session: string | null) => Promise<SignedIn>;
  logIn: (username: string, password: string) => Promise<SignedIn>;
  logOut: (session: string) => Promise<void>;
};

export function isApiError(error: unknown, code: string): boolean {
  return error instanceof ApiError && error.code === code;
}
