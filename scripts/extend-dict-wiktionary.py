# -*- coding: utf-8 -*-
"""Sözlüğü Wiktionary ile büyütür (build-dict.ps1'den SONRA çalıştırılır).

Kaynak: Wiktionary (CC BY-SA 4.0), kaikki.org'un Rusça çıkarımı:
  https://kaikki.org/dictionary/Russian/kaikki.org-dictionary-Russian.jsonl  (~950 MB, depoya girmez)
Sadece sözlükte OLMAYAN biçimler eklenir; vurgusu bilinen (ya da tek heceli / ё'li) olanlar alınır.
Kullanım: python scripts/extend-dict-wiktionary.py <ru.jsonl>
"""
import json
import re
import sys
from pathlib import Path

ASSETS = Path(__file__).resolve().parents[1] / "app/src/main/assets/dict"
ACUTE = "́"
VOWELS = "аеёиоуыэюя"
WORD = re.compile(r"^[а-яё]+(?:-[а-яё]+)*$")
# Dictionary.TAGS ile aynı sıra
NOUN = [f"{n}_{c}" for n in ("sg", "pl") for c in ("nom", "gen", "dat", "acc", "inst", "prep")]
VERB = ["imperative_sg", "imperative_pl", "past_m", "past_f", "past_n", "past_pl",
        "presfut_sg1", "presfut_sg2", "presfut_sg3", "presfut_pl1", "presfut_pl2", "presfut_pl3"]
ADJ = ["comparative", "superlative", "short_m", "short_f", "short_n", "short_pl"] + \
      [f"decl_{g}_{c}" for g in ("m", "f", "n", "pl") for c in ("nom", "gen", "dat", "acc", "inst", "prep")]
TAGS = ["lemma"] + NOUN + VERB + ADJ
TAG_ID = {t: i for i, t in enumerate(TAGS)}
POS = {"noun": "n", "name": "n", "verb": "v", "adj": "a"}
CASES = {"nominative": "nom", "genitive": "gen", "dative": "dat", "accusative": "acc",
         "instrumental": "inst", "prepositional": "prep"}
SKIP_SENSE = {"obsolete", "archaic", "dated"}
SKIP_FORM = {"romanization", "table-tags", "inflection-template", "class"}


def norm(w):
    return w.replace(ACUTE, "").replace("ё", "е")


def mark(raw):
    """'соба́ка' → (düz biçim, vurgulu sesli konumu, ё konumu)."""
    s = raw.strip().lower().replace("̀", "")
    stress = -1
    plain = []
    for ch in s:
        if ch == ACUTE:
            if stress < 0 and plain:
                stress = len(plain) - 1
        else:
            plain.append(ch)
    plain = "".join(plain)
    yo = plain.find("ё")
    if yo >= 0:
        stress = yo
    return plain, stress, yo


def tag_of(pos, tags):
    t = set(tags)
    case = next((v for k, v in CASES.items() if k in t), None)
    if pos == "n":
        if case:
            return f"{'pl' if 'plural' in t else 'sg'}_{case}"
        return "pl_nom" if "plural" in t else None
    if pos == "v":
        if "imperative" in t:
            return "imperative_pl" if "plural" in t else "imperative_sg"
        if "past" in t and not t & {"participle", "adverbial"}:
            for g, k in (("masculine", "past_m"), ("feminine", "past_f"), ("neuter", "past_n"), ("plural", "past_pl")):
                if g in t:
                    return k
        if t & {"present", "future"} and not t & {"participle", "adverbial"}:
            person = next((n for k, n in (("first-person", 1), ("second-person", 2), ("third-person", 3)) if k in t), None)
            if person:
                return f"presfut_{'pl' if 'plural' in t else 'sg'}{person}"
        return None
    if pos == "a":
        if "comparative" in t:
            return "comparative"
        if "superlative" in t:
            return "superlative"
        g = "pl" if "plural" in t else "f" if "feminine" in t else "n" if "neuter" in t else "m" if "masculine" in t else None
        if "short-form" in t or "short" in t:
            return f"short_{g}" if g else None
        return f"decl_{g}_{case}" if g and case else None
    return None


def main(src):
    lemmas = [l for l in (ASSETS / "lemmas.tsv").read_text(encoding="utf-8").splitlines() if l]
    forms = {}
    for line in (ASSETS / "forms.tsv").read_text(encoding="utf-8").splitlines():
        if line:
            k, v = line.split("\t", 1)
            forms[k] = v
    before = (len(lemmas), len(forms))
    new = {}
    with open(src, encoding="utf-8") as f:
        for line in f:
            d = json.loads(line)
            word = d.get("word", "")
            if not word or not WORD.match(word.lower().replace(ACUTE, "")):
                continue
            senses = [s for s in d.get("senses", []) if "form-of" not in s.get("tags", []) and "alt-of" not in s.get("tags", [])]
            senses = [s for s in senses if not SKIP_SENSE & set(s.get("tags", []))]
            glosses = [g for s in senses for g in s.get("glosses", [])]
            if not glosses:
                continue
            pos = POS.get(d.get("pos"), "o")
            all_forms = d.get("forms", [])
            head = next((x["form"] for x in all_forms if "canonical" in x.get("tags", [])), word)
            candidates = [(head, "lemma")]
            for x in all_forms:
                tags = x.get("tags", [])
                if SKIP_FORM & set(tags) or "canonical" in tags:
                    continue
                t = tag_of(pos, tags)
                if t:
                    candidates.append((x.get("form", ""), t))
            added = []
            for raw, tag in candidates:
                plain, stress, yo = mark(raw)
                if not WORD.match(plain):
                    continue
                if stress < 0 and sum(c in VOWELS for c in plain) > 1:
                    continue  # vurgusu bilinmiyor
                key = norm(plain)
                if key not in forms:
                    added.append((key, tag, stress, yo))
            if not added:
                continue
            plain, stress, _ = mark(head)
            accented = plain if stress < 0 else plain[:stress + 1] + "'" + plain[stress + 1:]
            gloss = glosses[0].replace("\t", " ").replace("|", "/").replace(":", " ").replace("\n", " ").strip()[:120]
            number = len(lemmas)
            # w: ek kelime (okunuş ve anlam için; Dictionary.known / OCR elemesi saymaz)
            lemmas.append("\t".join((accented, pos, "", gloss, "w")))
            for key, tag, stress, yo in added:
                entry = f"{number},{TAG_ID[tag]},{stress},{yo}"
                lst = new.setdefault(key, [])
                if entry not in lst and len(lst) < 8:
                    lst.append(entry)
    for k, v in new.items():
        forms[k] = "|".join(v)
    (ASSETS / "lemmas.tsv").write_bytes(("\n".join(lemmas) + "\n").encode("utf-8"))
    (ASSETS / "forms.tsv").write_bytes("".join(f"{k}\t{forms[k]}\n" for k in sorted(forms)).encode("utf-8"))
    print(f"lemmas {before[0]} -> {len(lemmas)}  forms {before[1]} -> {len(forms)}")
    for n in ("lemmas.tsv", "forms.tsv"):
        print(n, round((ASSETS / n).stat().st_size / 1e6, 1), "MB")


if __name__ == "__main__":
    main(sys.argv[1])
