"""卡片检查：数据格式、文字、依据、AB 图、全库分布。

用法:
  python content/lint_cards.py                      # 检查 content/cards/ 下的全部正式卡片
  python content/lint_cards.py 某批.json ...         # 只看这几个文件（全库检查仍然带上正式卡片）
  python content/lint_cards.py --require-sources    # 出卡时用：没有本地依据目录就报错

「错误」必须改到 0（退出码 1）；「警告」每条都要在审题记录里写明处理结果。
依据检查需要本地的 content/sources/（版权原因不入库）。云端没有这个目录，只跑其余检查。
"""
import argparse
import hashlib
import json
import re
import sys
import unicodedata
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from render_mocks import CSS, mock_sides  # noqa: E402

ROOT = Path(__file__).resolve().parent
CARDS_DIR = ROOT / "cards"
SOURCES = ROOT / "sources"
MOCKS = ROOT / "mocks"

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

JARGON = [(r"被试|受试者", "行话，改成「参与者」")]

# 这些学科的卡必须写 apply（怎么用）。
APPLY_SUBJECTS = {"ux", "ui", "psy", "logic"}

# 字段长度上限（字符数，英文术语附注不计）。争议卡放宽到 1.5 倍。
MAX_LEN = {
    "front": 70, "title": 20, "body": 80, "insight": 30, "caveat": 30,
    "explain": 50, "back.title": 20, "back.body": 40, "back.example": 40,
    "distractorWhy": 30, "options": 15, "apply": 40, "goal": 40,
}

TEXT_FIELDS = ["front", "title", "body", "insight", "caveat", "explain", "apply"]

# 讲事实的字段：每一段都要在依据清单里登记出处（例子可以登记成自拟情景），里面的数字要有着落。
# 题干和选项是出题用的情景，可以自拟；caveat 是我们自己的提醒。
FACT_FIELDS = {"notes", "back.title", "back.body", "back.example", "explain", "apply", "body", "insight", "title", "distractorWhy"}

# 数字连同单位一起看：「400 毫秒」改成「400 秒」也算事实变了。
NUM_RE = re.compile(r"\d+(?:\.\d+)?(?:\s*(?:毫秒|ms|秒|分钟|小时|天|周|个月|年代|年|%|％|倍|px|dp|pt|°C|℃|岁|人|个|次|字|项|张|:1|：1))?")

KINDS = {"quote", "derived", "scenario", "unverified"}
COPY_RUN = 20  # 和原文连续相同的字数上限


def texts(card):
    """卡片上所有给人看的文字：(字段, 文字)。"""
    for f in TEXT_FIELDS:
        if isinstance(card.get(f), str):
            yield f, card[f]
    back = card.get("back") or {}
    for f in ("title", "body", "example"):
        if isinstance(back.get(f), str):
            yield f"back.{f}", back[f]
    for i, s in enumerate(card.get("distractorWhy") or []):
        if s:
            yield f"distractorWhy[{i}]", s
    for i, s in enumerate(card.get("notes") or []):
        yield f"notes[{i}]", s
    for i, s in enumerate(card.get("options") or []):
        if isinstance(s, str):
            yield f"options[{i}]", s


def base(field):
    return field.split("[")[0]


def is_str(x):
    return isinstance(x, str) and x.strip() != ""


def norm(s):
    """比对原句用：全角半角统一、引号统一、去掉空白、小写。"""
    s = unicodedata.normalize("NFKC", s).replace("­", "")
    s = re.sub(r"[‘’′`]", "'", s)
    s = re.sub(r"[“”″]", '"', s)
    s = re.sub(r"[‐‑‒–—―]", "-", s)
    return re.sub(r"\s+", "", s).lower()


# ---------- 单张卡 ----------

def schema(card):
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
    if not is_str(card.get("goal")):
        e.append("缺 goal：一句话写清「刷完这张卡，应该会什么」")
    src = card.get("source") or {}
    if not (is_str(src.get("title")) and is_str(src.get("url"))):
        e.append("source 必须有 title 和 url")
    if "contested" in card and not isinstance(card["contested"], bool):
        e.append("contested 只能是 true/false")
    if t != "egg" and not is_str(card.get("front")):
        e.append("缺 front")
    for key in ("notes", "mergedFrom"):
        values = card.get(key, [])
        if not isinstance(values, list) or not all(is_str(v) for v in values):
            e.append(f"{key} 必须是非空字符串组成的列表")
        elif key == "notes" and (len(values) > 5 or any(len(v) > 65 for v in values)):
            e.append("辨析与应用最多五条，每条不超过65字")
    if t == "egg" and ("notes" in card or "mergedFrom" in card):
        e.append("彩蛋不承接合并学习卡")
    if "knowledgeKey" in card and not is_str(card["knowledgeKey"]):
        e.append("knowledgeKey 不能为空")
    if "recall" in card:
        r = card["recall"]
        if t == "egg" or not is_str(card.get("apply")):
            e.append("双向自测只用于有实际用法 apply 的学习卡")
        if not isinstance(r, dict) or not all(is_str(r.get(k)) for k in ("name", "hook", "question", "answer")):
            e.append("recall 要写术语 name、助记 hook、应用题 question 和原理与做法 answer")
        elif r["name"] in r["answer"]:
            e.append("recall.answer 用来反向猜名，不能泄露术语")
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
            return e + ["选择题必须有 4 个非空选项"]
        if len(set(opts)) < 4:
            e.append("选项有重复")
        if not (isinstance(ans, int) and 0 <= ans < 4):
            return e + ["answer 必须是 0–3 的下标"]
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
        if not (is_str(mock.get("html")) and is_str(mock.get("a")) and is_str(mock.get("b"))):
            e.append("AB 卡的 mock 要有 html（共同的界面，变化处写 {{v}}）和 a、b 两个取值")
        elif "{{v}}" not in mock["html"]:
            e.append("mock.html 里没有 {{v}}：两张图要从同一段 HTML 生成")
        elif mock["a"] == mock["b"]:
            e.append("mock.a 和 mock.b 一样，两张图没有区别")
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


# 不能用的来源：域名 → 原因
BANNED_SOURCES = {
    "openstax.org": "OpenStax 每页注明未经书面许可不得输入大语言模型或生成式 AI",
}


def banned(url):
    return next((why for host, why in BANNED_SOURCES.items() if host in (url or "")), None)


def text_errors(card):
    out = []
    why = banned((card.get("source") or {}).get("url"))
    if why:
        out.append(f"source: 不能用这个来源，{why}")
    for field, s in list(texts(card)) + [("goal", card.get("goal", ""))]:
        if field != "goal":
            for pat, why in TRANSLATIONESE + AI_FLAVOR + JARGON:
                for m in re.finditer(pat, s):
                    out.append(f"{field}: 「{m.group(0)}」{why}")
        limit = MAX_LEN.get(base(field))
        if limit and card.get("contested"):
            limit = int(limit * 1.5)
        n = len(re.sub(r"（[A-Za-z][^）]*）", "", s))
        if limit and n > limit:
            out.append(f"{field}: {n} 字，超过上限 {limit}")
        if field == "goal":
            continue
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
    if card.get("type") == "choice":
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


BRANDS = ("12306", "微信", "支付宝", "淘宝", "天猫", "京东", "拼多多", "美团", "饿了么", "抖音", "快手", "小红书", "B站", "哔哩哔哩", "知乎", "微博", "滴滴", "高德", "百度", "QQ", "钉钉", "飞书", "网易云")
CN_DIGITS = str.maketrans("0123456789", "零一二三四五六七八九")


# 用户确认过、不用再报的警告：(卡片 id, 警告里的一段话)
ACCEPTED = [
    ("ui.emphasis.von-restorff", "改了不止一个样式"),  # 2026-12-14 确认：「整体突出」就是几项样式合起来
]


def shared_run(a, b):
    """a 里最长的、也出现在 b 里的连续片段有几个字。"""
    best = 0
    for i in range(len(a)):
        j = i + best + 1
        while j <= len(a) and a[i:j] in b:
            best = j - i
            j += 1
    return best


def warnings(card):
    w = []
    if card.get("type") == "choice":
        opts, ans = card["options"], card["answer"]
        lens = [len(o) for o in opts]
        others = [l for j, l in enumerate(lens) if j != ans]
        if lens[ans] > max(others):
            w.append(f"正确选项最长 {lens}，确认不是靠长度能猜出来")
        if lens[ans] < min(others):
            w.append(f"正确选项最短 {lens}，确认不是靠长度能猜出来")
        flat = lambda t: re.sub(r"[，。？！「」、\s]", "", t).translate(CN_DIGITS)
        runs = [shared_run(flat(o), flat(card.get("front", ""))) for o in opts]
        rest = max(r for j, r in enumerate(runs) if j != ans)
        if runs[ans] >= 3 and runs[ans] >= rest + 2:
            w.append(f"正确选项「{opts[ans]}」和题干字面重合最多（连续 {runs[ans]} 字相同，其他选项最多 {rest} 字），确认不是靠字面呼应猜出来")
    scene = card.get("front", "") + (card.get("back") or {}).get("example", "")
    named = [b for b in BRANDS if b in scene]
    if named:
        w.append(f"情景提到真实产品「{'、'.join(named)}」，确认写的是它真有的样子，没把虚构的毛病安在它身上")
    if card.get("type") == "ab":
        for side in ("a", "b"):
            if ";" in card["mock"][side].strip().rstrip(";"):
                w.append(f"mock.{side} 改了不止一个样式（{card['mock'][side]}），确认 variable 写的就是这几项合起来")
                break
    return w


# ---------- 依据 ----------

def load_raw():
    """本地抓取的原文：url → 正文。由 content/fetch_source.py 写入 content/sources/raw/。"""
    out = {}
    for f in (SOURCES / "raw").glob("*.txt"):
        head, _, body = f.read_text(encoding="utf-8").partition("\n\n")
        meta = dict(line.split(": ", 1) for line in head.splitlines() if ": " in line)
        out[meta.get("URL", "")] = (norm(body), meta)
    return out


def load_basis():
    out = {}
    for f in (SOURCES / "basis").glob("*.json"):
        for cid, items in json.loads(f.read_text(encoding="utf-8")).items():
            out[cid] = items
    return out


def raw_for(url, raw):
    if url.startswith("docs/") or url.startswith(".claude/"):
        p = ROOT.parent / url
        return (norm(p.read_text(encoding="utf-8")), {"Via": "repo"}) if p.exists() else None
    return raw.get(url)


def basis_checks(card, items, raw):
    err, warn = [], []
    if not items:
        return ["依据清单里没有这张卡（content/sources/basis/）"], warn
    for n, it in enumerate(items):
        why = banned(it.get("url"))
        if why:
            err.append(f"依据[{n}] 不能用这个来源，{why}")
    fields = dict(texts(card))
    covered = Counter()
    nums_ok = {}  # 字段 → 有出处支撑的数字
    bodies = set()  # 用到的原文，最后统一查照抄
    for i, it in enumerate(items):
        tag = f"依据[{i}]"
        kind, field, claim = it.get("kind"), it.get("field", ""), it.get("claim", "")
        if kind not in KINDS:
            err.append(f"{tag} kind 必须是 {sorted(KINDS)} 之一")
            continue
        if field not in fields:
            err.append(f"{tag} 字段 {field} 不存在")
            continue
        if not is_str(claim) or norm(claim) not in norm(fields[field]):
            err.append(f"{tag} claim 不是 {field} 里的原话：{claim}")
            continue
        covered[base(field) if base(field) not in ("distractorWhy", "notes") else field] += 1
        if kind == "unverified":
            if not is_str(card.get("caveat")):
                err.append(f"{tag} 标了未核实，卡上必须有 caveat 告诉读者")
            nums_ok.setdefault(field, set()).update(re.findall(r"\d+(?:\.\d+)?", claim))
            continue
        if kind == "scenario":  # 自拟的情景，数字也是编的
            nums_ok.setdefault(field, set()).update(re.findall(r"\d+(?:\.\d+)?", claim))
            continue
        url, quote = it.get("url", ""), it.get("quote", "")
        if not (is_str(url) and is_str(quote)):
            err.append(f"{tag} {kind} 要写 url 和 quote（原文里的原句）")
            continue
        r = raw_for(url, raw)
        if r is None:
            err.append(f"{tag} 没抓过这个网址的原文，先运行 python content/fetch_source.py {url}")
            continue
        body, meta = r
        if norm(quote) not in body:
            err.append(f"{tag} quote 在抓下来的原文里找不到：{quote[:60]}")
            continue
        if meta.get("Via") == "manual":
            warn.append(f"{tag} 原文是人工保存的（{url}），确认来源可靠")
        if kind == "derived" and not is_str(it.get("how")):
            err.append(f"{tag} derived 要写 how：怎么从原句推出这句话")
        qd = set(re.findall(r"\d+(?:\.\d+)?", quote + (it.get("how", "") if kind == "derived" else "")))
        nums_ok.setdefault(field, set()).update(n for n in re.findall(r"\d+(?:\.\d+)?", claim) if n in qd)
        bodies.add(url)
    for field, s in fields.items():
        t = norm(re.sub(r"（[A-Za-z][^）]*）", "", s))  # 英文术语附注本来就和原文一样
        hit = next((u for u in bodies for k in range(max(0, len(t) - COPY_RUN + 1)) if t[k:k + COPY_RUN] in raw_for(u, raw)[0]), None)
        if hit:
            err.append(f"{field}: 有连续 {COPY_RUN} 字和原文相同（{hit}），用自己的话写")
        if base(field) not in FACT_FIELDS:
            continue
        key = base(field) if base(field) not in ("distractorWhy", "notes") else field
        # 误选理由多是针对这道题的推理，交给独立审题；里面有数字时仍要有出处（下面的数字检查）
        # 标题多是名称，讲的事在 body 里有依据；标题里的数字仍要能在这张卡的依据里找到
        if not covered[key] and base(field) not in ("distractorWhy", "back.title"):
            err.append(f"{field} 讲的是事实，依据清单里没有对应条目")
        ok = set().union(*nums_ok.values()) if field == "back.title" else nums_ok.get(field, set())
        for n in re.findall(r"\d+(?:\.\d+)?", s):
            if n not in ok:
                err.append(f"{field}: 数字 {n} 没有原句支撑（依据清单里要有含这个数字的 quote）")
    return err, warn


# ---------- AB 图 ----------

def mock_checks(card, stamps, css=CSS):
    err = []
    sides = mock_sides(card["mock"])
    for side, html in sides.items():
        name = f"{card['id']}-{side}.png"
        if not (MOCKS / name).exists():
            err.append(f"缺图 content/mocks/{name}，运行 python content/render_mocks.py")
        elif stamps.get(name) != hashlib.sha256((css + html).encode()).hexdigest()[:16]:
            err.append(f"图 {name} 和 mock 对不上（改过 HTML 没重新出图），运行 python content/render_mocks.py")
    return err


# ---------- 全库 ----------

def bigrams(s):
    s = re.sub(r"[^\w]", "", s)
    return {s[i:i + 2] for i in range(len(s) - 1)}


def library_checks(cards):
    err, warn = [], []
    owners = {}
    active = {c["id"] for c in cards}
    retired = set()
    for c in cards:
        key = c.get("knowledgeKey", c["id"])
        if is_str(key):
            key = key.strip().casefold()
            if key in owners:
                err.append(f"知识点重复：{owners[key]} 和 {c['id']}，请合并到原卡")
            owners[key] = c["id"]
        old_ids = c.get("mergedFrom")
        if isinstance(old_ids, list):
            for old in filter(is_str, old_ids):
                if old in active or old in retired:
                    err.append(f"合并来源重复或仍在卡库：{old}")
                retired.add(old)
    # 同一术语可以从不同角度考。只有题面和答案都一样才直接拦下。
    seen = {}
    for c in cards:
        back = c.get("back") or {}
        options, index = c.get("options"), c.get("answer")
        if c.get("type") == "choice" and isinstance(options, list) and isinstance(index, int) and 0 <= index < len(options):
            answer = options[index]
        elif c.get("type") == "concept" and isinstance(back, dict):
            answer = back.get("title")
        elif c.get("type") == "egg":
            answer = c.get("insight")
        else:
            continue  # AB 还要看配图
        front = c.get("front") or c.get("title")
        if not is_str(front) or not is_str(answer):
            continue
        key = tuple(re.sub(r"\s+", "", s) for s in (front, answer))
        if key in seen:
            err.append(f"题面与答案重复：{seen[key]} 和 {c['id']}")
        seen[key] = c["id"]
    dup = [k for k, v in Counter(c.get("id") for c in cards).items() if v > 1]
    if dup:
        err.append(f"id 重复：{dup}")
    goals = [(c["id"], bigrams(c.get("goal", ""))) for c in cards if c.get("goal")]
    for i in range(len(goals)):
        for j in range(i + 1, len(goals)):
            a, b = goals[i][1], goals[j][1]
            if a and b and len(a & b) / len(a | b) >= 0.5:
                warn.append(f"考点相近：{goals[i][0]} 和 {goals[j][0]}，确认考的不是同一件事")
    choice = [c for c in cards if c.get("type") == "choice"]
    pos = Counter(c["answer"] for c in choice)
    if len(choice) >= 12 and max(pos.values()) / len(choice) > 0.35:
        warn.append(f"选择题答案位置不均 {dict(sorted(pos.items()))}，运行 python content/arrange_answers.py")
    longest = sum(1 for c in choice if len(c["options"][c["answer"]]) >= max(len(o) for o in c["options"]))
    if len(choice) >= 12 and longest / len(choice) > 0.4:
        warn.append(f"{longest}/{len(choice)} 道选择题的正确选项是最长的（含并列），读者会学会挑最长的")
    right = Counter(c["options"][c["answer"]] for c in choice)
    wrong = Counter(o for c in choice for j, o in enumerate(c["options"]) if j != c["answer"])
    for o, n in wrong.items():
        if n >= 4 * max(1, right[o]):
            warn.append(f"「{o}」当了 {n} 次错误选项、{right[o]} 次正确答案，读者会学会排除它；换成更接近的干扰项")
    ab = Counter(c.get("answer") for c in cards if c.get("type") == "ab")
    if sum(ab.values()) >= 6 and max(ab.values()) / sum(ab.values()) > 0.65:
        warn.append(f"AB 卡好图位置不均 {dict(ab)}")
    return err, warn


def load_cards(path):
    return [(path, c) for c in json.loads(path.read_text(encoding="utf-8"))]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("files", nargs="*", type=Path, help="只报告这些文件；默认 content/cards/ 全部")
    ap.add_argument("--require-sources", action="store_true", help="没有本地依据目录就报错")
    a = ap.parse_args()

    formal = sorted(CARDS_DIR.glob("*.json"))
    targets = [p.resolve() for p in a.files] or formal
    pool = {p.resolve(): load_cards(p) for p in set(formal) | set(targets)}
    have_sources = (SOURCES / "basis").is_dir()
    if a.require_sources and not have_sources:
        print("错误  没有 content/sources/basis/，出卡时必须有依据清单")
        return 1
    raw, basis = (load_raw(), load_basis()) if have_sources else ({}, {})
    stamps_file = MOCKS / "hashes.json"
    stamps = json.loads(stamps_file.read_text(encoding="utf-8")) if stamps_file.exists() else {}
    n_err = n_warn = n_cards = 0

    def report(level, who, msg):
        nonlocal n_err, n_warn
        print(f"{level}  {who}  {msg}")
        if level == "错误":
            n_err += 1
        else:
            n_warn += 1

    for path in targets:
        for _, c in pool[path]:
            n_cards += 1
            cid = c.get("id", "?")
            errs = schema(c)
            warns = []
            if not errs:
                errs += text_errors(c)
                warns += warnings(c)
                if c["type"] == "ab":
                    errs += mock_checks(c, stamps, CSS)
                if have_sources:
                    be, bw = basis_checks(c, basis.get(cid), raw)
                    errs += be
                    warns += bw
            for m in errs:
                report("错误", cid, m)
            for m in warns:
                if not any(cid == k and part in m for k, part in ACCEPTED):
                    report("警告", cid, m)

    everything = [c for cards in pool.values() for _, c in cards]
    le, lw = library_checks([c for c in everything if not schema(c)])
    for m in le:
        report("错误", "全库", m)
    for m in lw:
        report("警告", "全库", m)
    if not have_sources:
        print("（没有本地依据目录 content/sources/basis/，跳过依据检查）")
    print(f"\n检查 {n_cards} 张卡（全库 {len(everything)} 张），{n_err} 个错误，{n_warn} 个警告")
    return 1 if n_err else 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
