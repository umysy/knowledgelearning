---
name: make-cards
description: 给「每日知识卡」出一批新卡片，或修改已有卡片（包括用户 🚩 标记的卡）。用于出卡、补卡、改卡、给新学科出第一批卡。
---

# 出卡

产出是 `content/cards/<批次>.json` 里的一批卡片，以及在原型里能刷到的效果。每张卡都要能**溯源**：卡上的每一个事实都能在原文摘录里找到。标杆是 `content/cards/calibration.json`，写之前先读一遍。

## 步骤

1. **摘录原文。** 抓取可信原文（教材、维基百科、Laws of UX、WCAG、权威机构文章），把要用到的句子摘到 `content/sources/<批次>.md`。这个目录被 gitignore，不入库。每一段的格式是：

   ```
   ## 来源标题
   https://原文网址
   - 原文句子（保留英文原句和关键数字）
   ```

   如果抓不到原文、只能靠二手转述，就在标题行写「需核实」。
   完成标准：准备写的每个考点，以及每个错误选项用到的术语，都有对应的摘录段。

2. **定考点和卡型。** 每个考点用一句话写清楚「刷完这张卡，应该会什么」，再按 [WRITING.md](WRITING.md) 选卡型。
   完成标准：考点清单里没有两张卡考同一个点，学科、卡型和答案位置都分布均匀。

3. **写卡。** 按 [WRITING.md](WRITING.md) 写，数据格式照标杆卡。

4. **跑检查。** 运行 `python content/lint_cards.py content/cards/<批次>.json`。
   完成标准：0 个错误。每个警告都已确认，确认结果写进第 5 步的审题记录。

5. **独立审题。** 用 Agent 工具另开一个子 agent，把 [REVIEW.md](REVIEW.md) 作为它的任务说明。按意见改完后，再跑第 4 步。
   完成标准：审题结果是全部通过，或者剩下的问题已经写进 `content/review-notes/<批次>.md`，等用户决定。

6. **润色。** 先把当前文件复制成 `<批次>.before.json`，再按 [POLISH.md](POLISH.md) 交给 Gemini Hydrogen 改措辞。改完后运行 `python content/check_polish.py <批次>.before.json <批次>.json`，再跑一遍第 4 步，然后把打印出来的每一句改动都读一遍。
   完成标准：两个脚本都是 0 个错误；被删掉的数字逐个确认过删得对；读到的错别字、问答对不上之类的问题都已经修好；`.before.json` 已删除。

7. **交给用户刷。** 运行 `python content/build_prototype.py content/cards/<批次>.json` 生成原型，再用 html_render 展示。用大白话告诉用户这批卡讲了什么、审题和润色各改了什么、还有哪些问题需要他来决定。

## 改卡

用户 🚩 标记的卡，以及要求修改的卡，从第 3 步开始走流程，只处理这几张。
如果用户指出的是一类问题（例如「定义太模糊」「例子是外国人的思维」），先想清楚能不能写成检查脚本里的规则：能写就加进 `content/lint_cards.py`；写不了，才在 [WRITING.md](WRITING.md) 里加一条规则。
