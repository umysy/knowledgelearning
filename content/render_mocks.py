"""把 UI 对比卡（type=ab）里 mock 的 HTML 渲染成 PNG，供安卓应用使用。

用法：python content/render_mocks.py [卡片目录]   默认 content/cards
输出：content/mocks/<卡片id>-a.png、<卡片id>-b.png（已存在且 HTML 没变的跳过）

需要 Chrome 或 Edge（无头模式）和 Pillow。
"""
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
OUT = ROOT / "mocks"
WIDTH = 150   # 卡片里每张图大约占 150dp 宽
SCALE = 3     # 按 3 倍像素密度出图，手机上不糊

CSS = """
html,body{margin:0;background:transparent}
.mock{background:#fff;border-radius:8px;padding:12px 10px;font-family:system-ui,"Microsoft YaHei","Noto Sans CJK SC",sans-serif;text-align:left}
.mock .f{height:22px;border:1px solid #ddd;border-radius:4px;margin-bottom:6px}
"""


def mock_sides(mock):
    """同一段 HTML，把 {{v}} 分别换成 a、b 的取值。两张图只差这一处。"""
    return {side: mock["html"].replace("{{v}}", mock[side]) for side in ("a", "b")}


def find_browser():
    for name in ("chrome", "google-chrome", "chromium", "chromium-browser", "msedge"):
        p = shutil.which(name)
        if p:
            return p
    for p in (r"C:\Program Files\Google\Chrome\Application\chrome.exe",
              r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"):
        if os.path.exists(p):
            return p
    sys.exit("找不到 Chrome 或 Edge")


def render(browser, html, out_png):
    from PIL import Image  # 只有出图时才需要 Pillow；检查脚本只借用上面的 CSS
    with tempfile.TemporaryDirectory() as d:
        page = Path(d) / "m.html"
        page.write_text(f"<!DOCTYPE html><meta charset=utf-8><style>{CSS}</style><div style='width:{WIDTH}px'>{html}</div>", encoding="utf-8")
        shot = Path(d) / "s.png"
        subprocess.run([browser, "--headless", "--disable-gpu", "--hide-scrollbars",
                        f"--force-device-scale-factor={SCALE}", "--window-size=800,800",
                        "--default-background-color=00000000", f"--screenshot={shot}", page.as_uri()],
                       check=True, capture_output=True, timeout=60)
        img = Image.open(shot).convert("RGBA")
        box = img.getchannel("A").getbbox()
        img.crop((0, 0, WIDTH * SCALE, box[3])).save(out_png, optimize=True)


def main():
    cards_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "cards"
    OUT.mkdir(exist_ok=True)
    browser = find_browser()
    stamp_file = OUT / "hashes.json"
    stamps = json.loads(stamp_file.read_text(encoding="utf-8")) if stamp_file.exists() else {}
    wanted = set()
    for f in sorted(cards_dir.glob("*.json")):
        for c in json.loads(f.read_text(encoding="utf-8")):
            if c.get("type") != "ab":
                continue
            for side, html in mock_sides(c["mock"]).items():
                name = f"{c['id']}-{side}.png"
                wanted.add(name)
                h = hashlib.sha256((CSS + html).encode()).hexdigest()[:16]
                if stamps.get(name) == h and (OUT / name).exists():
                    continue
                render(browser, html, OUT / name)
                stamps[name] = h
                print("渲染", name)
    for p in OUT.glob("*.png"):
        if p.name not in wanted:
            p.unlink()
            stamps.pop(p.name, None)
            print("删除", p.name)
    stamp_file.write_text(json.dumps(stamps, indent=1, sort_keys=True) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
