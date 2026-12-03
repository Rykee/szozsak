/** Helpers for turning untrusted JSON into typed values. Each throws InvalidResponse on a mismatch. */
export class InvalidResponse extends Error {}

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function field(record: Record<string, unknown>, key: string): unknown {
  if (!(key in record)) throw new InvalidResponse(`missing ${key}`);
  return record[key];
}

export function int(value: unknown, name: string): number {
  if (typeof value !== "number" || !Number.isInteger(value)) throw new InvalidResponse(`${name} is not an integer`);
  return value;
}

export function text(value: unknown, name: string): string {
  if (typeof value !== "string") throw new InvalidResponse(`${name} is not a string`);
  return value;
}

export function bool(value: unknown, name: string): boolean {
  if (typeof value !== "boolean") throw new InvalidResponse(`${name} is not a boolean`);
  return value;
}

export function list(value: unknown, name: string): unknown[] {
  if (!Array.isArray(value)) throw new InvalidResponse(`${name} is not a list`);
  return value;
}

export function strings(value: unknown, name: string): string[] {
  if (!Array.isArray(value) || !value.every((item) => typeof item === "string")) {
    throw new InvalidResponse(`${name} is not a list of strings`);
  }
  return value;
}

export function oneOf<T extends string>(allowed: readonly T[], value: unknown, name: string): T {
  const match = allowed.find((option) => option === value);
  if (match === undefined) throw new InvalidResponse(`${name} is not one of ${allowed.join(", ")}`);
  return match;
}

/** A value that is either null or whatever parse makes of it. */
export function nullable<T>(value: unknown, parse: (value: unknown) => T): T | null {
  return value === null ? null : parse(value);
}
