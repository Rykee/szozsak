/** Words that dress up the board when you guess them. Keys are the letters joined with "|". */
export type Egg = "magyar" | "gulyas" | "havas";

const EGG_WORDS: Readonly<Record<string, Egg>> = {
  "m|a|gy|a|r": "magyar",
  "g|u|ly|á|s": "gulyas",
  "h|a|v|a|s": "havas",
};

/** What the board says when an egg first shows. */
export const EGG_GREETINGS: Readonly<Record<Egg, string>> = {
  magyar: "Ria, ria, Hungária!",
  gulyas: "Jó étvágyat!",
  havas: "Esik a hó!",
};

/** The egg of the latest guess that has one, or null. */
export function eggOf(rows: readonly { letters: readonly string[] }[]): Egg | null {
  for (let index = rows.length - 1; index >= 0; index--) {
    const egg = EGG_WORDS[rows[index]?.letters.join("|") ?? ""];
    if (egg !== undefined) return egg;
  }
  return null;
}
