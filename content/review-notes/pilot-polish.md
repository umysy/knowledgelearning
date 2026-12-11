# `pilot.json` 中文润色说明

- 检查结果：`python content/lint_cards.py content/cards/pilot.json` 与 `python content/check_polish.py content/cards/pilot.before.json content/cards/pilot.json` 均通过（10 张卡，0 个错误，0 个警告）。
- 数字核对：未新增任何数字，也未删除任何已有数字。

## 改动最大的 5 句

1. **`psy.thinking.functional-fixedness`（`back.example`）**
   - 原句：阿波罗 13 号遇险时，工程师跳出了它：用塑料袋、胶带和软管拼出了空气过滤器。
   - 新句：阿波罗 13 号遇险，工程师没被原用途框住，用塑料袋、胶带和软管拼出空气过滤器。
   - 说明：去掉「跳出了它」这种英文代词回指，改成直接点明打破原用途限制的平实表达。

2. **`ux.heuristic.system-status`（`back.body`）**
   - 原句：系统要随时让用户知道正在发生什么，并在合理时间内给出反馈。
   - 新句：系统要随时把当前状态告诉用户，在合理时间内给出恰当反馈。
   - 说明：把直译 `what is going on` 的「知道正在发生什么」改成自然的「把当前状态告诉用户」，同时补回原文中的「恰当（appropriate）」。

3. **`ux.law.fitts`（`explain`）**
   - 原句：菲茨定律（Fitts's Law）：点中目标要多久，取决于目标离得多远、有多大。按钮要够大，彼此留出间距。
   - 新句：菲茨定律（Fitts's Law）：目标越大、离得越近，点中越快。按钮要够大，彼此留出空隙。
   - 说明：把英文式从句「取决于目标离得多远、有多大」重组成中文正比句式「目标越大、离得越近，点中越快」。

4. **`psy.bias.confirmation`（`explain`）**
   - 原句：确认偏误（Confirmation Bias）：只注意能证实自己已有看法的信息。先认定他不好相处，就只记他不好的地方。
   - 新句：确认偏误（Confirmation Bias）：只看印证自己原有想法的信息。先觉得他不好相处，就只记坏不记好。
   - 说明：去掉「能证实……的」长定语，用「只记坏不记好」避免「不好相处 / 不好的地方」重复。

5. **`ui.layout.common-region`（`explain`）**
   - 原句：共同区域原则（Law of Common Region）：在同一块有边界的区域里，元素会被看成一组。加边框或底色都行。
   - 新句：共同区域原则（Law of Common Region）：划在同一块清晰边界里的元素，看着就是一组。加边框或底色都行。
   - 说明：去掉「会被看成」的被动句式，保留「清晰边界」（对应原文 `clearly defined boundary`）作为区分接近原则的条件。

## 发现的事实与考点问题（未改动卡面）

1. **`ux.law.fitts`**
   - 场景尺寸失真：`front` 写「『去结算』按钮只有指甲盖大」，但成人指甲盖约 12–15 mm，接近移动端 44–48 pt 的正常可点击热区，作为「按钮过小导致点不中」的例子偏大。
   - 考点与解释脱节：原版菲茨定律讨论到达目标的耗时与「距离、大小」的关系，题干只写了尺寸小和点不准（命中率），未涉及距离与耗时；另外 `explain` 末尾带出「彼此留出空隙」，但题干只有一个「去结算」按钮，未涉及相邻按钮误触。

2. **`logic.formal.denying-antecedent`**
   - 前提严谨度不足：`front` 的「如果你是老师，就有工作」和 `distractorWhy[2]`「前提没问题」在现实中并非绝对为真（存在退休或待业教师），如考生质疑前提真假易生争议；若像校准卡 `logic.formal.affirming-consequent` 那样写「即使前提都真，结论仍可能假，错在推理形式」会更严密。

3. **`psy.bias.confirmation`**
   - 机制落点略偏：OpenStax 原文定义与例子强调注意力与观察层面（`focus on`、`notice... ignore`），题干写成记忆层面的「记着……转头就忘」。
   - 干扰项边界偏近：题干先给出「你觉得新同事不好相处」这一先入之见，少数考生可能误联想到「锚定效应」（虽然锚定通常指初始参照数值而非态度偏见）。

4. **`ui.emphasis.von-restorff`**
   - 概念原意与 UI 推论差异：`pilot.md` 中冯·雷斯托夫效应的核心结果是「最容易被记住（`most likely to be remembered`）」，原卡 `explain` 只写了视觉上的「最显眼」，略去了记忆这一层。

5. **`ui.layout.common-region`**
   - 题干提示偏强：`front` 直接写出「每组」和「间距没动」，相当于点明考的是分组规律并直接排除「接近原则」，选择题区分度偏弱。

6. **`logic.fallacy.slippery-slope`**
   - 术语粒度不对称：`back.title` 与 `back.body` 定义的是「滑坡谬误」，但 `back.term` 写的是 `Slippery Slope`（未带 `Fallacy`），而 Wikipedia 原文明确区分滑坡论证存在非谬误形式。

7. **`psy.thinking.functional-fixedness`**
   - 道具重复与例证典型度：`front` 用「大塑料袋」挡雨，`back.example`（阿波罗 13 号）里再次出现「塑料袋」，正反面道具撞车；另外下雨没伞时不少人能想到用塑料袋挡雨，作为「一直没想到」的功能固着案例典型度略弱。

8. **`egg.memory.peak-end`**
   - 实验表述易误解：`body` 沿用 Wikipedia 摘要「一只手……另一只手……」，容易让人误以为两只手同时浸泡；Kahneman 等人（1993）原实验实为同一受试者先后完成两次试次（不过卡面写法未超出当前原文摘录）。
