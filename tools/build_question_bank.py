"""Compile reviewed, hand-segmented English dialogues into deterministic JSON packs."""
from collections import Counter, defaultdict
import argparse
import json
from pathlib import Path
import random
import re

ROOT = Path(__file__).resolve().parents[1]
DEST = ROOT / "storage/src/main/assets/packs"
SOURCE = ROOT / "tools/content"
LEVELS = ("A2", "B1", "B2", "C1")
TOPICS = set("classes assignments campus libraries study_groups registration internships workplace travel transit shopping restaurants sports hobbies music movies technology social personal plans".split())
TOKEN = re.compile(r"[^\W_]+(?:['’-][^\W_]+)*(?: [^\W_]+(?:['’-][^\W_]+)*)*", re.UNICODE)


def exact_sentence(parts):
    text = re.sub(r" +([,.?])", r"\1", " ".join(parts))
    return text[0].upper() + text[1:]


def read_level(level):
    task = None
    for n, line in enumerate((SOURCE / f"{level.lower()}.txt").read_text(encoding="utf-8").splitlines(), 1):
        at = f"{level}:{n}"
        if not line.strip() or line.startswith("##"):
            continue
        if line.startswith("# "):
            group, tags, short, detail, examples = line[2:].split("|")
            examples = examples.split("~")
            assert len(examples) in (1, 2) and all(examples) and short and detail, at
            task = {"id": group, "type": "build_a_sentence", "instructions": "Arrange the words and phrases to complete the reply.", "items": []}
            yield task
            continue
        topic, prompt, markup, *optional = line.split("|")
        assert task is not None and topic in TOPICS and prompt.endswith(("?", ".", "!")), at
        tokens, template, reply = [], [], []
        for part in map(str.strip, markup.split("/")):
            if part.startswith("{") and part.endswith("}"):
                text = part[1:-1]
                assert text and not any(c in text for c in "{}[]"), at
                template.append(text)
                reply.append(text)
            else:
                assert TOKEN.fullmatch(part) and len(part.split()) <= 4, (at, part)
                tokens.append(part)
                template.append(f"[[{len(tokens)}]]")
                reply.append(part)
        assert 4 <= len(tokens) <= 7 and 6 <= len(" ".join(reply).split()) <= 19, (at, tokens, reply)
        assert template[-1].endswith((".", "?")), at
        notes = dict(pair.split("=", 1) for pair in optional[0].split("~")) if optional and optional[0] else {}
        assert len(notes) <= 2 and not {s.lower() for s in tokens} & {s.lower() for s in notes}, (at, notes)
        assert all(TOKEN.fullmatch(token) and reason for token, reason in notes.items()), (at, notes)
        item_id = f"{task['id']}-{len(task['items']) + 1:02d}"
        order = list(enumerate(tokens + list(notes)))
        random.Random(item_id).shuffle(order)
        if [i for i, _ in order[:len(tokens)]] == list(range(len(tokens))):
            order.reverse()
        indices = {old: new for new, (old, _) in enumerate(order)}
        bank = [token for _, token in order]
        education = {"format": "MIXED", "level": level, "tags": tags.split(","), "topic": topic,
                     "detail": detail, "examples": examples, "distractor_notes": notes}
        if len(optional) > 1:
            alternatives = []
            for variant in optional[1].split("~"):
                choice = [p.strip() for p in variant.split("/")]
                assert Counter(choice) == Counter(tokens), (at, choice)
                available = list(enumerate(bank))
                ids = []
                for word in choice:
                    token = next(pair for pair in available if pair[1] == word)
                    ids.append(token[0])
                    available.remove(token)
                movable = iter(choice)
                sentence = exact_sentence([next(movable) if part.startswith("[[") else part for part in template])
                assert sentence != exact_sentence(reply), at
                alternatives.append({"answers": ids, "correct_sentence": sentence})
            education["alternatives"] = alternatives
        task["items"].append({"id": item_id, "prompt": prompt,
                              "template": re.sub(r" +([,.?])", r"\1", " ".join(template)),
                              "bank": bank, "answers": [indices[i] for i in range(len(tokens))],
                              "correct_sentence": exact_sentence(reply), "explanation": short, "sentencelab": education})


def build(counts, check):
    data = {}
    seen = set()
    ids = set()
    stats = defaultdict(Counter)
    for level, target in zip(LEVELS, counts, strict=True):
        tasks = list(read_level(level))
        assert sum(len(task["items"]) for task in tasks) == target, (level, target, [len(t["items"]) for t in tasks])
        for task in tasks:
            assert task["id"] not in ids and 1 <= len(task["items"]) <= 10, task["id"]
            ids.add(task["id"])
            for item in task["items"]:
                key = item["correct_sentence"].lower()
                assert key not in seen, key
                seen.add(key)
                education = item["sentencelab"]
                stats["difficulty"][level] += 1
                stats["blanks"][len(item["answers"])] += 1
                stats["distractors"][len(education["distractor_notes"])] += 1
                stats["topic"][education["topic"]] += 1
                stats["primary_grammar"][education["tags"][0]] += 1
                stats["grammar_tags"].update(education["tags"])
                stats["reply"]["question" if key.endswith("?") else "statement"] += 1
                stats["lead"]["question" if item["prompt"].endswith("?") else "statement"] += 1
                stats["uses_phrases"][any(" " in item["bank"][i] for i in item["answers"])] += 1
                stats["reply_words"][len(key.split())] += 1
                before, *middle, after = re.split(r"\[\[\d+]]", item["template"])
                placements = [p for p, text in [("start", before), ("middle", "".join(middle)), ("end", after)]
                              if any(ch.isalpha() for ch in text)]
                stats["fixed"]["+".join(placements) or "none"] += 1
        pack_id = f"toefl-{level.lower()}-v2"
        data[f"{pack_id}.json"] = {
            "meta": {"schema_version": "toefl-2026.v1", "test_id": pack_id, "title": f"TOEFL iBT · {level}",
                     "scope": "task", "created": "2026-12-04"}, "writing": {"tasks": tasks},
        }
    assert not {p.name for p in DEST.glob("*.json")} - data.keys(), "Remove retired generated packs from active assets"
    for name, pack in data.items():
        content = json.dumps(pack, ensure_ascii=False, indent=2) + "\n"
        path = DEST / name
        if check:
            assert path.exists() and path.read_text(encoding="utf-8") == content, f"Stale generated pack: {name}"
        else:
            path.write_text(content, encoding="utf-8")
    print(json.dumps(stats, indent=2, sort_keys=True))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Verify committed pack contents instead of writing")
    parser.add_argument("--counts", nargs=4, type=int, default=[45, 105, 120, 30], metavar=("A2", "B1", "B2", "C1"))
    args = parser.parse_args()
    build(args.counts, args.check)
