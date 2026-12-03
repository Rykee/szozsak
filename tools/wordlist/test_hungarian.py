"""Runs shared/test-vectors.json against the Python tokenizer: python -I tools/wordlist/test_hungarian.py"""
import json, pathlib, sys

sys.path.insert(0, str(pathlib.Path(__file__).parent))
from hungarian import InvalidWord, tokenize

vectors = json.loads((pathlib.Path(__file__).parents[2] / "shared" / "test-vectors.json").read_text(encoding="utf-8"))
failures = 0
for case in vectors["tokenize"]:
    got = tokenize(case["input"])
    if got != case["letters"]:
        failures += 1
        print(f"FAIL tokenize {case['input']!r}: {got} != {case['letters']}")
for raw in vectors["tokenizeInvalid"]:
    try:
        tokenize(raw)
        failures += 1
        print(f"FAIL expected invalid: {raw!r}")
    except InvalidWord:
        pass
total = len(vectors["tokenize"]) + len(vectors["tokenizeInvalid"])
print(f"{total - failures}/{total} vectors pass")
sys.exit(1 if failures else 0)
