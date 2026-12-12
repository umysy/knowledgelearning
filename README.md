<img src="assets/icon.svg" width="64" height="64" alt="">

# 知识卡

一个自用的安卓应用：像刷短视频一样刷知识卡片，用 FSRS 安排复习。首批学科是心理学、逻辑学、UX、UI、AI 协作与产品术语。

## 安装

用 [Obtainium](https://github.com/ImranR98/Obtainium) 添加本仓库地址 `https://github.com/umysy/knowledgelearning`，它会从 Releases 里取最新的 APK，并在有新版本时提示更新。每次推送到 `main` 都会自动编译并发布一版。

## 怎么刷

- 左滑：下一页（没翻面、没作答的卡算「跳过」，过一会儿再出现）
- 右滑或点「↑ 上一张」：回看，可以改评分
- 概念卡翻面后默认记「记得」，没记住就先点「忘了 / 模糊」再滑
- 长按卡片：收藏，或标记「这张有问题」
- 设置页：导出 / 导入进度

## 仓库里有什么

| 路径 | 内容 |
|---|---|
| `docs/design.md` | 完整设计 |
| `content/cards/` | 卡片数据（JSON） |
| `content/lint_cards.py` | 卡片检查脚本 |
| `content/render_mocks.py` | 把 UI 对比卡的界面 HTML 渲染成 PNG |
| `.claude/skills/make-cards/` | 出卡流程（给 Claude Code 用） |
| `app/` | 安卓应用（Jetpack Compose + Room + [java-fsrs](https://github.com/open-spaced-repetition/java-fsrs)） |
| `.maestro/flow.yaml` | 验收流程（云端模拟器上跑） |
| `prototype/card-feed.html` | 交互原型 |

## 协议

代码以 MIT 协议开源；`content/` 下的卡片内容以 CC BY-SA 4.0 协议发布。
