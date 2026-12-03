import { describe, expect, it } from "vitest";
import { floatLeft } from "./reactions";

describe("floatLeft", () => {
  it("keeps every reaction inside the screen, with room for a name", () => {
    for (let id = 0; id < 500; id++) {
      const left = floatLeft(id);
      expect(left).toBeGreaterThanOrEqual(8);
      expect(left).toBeLessThan(70);
    }
  });

  it("puts the same reaction in the same place every time, and neighbours apart", () => {
    expect(floatLeft(41)).toBe(floatLeft(41));
    expect(floatLeft(41)).not.toBe(floatLeft(42));
  });
});
