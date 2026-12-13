"""抓取原文网页，存成纯文本，供 lint_cards.py 核对依据里的原句。

用法:
  python content/fetch_source.py URL [URL ...]
  python content/fetch_source.py --via-ci URL [URL ...]    # 服务器被网站拒绝（维基百科会 403）时，借 GitHub 云端抓
  python content/fetch_source.py URL --text-file 正文.txt   # 云端也抓不到时，用别的方式拿到正文后手工存入（会标成人工保存）

存到 content/sources/raw/<网址哈希>.txt（不入库）。第一段是 URL、抓取时间、方式，空一行后是正文。
依据清单里 quote 写的原句必须能在这份正文里原样找到，所以 quote 要从这里复制，不要凭记忆写。
"""
import argparse
import hashlib
import html
import re
import subprocess
import sys
import tempfile
import time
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


REPO = "umysy/knowledgelearning"
BRANCH = "sources-fetch"  # 只放抓取用的工作流，推送到它不会触发编译和发布


def via_ci(urls):
    """把网址推到 sources-fetch 分支，云端抓完后下载到 content/sources/raw/。"""
    def run(*cmd, cwd=None):
        return subprocess.run(cmd, cwd=cwd, check=True, capture_output=True, text=True, encoding="utf-8").stdout.strip()
    with tempfile.TemporaryDirectory() as d:
        run("git", "clone", "-q", "--depth", "1", "--branch", BRANCH, f"https://github.com/{REPO}.git", d)
        Path(d, "urls.txt").write_bytes(("\n".join(urls) + "\n").encode())  # 不能带 Windows 的 \r，否则云端拿到的网址多一个字符
        run("git", "add", "urls.txt", cwd=d)
        run("git", "-c", "user.name=fetch", "-c", "user.email=fetch@users.noreply.github.com", "commit", "-q", "--allow-empty", "-m", "Fetch sources", cwd=d)
        sha = run("git", "rev-parse", "HEAD", cwd=d)
        run("git", "push", "-q", "origin", BRANCH, cwd=d)
    for _ in range(60):
        ids = run("gh", "run", "list", "-R", REPO, "--commit", sha, "--json", "databaseId", "-q", ".[].databaseId")
        if ids:
            break
        time.sleep(3)
    else:
        sys.exit("云端没有开始抓取")
    rid = ids.split()[0]
    while run("gh", "run", "view", "-R", REPO, rid, "--json", "status", "-q", ".status") != "completed":
        time.sleep(5)
    log = subprocess.run(["gh", "run", "view", "-R", REPO, rid, "--log"], capture_output=True, text=True, encoding="utf-8").stdout
    for line in log.splitlines():
        if "失败  " in line:
            print("云端", line.split("Z ", 1)[-1])
    with tempfile.TemporaryDirectory() as d:
        # 全部失败时没有附件，下载会报错，忽略即可
        subprocess.run(["gh", "run", "download", "-R", REPO, rid, "-n", "raw", "-D", d], capture_output=True)
        RAW.mkdir(parents=True, exist_ok=True)
        for f in Path(d).glob("*.txt"):
            (RAW / f.name).write_bytes(f.read_bytes())
    for u in urls:
        print(("已存 " if path_for(u).exists() else "失败 ") + u)
    return 0 if all(path_for(u).exists() for u in urls) else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("urls", nargs="+")
    ap.add_argument("--text-file", type=Path)
    ap.add_argument("--via-ci", action="store_true")
    a = ap.parse_args()
    if a.via_ci:
        return via_ci(a.urls)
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
