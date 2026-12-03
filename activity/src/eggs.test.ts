import { describe, expect, it } from "vitest";
import { eggOf } from "./eggs";

const row = (word: string) => ({ letters: word.split("|") });

describe("eggOf", () => {
  it("finds the egg words as Hungarian letters", () => {
    expect(eggOf([row("m|a|gy|a|r")])).toBe("magyar");
    expect(eggOf([row("g|u|ly|á|s")])).toBe("gulyas");
    expect(eggOf([row("h|a|v|a|s")])).toBe("havas");
  });

  it("is null for other words and for the same spelling read as other letters", () => {
    expect(eggOf([])).toBeNull();
    expect(eggOf([row("t|o|r|n|a")])).toBeNull();
    expect(eggOf([row("g|u|l|y|á|s")])).toBeNull();
  });

  it("follows the latest guess that has an egg", () => {
    expect(eggOf([row("m|a|gy|a|r"), row("t|o|r|n|a")])).toBe("magyar");
    expect(eggOf([row("m|a|gy|a|r"), row("h|a|v|a|s"), row("t|o|r|n|a")])).toBe("havas");
  });
});
