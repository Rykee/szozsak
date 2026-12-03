import { describe, expect, it } from "vitest";
import { clampZoom, keyZoom, MAX_ZOOM, MIN_ZOOM, wheelZoom } from "./zoom";

describe("zoom", () => {
  it("stays within its limits and treats garbage as no zoom", () => {
    expect(clampZoom(5)).toBe(MAX_ZOOM);
    expect(clampZoom(0.1)).toBe(MIN_ZOOM);
    expect(clampZoom(Number.NaN)).toBe(1);
    expect(clampZoom(1.234)).toBe(1.23);
  });

  it("zooms in when the wheel scrolls up and out when it scrolls down", () => {
    expect(wheelZoom(1, -100)).toBeGreaterThan(1.1);
    expect(wheelZoom(1, 100)).toBeLessThan(0.9);
    expect(wheelZoom(1, -2)).toBeCloseTo(1, 1);
  });

  it("follows the browser's zoom keys", () => {
    expect(keyZoom(1, "+")).toBe(1.1);
    expect(keyZoom(1, "=")).toBe(1.1);
    expect(keyZoom(1.1, "-")).toBe(1);
    expect(keyZoom(1.7, "0")).toBe(1);
    expect(keyZoom(1, "a")).toBeNull();
  });
});
