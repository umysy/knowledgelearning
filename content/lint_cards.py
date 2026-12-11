"""卡片检查：数据格式 + 文字 + 出处 + 整批分布。

用法: python content/lint_cards.py content/cards/xxx.json [--sources content/sources]
「错误」必须改到 0（退出码 1）；「警告」交给审题角色逐条确认。
出处检查需要本地原文摘录目录（gitignore，不入库）；目录不存在时跳过。
"""
import argparse
import json
import re
import sys
from collections import Counter
from pathlib import Path

SUBJECTS = {"psy", "logic", "ux", "ui", "ai", "egg"}
TYPES = {"concept", "choice", "ab", "egg"}

# (正则, 说明)。命中即需改写。
TRANSLATIONESE = [
    (r"是指", "「X 是指…」定义句，改成直接说它干什么"),
    (r"当[^，。；：！？]{1,20}时", "「当…时」从句"),
    (r"因此|因而", "「因此」连接"),
    (r"尽管", "「尽管」让步从句"),
    (r"随着", "「随着…而…」"),
    (r"对于|而言", "「对于…而言」"),
    (r"进行", "「进行」虚化动词"),
    (r"作为", "「作为…」开头"),
    (r"通过[^，。；]{1,15}来", "「通过…来…」"),
    (r"一种[^，。；]{0,15}的", "「一种…的…」长定语"),
    (r"具有|具[^，。；]{0,3}性", "「具有/具…性」"),
    (r"被[^，。；]{0,6}(?:的|所)", "「被…的」被动定语"),
    (r"——", "破折号"),
]

# 用户选定极简风格（2026-12-11）：不表演口语，不打比方，不总结。
AI_FLAVOR = [
    (r"这就是|这正是|这便是", "总结句"),
    (r"等于|相当于|好比|就像", "打比方"),
    (r"其实|说白了|本质上|关键在于|值得注意|不难发现|换句话说", "过渡/强调词"),
    (r"自然|一眼|立马|一下子?就", "夸张副词"),
    (r"不信你|你看|试想", "对读者喊话"),
    (r"贼|一抹黑|踩坑|拉扯|怼|一顿|打脸|穿帮|劝退|这波", "网络梗/方言"),
]

# 卡面行话：换成大白话。
JARGON = [
    (r"被试|受试者", "行话，改成「参与者」"),
]

# 这些学科的卡必须写 apply（怎么用）。
APPLY_SUBJECTS = {"ux", "ui", "psy", "logic"}

# 字段长度上限（字符数，英文术语附注不计）。争议卡放宽到 1.5 倍。
MAX_LEN = {
    "front": 70, "title": 20, "body": 80, "insight": 30, "caveat": 30,
    "explain": 50, "back.body": 40, "back.example": 40,
    "distractorWhy": 30, "options": 15, "apply": 40,
}

# 数字出现在这些字段里时，必须能在原文摘录里找到（情景和例子里的数字可以自拟）。
FACT_FIELDS = {"body", "back.body", "explain", "insight", "title", "caveat", "apply"}

TEXT_FIELDS = ["front", "title", "body", "insight", "caveat", "explain", "apply"]


def texts(card):
    for f in TEXT_FIELDS:
        if isinstance(card.get(f), str):
            yield f, card[f]
    back = card.get("back") or {}
    for f in ("body", "example"):
        if isinstance(back.get(f), str):
            yield f"back.{f}", back[f]
    for i, s in enumerate(card.get("distractorWhy") or []):
        if s:
            yield f"distractorWhy[{i}]", s
    for i, s in enumerate(card.get("options") or []):
        yield f"options[{i}]", s


def is_str(x):
    return isinstance(x, str) and x.strip() != ""


def schema(card):
    """数据格式：缺字段、字段类型不对、答案越界。"""
    e = []
    cid = card.get("id", "")
    if not re.fullmatch(r"[a-z]+(\.[a-z0-9-]+)+", cid):
        e.append("id 格式应为 学科.分类.名字（小写字母、数字、连字符）")
    t, sub = card.get("type"), card.get("subject")
    if sub not in SUBJECTS:
        e.append(f"subject 必须是 {sorted(SUBJECTS)} 之一")
    elif cid.split(".")[0] != sub:
        e.append("id 的第一段必须等于 subject")
    if t not in TYPES:
        return e + [f"type 必须是 {sorted(TYPES)} 之一"]
    if (t == "egg") != (sub == "egg"):
        e.append("彩蛋卡的 type 和 subject 都必须是 egg")
    if not is_str(card.get("path")):
        e.append("缺 path（学科下的分类）")
    src = card.get("source") or {}
    if not (is_str(src.get("title")) and is_str(src.get("url"))):
        e.append("source 必须有 title 和 url")
    if "contested" in card and not isinstance(card["contested"], bool):
        e.append("contested 只能是 true/false")
    if t != "egg" and not is_str(card.get("front")):
        e.append("缺 front")
    if sub in APPLY_SUBJECTS and not is_str(card.get("apply")):
        e.append("UX、UI、心理学、逻辑学卡要有 apply：学了怎么用")
    if t == "concept":
        back = card.get("back") or {}
        for f in ("title", "term", "body", "example"):
            if not is_str(back.get(f)):
                e.append(f"概念卡缺 back.{f}")
    elif t == "choice":
        opts, ans, why = card.get("options"), card.get("answer"), card.get("distractorWhy")
        if not (isinstance(opts, list) and len(opts) == 4 and all(is_str(o) for o in opts)):
            e.append("选择题必须有 4 个非空选项")
            return e
        if not (isinstance(ans, int) and 0 <= ans < 4):
            e.append("answer 必须是 0–3 的下标")
            return e
        if not (isinstance(why, list) and len(why) == 4):
            e.append("distractorWhy 必须和选项一一对应（4 项）")
        else:
            for j, w in enumerate(why):
                if j == ans and w is not None:
                    e.append(f"distractorWhy[{j}] 是正确选项，应为 null")
                if j != ans and not is_str(w):
                    e.append(f"distractorWhy[{j}] 缺误选理由")
        if not is_str(card.get("explain")):
            e.append("缺 explain")
    elif t == "ab":
        mock = card.get("mock") or {}
        if not (is_str(mock.get("a")) and is_str(mock.get("b"))):
            e.append("AB 卡必须有 mock.a 和 mock.b")
        if card.get("answer") not in ("a", "b"):
            e.append("AB 卡 answer 必须是 \"a\" 或 \"b\"")
        for f in ("variable", "term", "explain"):
            if not is_str(card.get(f)):
                e.append(f"AB 卡缺 {f}")
    elif t == "egg":
        for f in ("title", "body", "insight"):
            if not is_str(card.get(f)):
                e.append(f"彩蛋卡缺 {f}")
    return e


def text_errors(card):
    out = []
    for field, s in texts(card):
        for pat, why in TRANSLATIONESE + AI_FLAVOR + JARGON:
            for m in re.finditer(pat, s):
                out.append(f"{field}: 「{m.group(0)}」{why}")
        limit = MAX_LEN.get(field.split("[")[0])
        if limit and card.get("contested"):
            limit = int(limit * 1.5)
        n = len(re.sub(r"（[A-Za-z][^）]*）", "", s))
        if limit and n > limit:
            out.append(f"{field}: {n} 字，超过上限 {limit}")
        for clause in re.split(r"[，。；：！？、\n]", s):
            if clause.count("的") >= 3:
                out.append(f"{field}: 一个分句里 3 个以上「的」：{clause}")
    front = card.get("front", "")
    if re.sub(r"「[^」]*」", "", front).count("？") > 1:  # 引号里的台词不算
        out.append("front: 一张卡只问一个问题（问号 >1）")
    if re.search(r"吗？\s*$", front):
        out.append("front: 以「吗？」结尾的是非题")
    if card.get("type") == "choice" and not re.search(r"（[A-Za-z]", card.get("explain", "")):
        out.append("explain: 专业名词首次出现要附英文，格式「中文（English）」")
    if card.get("type") == "choice" and isinstance(card.get("answer"), int):
        m = re.search(r"哪(?:种|条|个|一项)([^？]{1,6})？\s*$", front)
        if m:
            kind = m.group(1)
            opts = card["options"]
            same = [o for o in opts if o.endswith(kind)]
            if len(same) == 1 and opts[card["answer"]].endswith(kind):
                out.append(f"front: 题干问「哪…{kind}」，只有正确选项以「{kind}」结尾，靠后缀能猜")
    if card.get("type") == "concept":
        title = re.sub(r"（[^）]*）", "", (card.get("back") or {}).get("title", ""))
        for word in re.split(r"\s*vs\s*|[、/]", title):
            if word.strip() and word.strip() in front:
                out.append(f"front: 正面出现了答案「{word.strip()}」")
    return out


def warnings(card):
    w = []
    if card.get("type") == "choice" and isinstance(card.get("answer"), int):
        lens = [len(o) for o in card["options"]]
        ans = card["answer"]
        if lens[ans] > max(l for j, l in enumerate(lens) if j != ans):
            w.append(f"正确选项最长 {lens}，确认不是靠长度能猜出来")
    return w


def load_sources(d):
    blocks = []
    for f in sorted(Path(d).glob("**/*.md")):
        txt = f.read_text(encoding="utf-8")
        blocks += [b for b in re.split(r"\n(?=## )", txt) if b.strip()]
    return blocks


def source_checks(card, blocks):
    err, warn = [], []
    url = (card.get("source") or {}).get("url", "")
    if url.startswith("docs/"):  # 项目内文档作出处
        return err, warn
    block = "\n".join(b for b in blocks if url and url in b)  # 同一出处可能摘在多个文件里
    if not block:
        return [f"出处 {url} 在原文摘录里找不到，先摘录再出卡"], warn
    heads = [b.split("\n", 1)[0] for b in blocks if url in b]
    if any(re.search(r"未抓取|需核实", h) for h in heads) and not card.get("caveat"):
        err.append("出处摘录标着「未抓取/需核实」，卡上必须有 caveat")
    for field, s in texts(card):
        if field.split("[")[0] not in FACT_FIELDS:
            continue
        for num in re.findall(r"\d+(?:\.\d+)?", s):
            if num not in block:
                warn.append(f"{field}: 数字 {num} 在出处摘录里找不到")
    return err, warn


def batch_warnings(cards):
    w = []
    pos = Counter(c["answer"] for c in cards if c.get("type") == "choice" and isinstance(c.get("answer"), int))
    n = sum(pos.values())
    if n >= 8 and max(pos.values()) / n > 0.4:
        w.append(f"选择题答案位置分布不均 {dict(sorted(pos.items()))}")
    ab = Counter(c.get("answer") for c in cards if c.get("type") == "ab")
    m = sum(ab.values())
    if m >= 4 and max(ab.values()) / m > 0.7:
        w.append(f"AB 卡好图位置分布不均 {dict(ab)}")
    subs = [c.get("subject") for c in cards]
    dup = [k for k, v in Counter(c.get("id") for c in cards).items() if v > 1]
    if dup:
        w.append(f"id 重复：{dup}")
    return w, subs


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("cards")
    ap.add_argument("--sources", default="content/sources")
    a = ap.parse_args()
    cards = json.loads(Path(a.cards).read_text(encoding="utf-8"))
    blocks = load_sources(a.sources) if Path(a.sources).is_dir() else None
    n_err = n_warn = 0
    for c in cards:
        cid = c.get("id", "?")
        errs = schema(c)
        if not errs:
            errs += text_errors(c)
        warns = warnings(c) if not errs else []
        if blocks is not None and not schema(c):
            se, sw = source_checks(c, blocks)
            errs += se
            warns += sw
        for p in errs:
            print(f"错误  {cid}  {p}")
        for p in warns:
            print(f"警告  {cid}  {p}")
        n_err += len(errs)
        n_warn += len(warns)
    bw, _ = batch_warnings(cards)
    for p in bw:
        print(f"警告  整批  {p}")
    n_warn += len(bw)
    if blocks is None:
        print(f"（没有找到原文摘录目录 {a.sources}，跳过出处检查）")
    print(f"\n{len(cards)} 张卡，{n_err} 个错误，{n_warn} 个警告")
    return 1 if n_err else 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
