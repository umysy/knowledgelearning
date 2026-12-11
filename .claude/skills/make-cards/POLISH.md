# 润色任务说明（交给 Gemini Hydrogen）

用 `delegate_task` 发出，`target` 填 provider `antigravity_hhsgm`、model `gemini-4-hydrogen`。把下面这段的 `<批次>` 换成实际批次名后，原样交出去。

---

项目目录：C:\Users\agent\.t3\projects\knowledgelearning

这是一个刷知识卡片的安卓应用。请润色 `content/cards/<批次>.json` 的中文措辞，让它读起来像一位说话平实的中国人写的。直接改这个文件。

先读两份材料：
- 英文原文摘录：`content/sources/` 目录。读它是为了弄懂每张卡讲的意思，然后按中文的说法重新组织句子，而不是沿用英文的句子结构。
- 标杆卡：`content/cards/calibration.json`。这是用户认可的极简风格，样例：「事后觉得『早就知道』。」「电脑在 400 毫秒内回应，人就不用等。」

风格要求：一个意思只说一次；用平常的说法，不用书面腔，也不刻意口语化。

可以改的字段：front、back.body、back.example、options、distractorWhy、explain、title、body、insight、caveat。

硬约束（程序会逐项核对）：
1. id、subject、path、type、answer、term、variable、mock、source、contested、back.title 都不能改；options 的顺序和每个选项的意思都不能变。
2. 数字一个都不能新增。删掉数字要在说明里写出理由。
3. 专业名词第一次出现的地方保留「中文（English）」的写法。
4. 定义里用来区分相近概念的条件必须保留。例如「把对方观点歪曲成**更极端、更好驳**的版本」，加粗的部分删掉，定义就太宽了。

改完后运行 `python content/lint_cards.py content/cards/<批次>.json`，改到 0 个错误为止。
产出一份说明 `content/review-notes/<批次>-polish.md`，列出改动最大的 5 句（原句 → 新句），以及你发现的事实或考点问题。事实和考点问题只写进说明，不要动手改。

不要提交 git。
