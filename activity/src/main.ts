import "./style.css";
import { ApiError, httpAuth, httpBackend, loggedOut } from "./api";
import { createApp, type Screen } from "./app";
import { activityLogin, isInsideDiscord } from "./discord";
import { NO_PROVIDERS, nowhere, type Platform } from "./platform";
import {
  ANDROID_APP_URL,
  appIntentUrl,
  firstScreen,
  insideAndroidApp,
  invitePath,
  isAndroidBrowser,
  isInAppBrowser,
  leaveForProvider,
  NO_APP_PARAM,
  saveSession,
  shareInvite,
  startWebsite,
} from "./web";
import { installZoom } from "./zoom";

const CLIENT_ID = import.meta.env.VITE_DISCORD_CLIENT_ID;

function failure(error: unknown): Screen {
  return { kind: "error", message: error instanceof ApiError ? error.message : "Nem sikerült betölteni a játékot. Próbáld újra később." };
}

/** Inside Discord: the Discord account, always. */
async function startActivity(app: HTMLElement): Promise<void> {
  const before = createApp(app, loggedOut, nowhere);
  before({ kind: "loading" });
  try {
    const login = await activityLogin(CLIENT_ID, httpAuth);
    const run = (session: string, first: Screen): void => {
      const platform: Platform = {
        instanceId: login.instanceId,
        invite: async () => {
          await login.invite();
          return null;
        },
        openInApp: null,
        leftMatch: () => undefined,
        account: {
          providers: async () => NO_PROVIDERS,
          startExternal: () => undefined,
          signedIn: (next) => run(next, { kind: "home" }),
          signOut: null,
          androidApp: null,
        },
      };
      createApp(app, httpBackend(session), platform)(first);
    };
    // The Activity opens in the match it closed in, if that still goes on.
    const view = await httpBackend(login.session).currentMatch().catch(() => null);
    run(login.session, view === null ? { kind: "home" } : { kind: "match", view });
  } catch (error) {
    before(failure(error));
  }
}

/** On the website and in the Android app: a guest at first, signed in once the player chooses to be. */
async function startWeb(app: HTMLElement, search: string, notice: string | null = null): Promise<void> {
  const before = createApp(app, loggedOut, nowhere);
  before({ kind: "loading" });
  const { origin } = window.location;
  try {
    const start = await startWebsite(httpAuth, search, origin, window.localStorage, window.sessionStorage);
    window.history.replaceState(null, "", invitePath(start.match));
    const android = isAndroidBrowser(navigator.userAgent);
    const androidApp = insideAndroidApp(document.referrer, window.sessionStorage) ? null : ANDROID_APP_URL;
    let providers: ReturnType<typeof httpAuth.providers> | null = null;
    const run = (session: string, first: Screen): void => {
      const restart = (next: string): void => {
        saveSession(window.localStorage, next);
        run(next, { kind: "account", notice: null });
      };
      const platform: Platform = {
        instanceId: null,
        invite: (code) => shareInvite(origin, code),
        openInApp: android ? (code) => appIntentUrl(origin, code) : null,
        leftMatch: () => window.history.replaceState(null, "", invitePath(null)),
        account: {
          providers: () => (providers ??= httpAuth.providers()),
          startExternal: (provider) =>
            void (providers ??= httpAuth.providers()).then((clientIds) => {
              const clientId = clientIds[provider];
              if (clientId !== null) leaveForProvider(provider, clientId, null, origin, window.sessionStorage);
            }),
          signedIn: restart,
          signOut: () => {
            void httpAuth.logOut(session).catch(() => undefined);
            saveSession(window.localStorage, null);
            void startWeb(app, "");
          },
          androidApp,
        },
      };
      const signedOut = (): void => {
        saveSession(window.localStorage, null);
        void startWeb(app, "", "A bejelentkezésed lejárt. Jelentkezz be újra, vagy játssz vendégként.");
      };
      createApp(app, httpBackend(session, signedOut), platform)(first);
    };
    const first = await firstScreen({ ...start, notice: notice ?? start.notice }, android, httpBackend(start.session));
    run(start.session, first);
    if (first.kind === "open-in-app") {
      // An app's own browser never hands the invite to the app, so the page hands it over at once. Without the
      // app the in-app browser comes back here, marked, and the player chooses on the screen above.
      if (isInAppBrowser(navigator.userAgent) && !new URLSearchParams(search).has(NO_APP_PARAM)) {
        window.location.replace(appIntentUrl(origin, first.code, `${origin}${invitePath(first.code)}&${NO_APP_PARAM}=1`));
      }
    }
  } catch (error) {
    before(failure(error));
  }
}

installZoom(document.documentElement);
const root = document.querySelector<HTMLElement>("#app");
if (root !== null) {
  if (isInsideDiscord(window.location.search)) void startActivity(root);
  else void startWeb(root, window.location.search);
}
