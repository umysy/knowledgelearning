"""抓取原文网页，存成纯文本，供 lint_cards.py 核对依据里的原句。

用法:
  python content/fetch_source.py URL [URL ...]
  python content/fetch_source.py URL --text-file 正文.txt   # 网站拒绝程序抓取时，用别的方式拿到正文后手工存入（会标成人工保存）

存到 content/sources/raw/<网址哈希>.txt（不入库）。第一段是 URL、抓取时间、方式，空一行后是正文。
依据清单里 quote 写的原句必须能在这份正文里原样找到，所以 quote 要从这里复制，不要凭记忆写。
"""
import argparse
import hashlib
import html
import re
import sys
import urllib.request
from datetime import datetime, timezone
from html.parser import HTMLParser
from pathlib import Path

RAW = Path(__file__).resolve().parent / "sources" / "raw"
SKIP = {"script", "style", "noscript", "svg", "nav", "footer", "header", "form"}
BLOCK = {"p", "li", "h1", "h2", "h3", "h4", "h5", "h6", "tr", "div", "section", "article", "blockquote", "br", "dd", "dt", "td", "th"}


class Text(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.out, self.skip = [], 0

    def handle_starttag(self, tag, attrs):
        if tag in SKIP:
            self.skip += 1
        elif tag in BLOCK:
            self.out.append("\n")

    def handle_endtag(self, tag):
        if tag in SKIP and self.skip:
            self.skip -= 1
        elif tag in BLOCK:
            self.out.append("\n")

    def handle_data(self, data):
        if not self.skip:
            self.out.append(data)


def to_text(page):
    p = Text()
    p.feed(page)
    t = html.unescape("".join(p.out))
    t = re.sub(r"[ \t ]+", " ", t)
    return re.sub(r"\n\s*\n+", "\n\n", t).strip()


def path_for(url):
    return RAW / f"{hashlib.sha1(url.encode()).hexdigest()[:12]}.txt"


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 (knowledge-cards source fetcher)"})
    with urllib.request.urlopen(req, timeout=30) as r:
        raw = r.read()
        charset = r.headers.get_content_charset() or "utf-8"
    return to_text(raw.decode(charset, errors="replace"))


def save(url, body, via):
    RAW.mkdir(parents=True, exist_ok=True)
    when = datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")
    p = path_for(url)
    p.write_text(f"URL: {url}\nFetched: {when}\nVia: {via}\n\n{body}\n", encoding="utf-8")
    return p


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("urls", nargs="+")
    ap.add_argument("--text-file", type=Path)
    a = ap.parse_args()
    bad = 0
    for url in a.urls:
        try:
            if a.text_file:
                body, via = a.text_file.read_text(encoding="utf-8"), "manual"
            else:
                body, via = fetch(url), "http"
            p = save(url, body, via)
            print(f"已存 {p.name}  {len(body)} 字  {url}")
        except Exception as e:  # noqa: BLE001
            bad += 1
            print(f"失败  {url}  {e}")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
