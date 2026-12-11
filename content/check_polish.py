"""润色前后对比：确认润色只动了措辞，没动事实。

用法: python content/check_polish.py 润色前.json 润色后.json
不可改字段变了、冒出新数字 → 错误（退出码 1）；数字被删掉 → 警告，人工确认删得对不对。
最后逐张打印改动的句子，供逐句通读。
"""
import json
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from lint_cards import texts  # noqa: E402

FROZEN = ["id", "subject", "path", "type", "answer", "term", "variable", "mock", "source", "contested"]


def numbers(card):
    return {n for _, s in texts(card) for n in re.findall(r"\d+(?:\.\d+)?", s)}


def main(before, after):
    a = json.loads(Path(before).read_text(encoding="utf-8"))
    b = json.loads(Path(after).read_text(encoding="utf-8"))
    err = warn = 0
    if [c["id"] for c in a] != [c["id"] for c in b]:
        print("错误  卡片数量或顺序变了")
        return 1
    for x, y in zip(a, b):
        cid = x["id"]
        for k in FROZEN:
            if x.get(k) != y.get(k):
                print(f"错误  {cid}  不可改字段 {k} 变了")
                err += 1
        for k in ("title", "term"):
            if (x.get("back") or {}).get(k) != (y.get("back") or {}).get(k):
                print(f"错误  {cid}  不可改字段 back.{k} 变了")
                err += 1
        if len(x.get("options") or []) != len(y.get("options") or []):
            print(f"错误  {cid}  选项数量变了")
            err += 1
        new, lost = numbers(y) - numbers(x), numbers(x) - numbers(y)
        if new:
            print(f"错误  {cid}  冒出新数字 {sorted(new)}")
            err += 1
        if lost:
            print(f"警告  {cid}  删掉了数字 {sorted(lost)}")
            warn += 1
    print("\n—— 改动的句子 ——")
    for x, y in zip(a, b):
        old = dict(texts(x))
        diff = [(f, old.get(f), s) for f, s in texts(y) if old.get(f) != s]
        if diff:
            print(f"\n{x['id']}")
            for f, o, s in diff:
                print(f"  [{f}]\n    - {o}\n    + {s}")
    print(f"\n{err} 个错误，{warn} 个警告")
    return 1 if err else 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main(sys.argv[1], sys.argv[2]))
