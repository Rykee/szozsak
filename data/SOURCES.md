# Word data sources

## Hungarian Hunspell dictionary

`backend/src/main/resources/hunspell/hu_HU.{aff,dic}` is Magyar Ispell 1.9, from the
LibreOffice dictionaries repository (`hu_HU/`). It is licensed MPLv2 or LGPLv3+, at your choice.
See `README_hu_HU.txt` beside it. The backend uses it to accept guesses, including inflected
forms, and `tools/wordlist/build_answers.py` uses its stems and morphology to choose answers.

## Word frequencies

The frequencies in `answers.tsv` come from wordfreq 3.1.1 by Robyn Speer
(https://github.com/rspeer/wordfreq), whose data is licensed CC BY-SA 4.0. Because
`answers.tsv` contains that data, it is also CC BY-SA 4.0.

## Rebuilding

    pip install -r tools/wordlist/requirements.txt
    python -I tools/wordlist/build_answers.py
    python -I tools/wordlist/test_hungarian.py
