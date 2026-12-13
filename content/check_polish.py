"""润色前后对比：润色只能改措辞，事实一个字都不能动。

用法:
  python content/check_polish.py content/cards/某批.json content/drafts/某批.json           # 只检查
  python content/check_polish.py content/cards/某批.json content/drafts/某批.json --merge   # 没有错误就把草稿合进正式文件

润色者只写 content/drafts/ 里的草稿，不碰正式卡片。
错误（退出码 1）：可改字段以外的任何东西变了；某个字段里的数字或单位变了；英文术语附注变了。
最后逐张打印改动的句子。合并后再跑 lint_cards.py：改过的句子如果是依据清单里登记的原话，会提示去更新依据。
"""
import argparse
import json
import re
import shutil
import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from lint_cards import NUM_RE, texts  # noqa: E402

# 润色可以改的文字。选项、答案、术语、标题、出处、caveat、goal 等一律不能动。
POLISHABLE = {"front", "back.body", "back.example", "explain", "apply", "body", "insight", "distractorWhy"}
EN = re.compile(r"（[A-Za-z][^）]*）")


def frozen_view(card):
    """把可改的文字换成占位，剩下的部分前后必须完全一样。"""
    c = json.loads(json.dumps(card))
    for k in ("front", "explain", "apply", "insight"):
        if k in c:
            c[k] = "…"
    if c.get("type") == "egg" and "body" in c:
        c["body"] = "…"
    if isinstance(c.get("back"), dict):
        for k in ("body", "example"):
            if k in c["back"]:
                c["back"][k] = "…"
    if isinstance(c.get("distractorWhy"), list):
        c["distractorWhy"] = [None if w is None else "…" for w in c["distractorWhy"]]
    return c


def nums(s):
    return Counter(re.sub(r"\s+", "", m) for m in NUM_RE.findall(s))


def compare(a, b):
    errs = []
    if [c["id"] for c in a] != [c["id"] for c in b]:
        return ["卡片数量或顺序变了"]
    for x, y in zip(a, b):
        cid = x["id"]
        fx, fy = frozen_view(x), frozen_view(y)
        for k in sorted(set(fx) | set(fy)):
            if fx.get(k) != fy.get(k):
                errs.append(f"{cid}  不能改的字段 {k} 变了")
        tx, ty = dict(texts(x)), dict(texts(y))
        for field in tx.keys() & ty.keys():
            if field.split("[")[0] not in POLISHABLE:
                continue
            if nums(tx[field]) != nums(ty[field]):
                errs.append(f"{cid}  {field} 的数字或单位变了：{sorted(nums(tx[field]).elements())} → {sorted(nums(ty[field]).elements())}")
            if EN.findall(tx[field]) != EN.findall(ty[field]):
                errs.append(f"{cid}  {field} 的英文术语附注变了")
    return errs


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("before", type=Path)
    ap.add_argument("after", type=Path)
    ap.add_argument("--merge", action="store_true")
    o = ap.parse_args()
    a = json.loads(o.before.read_text(encoding="utf-8"))
    b = json.loads(o.after.read_text(encoding="utf-8"))
    errs = compare(a, b)
    for e in errs:
        print(f"错误  {e}")
    if len(errs) == 1 and errs[0] == "卡片数量或顺序变了":
        return 1
    print("\n—— 改动的句子 ——")
    for x, y in zip(a, b):
        old = dict(texts(x))
        diff = [(f, old.get(f), s) for f, s in texts(y) if old.get(f) != s]
        if diff:
            print(f"\n{x['id']}")
            for f, before, after in diff:
                print(f"  [{f}]\n    - {before}\n    + {after}")
    print(f"\n{len(errs)} 个错误")
    if errs:
        return 1
    if o.merge:
        shutil.copyfile(o.after, o.before)
        o.after.unlink()
        print(f"已合并到 {o.before}，草稿已删除。接着运行 python content/lint_cards.py")
    return 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
