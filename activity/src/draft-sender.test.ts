import { describe, expect, it } from "vitest";
import { createDraftSender } from "./draft-sender";

type Call = { row: number; letters: readonly string[]; done: () => void; fail: () => void };

function recorder() {
  const calls: Call[] = [];
  const send = (row: number, letters: readonly string[]) =>
    new Promise<void>((resolve, reject) => calls.push({ row, letters, done: resolve, fail: () => reject(new Error("offline")) }));
  return { calls, send };
}

const tick = () => new Promise((resolve) => setTimeout(resolve, 5));

describe("createDraftSender", () => {
  it("sends one draft at a time and only the newest of those typed meanwhile", async () => {
    const { calls, send } = recorder();
    const type = createDraftSender(send, new AbortController().signal, 0);
    type(0, ["t"]);
    type(0, ["t", "o"]);
    type(0, ["t", "o", "r"]);
    await tick();
    expect(calls.map((call) => call.letters)).toEqual([["t"]]);
    calls[0]?.done();
    await tick();
    expect(calls.map((call) => call.letters)).toEqual([["t"], ["t", "o", "r"]]);
  });

  it("skips a draft equal to the last one sent but resends after a failure", async () => {
    const { calls, send } = recorder();
    const type = createDraftSender(send, new AbortController().signal, 0);
    type(0, ["t"]);
    await tick();
    calls[0]?.done();
    await tick();
    type(0, ["t"]);
    await tick();
    expect(calls).toHaveLength(1);
    type(1, ["t"]);
    await tick();
    expect(calls).toHaveLength(2);
    calls[1]?.fail();
    await tick();
    type(1, ["t"]);
    await tick();
    expect(calls).toHaveLength(3);
  });

  it("stops once the screen is left", async () => {
    const { calls, send } = recorder();
    const leaving = new AbortController();
    const type = createDraftSender(send, leaving.signal, 0);
    type(0, ["t"]);
    type(0, ["t", "o"]);
    leaving.abort();
    calls[0]?.done();
    await tick();
    expect(calls).toHaveLength(1);
  });
});
