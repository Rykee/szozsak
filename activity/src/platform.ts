import type { ExternalLogin, Providers } from "./account";

/**
 * Where the game runs, and what that place offers the screens: Discord's Activity, or the website (which
 * the Android app also shows). Passed in, so no screen reads globals.
 */
export type Platform = {
  /** The Discord Activity instance, which groups the people who opened it together. Null on the website. */
  instanceId: string | null;
  /**
   * Invites others to the match with this code: Discord's invite dialog, or a link to share. Resolves to what
   * to tell the player, such as that the link was copied, or null. Null where neither works.
   */
  invite: ((code: string) => Promise<string | null>) | null;
  /** A link that opens the match with this code in the Android app, offered on an invite. Null where the app cannot open. */
  openInApp: ((code: string) => string) | null;
  /** The player left a match's screen, so a reload should no longer open the match the page was opened with. */
  leftMatch: () => void;
  account: AccountPlatform;
};

/** How the account screen signs in and out here. */
export type AccountPlatform = {
  /** The provider logins this place can start, with their client ids. The Activity cannot leave for a provider's page. */
  providers: () => Promise<Providers>;
  /** Leaves for the provider's login page; the page comes back signed in. */
  startExternal: (provider: ExternalLogin) => void;
  /** Starts over with this session, after a sign-in or sign-up. */
  signedIn: (session: string) => void;
  /** Signs out on this device and starts over as a new guest. Null in the Activity, whose account is the Discord one. */
  signOut: (() => void) | null;
  /** Where the Android app can be downloaded, or null where it makes no sense, such as inside the app. */
  androidApp: string | null;
};

const NO_PROVIDERS: Providers = { DISCORD: null, GOOGLE: null, FACEBOOK: null };

/** Before sign-in and in tests: nothing to invite to, nowhere to sign in. */
export const nowhere: Platform = {
  instanceId: null,
  invite: null,
  openInApp: null,
  leftMatch: () => undefined,
  account: { providers: async () => NO_PROVIDERS, startExternal: () => undefined, signedIn: () => undefined, signOut: null, androidApp: null },
};

export { NO_PROVIDERS };
