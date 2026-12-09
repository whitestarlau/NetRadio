#!/usr/bin/env python3
"""Build the bundled English → Chinese lookup dictionary for the subtitle word popup.

Source data: ECDICT (https://github.com/skywind3000/ECDICT, MIT). The full CSV holds
~770k entries / 63 MB, which is far more than a radio listener needs, so this script keeps

  * every entry that has a Chinese translation AND (corpus rank <= --max-rank
    OR a Collins star OR Oxford-3000 OR an exam tag), plus
  * a small hand-written list of casual spoken forms that ECDICT never ranked
    ("gonna", "wanna", "yep" ...), and
  * a separate table mapping inflected forms back to their lemma, taken from ECDICT's
    `exchange` field ("went" -> go/过去式), so tapping "went" shows go's definition.

Two sorted TSV files are written to composeApp/src/commonMain/composeResources/files/:

    dict.base.tsv   word \t phonetic \t translation
    dict.infl.tsv   form \t lemma \t type      (type: p d i 3 r t s)

Both are sorted by their first column so the app can binary-search the raw bytes
without building a hash map (see dictionary/Dictionary.kt).

Usage:
    scripts/build-dict.py                  # download the CSV into build/ if needed, then build
    scripts/build-dict.py --csv /path/ecdict.csv
    scripts/build-dict.py --max-rank 40000  # smaller dictionary, worse coverage

Re-run this whenever you want to pick up upstream ECDICT fixes; the output is committed
so a fresh clone builds offline.
"""

import argparse
import csv
import os
import re
import sys
import urllib.request

REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CSV_URL = "https://raw.githubusercontent.com/skywind3000/ECDICT/master/ecdict.csv"
DEFAULT_CACHE = os.path.join(REPO_ROOT, "build", "dict-src", "ecdict.csv")
OUT_DIR = os.path.join(
    REPO_ROOT, "composeApp", "src", "commonMain", "composeResources", "files"
)

# Words that carry real meaning in casual dialogue but that ECDICT's BNC/COCA ranking
# never recorded, so the frequency filter above would drop them.
SPOKEN_SUPPLEMENT = """
gonna wanna gotta kinda sorta outta oughta hafta lemme gimme dunno cuz coz
yep nope yeah yah uh uhh um umm hmm hmm-mm huh meh wow oops whoa hey hi bye okay ok
alright anyways anyhow whatever guys folks buddy dude man wow
ain't cannot
""".split()

# Longest-first: a stray ː inside an entry must not eat the following character.
PHONETIC_REPLACEMENTS = {
    "ә": "ə",      # Cyrillic schwa that ECDICT uses for /ə/
    "є": "ɛ",
    "ε": "ɛ",
    "ĭ": "ɪ",
    "ˊ": "ˈ",      # tone mark used for primary stress
    "'": "ˈ",      # ASCII apostrophe used for primary stress
    ":": "ː",
    "\u00a0": " ",
    "\ue143": "",
}
CJK_RE = re.compile(r"[\u3400-\u9fff\uf900-\ufaff]")


def log(message):
    print(message, flush=True)


def strip_control(text):
    """Tabs and newlines are the record/field separators of the output, so they can never
    survive inside a value — ECDICT has a handful of entries with raw tabs in them."""
    return re.sub(r"[\t\r\n]", " ", text)


def normalize_phonetic(raw):
    if not raw:
        return ""
    if CJK_RE.search(raw):
        return ""  # a handful of entries cram Chinese notes into this column
    out = strip_control(raw).strip()
    for src, dst in PHONETIC_REPLACEMENTS.items():
        out = out.replace(src, dst)
    return re.sub(r"\s+", " ", out).strip()


def clean_translation(raw):
    """Flatten multi-line definitions into one `; `-joined line and drop the [网络] filler."""
    if not raw:
        return ""
    # ECDICT stores line breaks as the two characters `\n`, and occasionally as real ones.
    text = raw.replace("\\r", " ").replace("\\t", " ")
    text = text.replace("\\n", "; ")
    text = strip_control(text)
    text = re.sub(r"\[网络\][^;]*(?:;|$)", "", text)
    text = re.sub(r"\s*;+\s*", "; ", text)
    return text.strip(" ;")


def to_int(value):
    try:
        return int(value)
    except (TypeError, ValueError):
        return 0


def is_single_word(word):
    return bool(re.fullmatch(r"[A-Za-z][A-Za-z'\-]*\.?", word))


def corpus_rank(row):
    ranked = [x for x in (to_int(row["frq"]), to_int(row["bnc"])) if x > 0]
    return min(ranked) if ranked else 0


def is_curated(row, max_rank):
    if not row["translation"] or not CJK_RE.search(row["translation"]):
        return False
    rank = corpus_rank(row)
    if rank and rank <= max_rank:
        return True
    return to_int(row["collins"]) > 0 or bool(row["oxford"]) or bool(row["tag"])


def download(url, target):
    log(f"downloading {url}")
    os.makedirs(os.path.dirname(target), exist_ok=True)
    tmp = target + ".part"
    with urllib.request.urlopen(url) as response, open(tmp, "wb") as handle:
        while True:
            chunk = response.read(1 << 20)
            if not chunk:
                break
            handle.write(chunk)
    os.replace(tmp, target)
    log(f"saved {target} ({os.path.getsize(target) / 1e6:.1f} MB)")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--csv", default=DEFAULT_CACHE, help="path to ecdict.csv")
    parser.add_argument(
        "--max-rank",
        type=int,
        default=60000,
        help="keep entries ranked within the first N words of BNC/COCA (default 60000)",
    )
    parser.add_argument("--out", default=OUT_DIR, help="output directory")
    args = parser.parse_args()

    if not os.path.exists(args.csv):
        download(CSV_URL, args.csv)

    log(f"reading {args.csv}")
    rows = []
    with open(args.csv, newline="", encoding="utf-8") as handle:
        for raw in csv.DictReader(handle):
            if is_single_word(raw["word"]):
                rows.append(raw)
    log(f"  {len(rows)} single-word entries")

    base = {}
    for row in rows:
        key = row["word"].lower()
        if key in base:
            continue
        if is_curated(row, args.max_rank):
            base[key] = row
    curated = len(base)

    for word in SPOKEN_SUPPLEMENT:
        if word in base:
            continue
        for row in rows:
            if row["word"].lower() == word and row["translation"]:
                base[word] = row
                break
    log(f"  {len(base)} headwords ({len(base) - curated} filled in from the spoken supplement)")

    inflections = {}
    for row in rows:
        key = row["word"].lower()
        if key in base:
            continue
        exchange = row["exchange"] or ""
        lemma_match = re.search(r"(?:^|/)0:([^/\s]+)", exchange)
        if not lemma_match:
            continue
        lemma = lemma_match.group(1).lower()
        if lemma not in base or not is_single_word(lemma):
            continue
        type_match = re.search(r"(?:^|/)1:([a-z0-9])", exchange)
        inflections.setdefault(key, (lemma, type_match.group(1) if type_match else ""))
    log(f"  {len(inflections)} inflected forms mapped to a headword")

    base_lines = []
    for key in sorted(base):
        row = base[key]
        # ECDICT's own `pos` column is empty in this dump; the part of speech lives at the
        # front of the Chinese gloss ("vt. 假定…") and Dictionary.kt splits it there.
        base_lines.append(
            "\t".join((key, normalize_phonetic(row["phonetic"]), clean_translation(row["translation"])))
        )
    infl_lines = [f"{form}\t{lemma}\t{kind}" for form, (lemma, kind) in sorted(inflections.items())]

    os.makedirs(args.out, exist_ok=True)
    for name, lines in (("dict.base.tsv", base_lines), ("dict.infl.tsv", infl_lines)):
        path = os.path.join(args.out, name)
        data = ("\n".join(lines) + "\n").encode("utf-8")
        with open(path, "wb") as handle:
            handle.write(data)
        log(f"wrote {path} ({len(lines)} lines, {len(data) / 1e6:.2f} MB)")


if __name__ == "__main__":
    sys.exit(main())
