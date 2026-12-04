"""Regenerate the versioned SentenceLab packs from bilingual authored rows."""
from collections import defaultdict
import json
from pathlib import Path
import random
import re

ROOT = Path(__file__).resolve().parents[1]
DEST = ROOT / "storage/src/main/assets/packs"
BARE = re.compile(r"[A-Za-z0-9]+(?:['’-][A-Za-z0-9]+)*")
INSTRUCTIONS = "Read the first speaker's line and put words in order to complete the reply."


def build():
    groups = defaultdict(list)
    seen = set()
    for line_no, line in enumerate((ROOT / "tools/question_bank.txt").read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        if line.startswith("# "):
            level, tags, defaults, en, ru, decoy_en, decoy_ru = line[2:].split("|")
            groups[level].append({"id": f"{tags.split(',')[0]}-{len(groups[level]) + 1}",
                                  "type": "build_a_sentence", "instructions": INSTRUCTIONS, "items": []})
            continue
        prompt, sentence, translation, *extra = line.split("|")
        decoys = (extra[0] if extra and extra[0] else defaults).split()
        alternatives = extra[1:] if extra else []
        task = groups[level][-1]
        item_id = f"{task['id']}-{len(task['items']) + 1:02d}"
        assert sentence[-1] in ".?!", (line_no, sentence)
        words = sentence[:-1].split()
        assert 8 <= len(words) <= 14, (line_no, len(words), sentence)
        assert all(BARE.fullmatch(word) for word in words + decoys), (line_no, words, decoys)
        assert (prompt, sentence) not in seen and prompt != sentence, (line_no, prompt)
        seen.add((prompt, sentence))
        fixed = len(task["items"]) % 3 == 0 and not alternatives
        hint = words[0] + " " if fixed else ""
        key = words[1:] if fixed else words[:]
        assert not set(key) & set(decoys) and 1 <= len(decoys) <= 2, (line_no, key, decoys)
        token_order = list(enumerate(key + decoys))
        random.Random(item_id).shuffle(token_order)
        indices = {original: index for index, (original, _) in enumerate(token_order)}
        bank = [token for _, token in token_order]
        item = {
            "id": item_id, "prompt": prompt,
            "template": hint + " ".join(f"[[{i + 1}]]" for i in range(len(key))) + sentence[-1],
            "bank": bank, "answers": [indices[i] for i in range(len(key))],
            "correct_sentence": sentence, "explanation": en,
            "sentencelab": {"level": level, "tags": tags.split(","), "translation_ru": translation,
                            "explanation_ru": ru, "distractors_en": decoy_en, "distractors_ru": decoy_ru},
        }
        if alternatives:
            keys = []
            for variant in alternatives:
                assert variant[-1] == sentence[-1], (line_no, variant)
                available = list(enumerate(bank))
                answer = []
                for token in variant[:-1].split():
                    index, text = next(pair for pair in available if pair[1].casefold() == token.casefold())
                    answer.append(index)
                    available.remove((index, text))
                keys.append({"answers": answer, "correct_sentence": variant})
            item["sentencelab"]["alternatives"] = keys
        task["items"].append(item)
    for level, tasks in groups.items():
        write_pack(f"core-{level.lower()}-v1", f"SentenceLab · {level}", tasks)
    source = groups["B1"] + groups["B2"]
    phrase_tasks = []
    for task in source:
        original = task["items"][0]
        if original["template"].startswith("[[") or original["sentencelab"].get("alternatives"):
            continue
        words = original["correct_sentence"][:-1].split()
        # These chunks only appear in the optional phrase mode.
        phrases = [" ".join(words[i:i+2]) for i in range(1, len(words), 2)]
        distractor = next(token for index, token in enumerate(original["bank"]) if index not in original["answers"])
        item = dict(original, bank=phrases + [distractor], answers=list(range(len(phrases))),
                    template=words[0] + " " + " ".join(f"[[{i+1}]]" for i in range(len(phrases))) +
                    original["correct_sentence"][-1],
                    sentencelab=dict(original["sentencelab"], format="PHRASES"))
        phrase_tasks.append(dict(task, items=[item]))
    write_pack("phrase-practice-v1", "SentenceLab · Phrases", phrase_tasks)
    print(f"{len(seen)} word exercises and {len(phrase_tasks)} phrase exercises")


def write_pack(identifier, title, tasks):
    DEST.mkdir(parents=True, exist_ok=True)
    pack = {"meta": {"schema_version": "toefl-2026.v1", "test_id": identifier, "title": title,
                     "scope": "task", "created": "2026-12-04"}, "writing": {"tasks": tasks}}
    (DEST / f"{identifier}.json").write_text(json.dumps(pack, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    build()
