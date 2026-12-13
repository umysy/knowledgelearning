"""把卡片库 JSON 注入原型页面：python content/build_prototype.py content/cards/calibration.json"""
import io, json, re, sys
from pathlib import Path

root = Path(__file__).resolve().parent.parent
cards = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
for c in cards:  # AB 卡的模板展开成两段 HTML，原型直接显示
    if c.get("type") == "ab":
        m = c["mock"]
        c["mock"] = {s: m["html"].replace("{{v}}", m[s]) for s in ("a", "b")}
page = root / "prototype" / (sys.argv[2] if len(sys.argv)>2 else "card-feed.html")
html = page.read_text(encoding="utf-8")
data = json.dumps(cards, ensure_ascii=False).replace("</", "<\\/")
html, n = re.subn(r"/\*CARDS\*/.*?/\*END\*/", lambda m: f"/*CARDS*/{data}/*END*/", html, flags=re.S)
assert n == 1, "原型里找不到 /*CARDS*/ 标记"
page.write_text(html, encoding="utf-8")
print(f"注入 {len(cards)} 张卡 → {page}")
