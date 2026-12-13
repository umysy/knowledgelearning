"""给独立审题员准备一份审题包：先盲答，再逐张看卡片、依据原句、检查警告和相近考点。

用法: python content/review_pack.py content/cards/某批.json > content/drafts/某批-review-pack.md
（草稿目录不入库；审题包里有原文摘句，不能提交。）
"""
import json
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import lint_cards as L  # noqa: E402


def main(path):
    path = Path(path)
    cards = json.loads(path.read_text(encoding="utf-8"))
    basis = L.load_basis()
    everything = [c for f in sorted(L.CARDS_DIR.glob("*.json")) for c in json.loads(f.read_text(encoding="utf-8"))]
    lint = subprocess.run([sys.executable, str(Path(L.__file__)), str(path)], capture_output=True, text=True, encoding="utf-8").stdout
    out = [f"# 审题包：{path.stem}（{len(cards)} 张）", "",
           "## 第一步：盲答", "先只看题目作答，写下你的答案和把握，再往下看。", ""]
    for i, c in enumerate(cards, 1):
        if c["type"] == "egg":
            continue
        out.append(f"{i}. `{c['id']}` " + c['front'].replace(chr(10), ' '))
        if c["type"] == "choice":
            out += [f"   - {chr(65 + j)}. {o}" for j, o in enumerate(c["options"])]
        if c["type"] == "ab":
            out.append(f"   - 两张图见 content/mocks/{c['id']}-a.png 和 -b.png")
    out += ["", "## 第二步：逐张审", ""]
    for c in cards:
        out += [f"### {c['id']}", "", "```json", json.dumps(c, ensure_ascii=False, indent=1), "```", "", "依据："]
        for it in basis.get(c["id"], []):
            src = f" ← {it['url']}\n  > {it['quote']}" if it.get("quote") else ""
            how = f"\n  推导：{it['how']}" if it.get("how") else ""
            out.append(f"- [{it['kind']}] {it['field']}：{it['claim']}{src}{how}")
        mine = [line for line in lint.splitlines() if f"  {c['id']}  " in line]
        if mine:
            out += ["", "检查脚本：", *[f"- {m}" for m in mine]]
        near = [o["id"] for o in everything if o["id"] != c["id"] and o.get("goal") and c.get("goal")
                and len(L.bigrams(o["goal"]) & L.bigrams(c["goal"])) / max(1, len(L.bigrams(o["goal"]) | L.bigrams(c["goal"]))) >= 0.3]
        out += ["", f"考点：{c.get('goal')}" + (f"（相近：{', '.join(near)}）" if near else ""), ""]
    print("\n".join(out))


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main(sys.argv[1])
