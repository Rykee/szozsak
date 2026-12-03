import { DiscordSDK } from "@discord/embedded-app-sdk";
import { exchangeCode } from "./api";

/** What the screens use of Discord. Passed in, so nothing reads the SDK globally. */
export type DiscordContext = {
  /** The Activity instance this app runs in, which groups the people who opened it together. Null outside Discord. */
  instanceId: string | null;
  /** Opens Discord's invite dialog, or null where there is none. */
  invite: (() => Promise<void>) | null;
};

/** Before login and in tests: no instance, no invite. */
export const noDiscord: DiscordContext = { instanceId: null, invite: null };

/** Discord opens an Activity with frame_id in the query string. The SDK throws without it. */
export function isInsideDiscord(search: string): boolean {
  return new URLSearchParams(search).has("frame_id");
}

/** Runs the Activity login: SDK handshake, OAuth2 code, token exchange on our server, SDK authenticate. */
export async function login(clientId: string): Promise<{ accessToken: string; context: DiscordContext }> {
  const sdk = new DiscordSDK(clientId);
  await sdk.ready();
  const { code } = await sdk.commands.authorize({
    client_id: clientId,
    response_type: "code",
    state: "",
    prompt: "none",
    scope: ["identify"],
  });
  const accessToken = await exchangeCode(code);
  await sdk.commands.authenticate({ access_token: accessToken });
  return {
    accessToken,
    context: {
      instanceId: sdk.instanceId,
      invite: async () => {
        await sdk.commands.openInviteDialog();
      },
    },
  };
}
