import { DiscordSDK } from "@discord/embedded-app-sdk";
import { exchangeCode } from "./api";

/** Discord opens an Activity with frame_id in the query string. The SDK throws without it. */
export function isInsideDiscord(search: string): boolean {
  return new URLSearchParams(search).has("frame_id");
}

/** Runs the Activity login: SDK handshake, OAuth2 code, token exchange on our server, SDK authenticate. */
export async function login(clientId: string): Promise<string> {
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
  return accessToken;
}
