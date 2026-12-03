"""Hungarian letter tokenizer. Mirrors backend Tokenizer.java and passes shared/test-vectors.json."""
import unicodedata

MULTI = ["dzs", "cs", "dz", "gy", "ly", "ny", "sz", "ty", "zs"]  # longest first
SINGLE = set("a á b c d e é f g h i í j k l m n o ó ö ő p q r s t u ú ü ű v w x y z".split())
LOOKALIKES = str.maketrans({"õ": "ő", "ô": "ő", "ũ": "ű", "û": "ű"})


class InvalidWord(ValueError):
    pass


def normalize(raw: str) -> str:
    return unicodedata.normalize("NFC", raw.strip().lower()).translate(LOOKALIKES)


def tokenize(raw: str) -> list[str]:
    s, letters, i = normalize(raw), [], 0
    while i < len(s):
        if s[i] == "|":
            i += 1
            continue
        doubled = next((m for m in MULTI if s.startswith(m[0] + m, i)), None)
        if doubled:
            letters += [doubled, doubled]
            i += len(doubled) + 1
            continue
        letter = next((m for m in MULTI if s.startswith(m, i)), None) or (s[i] if s[i] in SINGLE else None)
        if letter is None:
            raise InvalidWord(f"not a Hungarian letter: {s[i]!r} in {raw!r}")
        letters.append(letter)
        i += len(letter)
    if not letters:
        raise InvalidWord("empty word")
    return letters
