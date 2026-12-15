---
name: make-cards
description: 给「每日知识卡」出新卡、改已有卡，或处理用户 🚩 标记的卡。
---

# 出卡

一批 15–25 张，写进 `content/cards/<批次>.json`。卡上每句讲事实的话，都要在依据清单 `content/sources/basis/<批次>.json` 里对上抓下来的原文原句；对不上就是没依据。格式、字数、文风、依据、AB 图、全库查重都由 `python content/lint_cards.py` 检查，它报什么就改什么。

## 步骤

1. **定考点。** 每张卡一句 `goal`：刷完应该会什么。值得记的是数值或做法，就考数值或做法，不考名字。
   完成：`python content/lint_cards.py` 没有「考点相近」警告，或者每条都写明了两张卡分别考什么。

2. **抓原文。** `python content/fetch_source.py <网址>`；服务器被拒（维基百科）加 `--via-ci`。用教材、维基百科、Laws of UX、WCAG、NN/g 等可信来源。
   完成：每个考点和每个错误选项用到的概念，都有抓下来的原文。

3. **写卡和依据。** 按 [WRITING.md](WRITING.md) 写卡。每句讲事实的话在依据清单里登记一条：`quote`（原文直说）、`derived`（从原句推出，写 `how`）、`scenario`（自拟情景）、`unverified`（核实不了，卡上要有 `caveat`）。`quote` 从 `content/sources/raw/` 里复制，不凭记忆写。AB 卡写完运行 `python content/render_mocks.py`；选择题写完运行 `python content/arrange_answers.py content/cards/<批次>.json`。
   完成：`python content/lint_cards.py --require-sources` 0 个错误。

4. **独立审题。** `python content/review_pack.py content/cards/<批次>.json > content/drafts/<批次>-review-pack.md`，再用 Agent 工具另开子 agent，把 [REVIEW.md](REVIEW.md) 交给它。退回的卡改完重跑第 3 步的检查，再审这几张。
   完成：每张卡都是「通过」。卡还有没解决的事实问题，就留在 `content/drafts/`，不进正式卡库。

5. **润色。** 按 [POLISH.md](POLISH.md) 交给 Gemini，它只写 `content/drafts/<批次>.json`。然后 `python content/check_polish.py content/cards/<批次>.json content/drafts/<批次>.json --merge`，再跑 `--require-sources` 的检查：润色改到的事实句会让依据对不上，逐条核对原句后更新依据。
   完成：两个脚本都是 0 个错误。

6. **交付。** 先在 `content/sources/` 里提交推送（私有仓库，存原文和依据），再提交推送主仓库，云端核对依据后发新版。用大白话告诉用户这批卡讲了什么、审题和润色改了什么，以及只有他能定的偏好问题。

## 改卡

改错别字、措辞：直接改，跑检查。改事实、定义、答案、建议：从第 2 步核对原文开始。
设置页「要修正的卡」里标着「总记不住」的卡，先查题本身：答案有没有歧义、干扰项是不是也说得通、考点是不是太大。题没问题就不改。
同一类错误反复出现：先想能不能改卡片格式或加检查让它写不出来，其次是加测试，最后才在 WRITING.md 加一句话。
