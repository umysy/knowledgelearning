# 润色任务说明（交给 Gemini）

先 `cp content/cards/<批次>.json content/drafts/<批次>.json`，再用 `delegate_task` 发出（provider `antigravity_hhsgm`，model `gemini-4-hydrogen`），把下面这段的 `<批次>` 换掉后原样交出去。

---

项目目录：C:\Users\agent\.t3\projects\knowledgelearning

这是一个刷知识卡片的安卓应用。请润色 `content/drafts/<批次>.json` 的中文措辞，让它读起来像一位说话平实的中国人写的。只改这个文件。

风格：一个意思只说一次；用平常的说法，不书面腔，也不刻意口语化。参考 `content/cards/calibration.json` 里的样例。

可以改：front、back.body、back.example、explain、apply、body、insight、distractorWhy。别的字段、选项、数字和单位、「中文（English）」附注都由程序锁定，改了会被退回。定义里用来和相近概念区分的条件要保留，比如「把对方观点歪曲成**更极端、更好驳**的版本」的加粗部分。

改完运行 `python content/check_polish.py content/cards/<批次>.json content/drafts/<批次>.json`，改到 0 个错误。发现的事实或考点问题写在回复里，不要动手改。
