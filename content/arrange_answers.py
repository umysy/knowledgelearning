"""给选择题安排正确答案的位置，让全库四个位置大致一样多。

用法: python content/arrange_answers.py content/cards/某批.json
只调整这个文件里的选择题；其他正式卡片的位置算进统计，但不改动。
选项和它的误选理由一起移动，answer 跟着更新；依据清单
content/sources/basis/某批.json 里的 distractorWhy[i]、options[i] 也改成新序号，所以不会错位。
"""
import json
import re
import sys
from collections import Counter
from pathlib import Path

CARDS = Path(__file__).resolve().parent / "cards"
BASIS = Path(__file__).resolve().parent / "sources" / "basis"


def move(card, to):
    """把正确选项挪到位置 to，其余选项保持原来的相对顺序。"""
    ans = card["answer"]
    order = [i for i in range(4) if i != ans]
    order.insert(to, ans)
    card["options"] = [card["options"][i] for i in order]
    card["distractorWhy"] = [card["distractorWhy"][i] for i in order]
    card["answer"] = to
    return order


def renumber(items, order):
    """依据清单里按旧序号写的字段，改成选项移动后的新序号。"""
    for item in items:
        m = re.fullmatch(r"(distractorWhy|options)\[(\d)\]", item.get("field", ""))
        if m:
            item["field"] = f"{m[1]}[{order.index(int(m[2]))}]"


def main(path):
    path = Path(path).resolve()
    target = json.loads(path.read_text(encoding="utf-8"))
    others = [c for f in sorted(CARDS.glob("*.json")) if f.resolve() != path
              for c in json.loads(f.read_text(encoding="utf-8"))]
    basis_path = BASIS / path.name
    basis = json.loads(basis_path.read_text(encoding="utf-8")) if basis_path.exists() else {}
    count = Counter(c["answer"] for c in others if c.get("type") == "choice")
    for c in sorted((c for c in target if c.get("type") == "choice"), key=lambda c: c["id"]):
        to = min(range(4), key=lambda i: (count[i], i))
        if c["answer"] != to:
            order = move(c, to)
            renumber(basis.get(c["id"], []), order)
        count[to] += 1
    path.write_text(json.dumps(target, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    if basis_path.exists():
        basis_path.write_text(json.dumps(basis, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"全库答案位置：{dict(sorted(count.items()))}")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main(sys.argv[1])
