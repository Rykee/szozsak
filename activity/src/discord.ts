import { DiscordSDK } from "@discord/embedded-app-sdk";
import type { AuthApi } from "./account";

/** Discord opens an Activity with frame_id in the query string. The SDK throws without it. */
export function isInsideDiscord(search: string): boolean {
  return new URLSearchParams(search).has("frame_id");
}

export type ActivityLogin = {
  session: string;
  /** The Activity instance this app runs in, which groups the people who opened it together. */
  instanceId: string;
  /** Opens Discord's invite dialog. Discord's invite carries the Activity, not a match code. */
  invite: () => Promise<void>;
};

/**
 * Runs the Activity login: SDK handshake, OAuth2 code, sign-in on our server (which opens the Discord
 * account's session), and SDK authenticate with the Discord token our server hands back.
 */
export async function activityLogin(clientId: string, auth: AuthApi): Promise<ActivityLogin> {
  const sdk = new DiscordSDK(clientId);
  await sdk.ready();
  const { code } = await sdk.commands.authorize({
    client_id: clientId,
    response_type: "code",
    state: "",
    prompt: "none",
    scope: ["identify"],
  });
  const signedIn = await auth.external("DISCORD", code, null, null);
  if (signedIn.discordAccessToken === null) throw new Error("The server returned no Discord token.");
  await sdk.commands.authenticate({ access_token: signedIn.discordAccessToken });
  return {
    session: signedIn.session,
    instanceId: sdk.instanceId,
    invite: async () => {
      await sdk.commands.openInviteDialog();
    },
  };
}
