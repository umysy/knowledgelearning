"""检查脚本自己的测试：故意造错，确认每一种都能拦住。云端每次提交都跑。

用法: python -m unittest discover -s content -p "test_*.py"
"""
import copy
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import check_polish as P  # noqa: E402
import lint_cards as L  # noqa: E402
from arrange_answers import move, renumber  # noqa: E402

URL = "https://example.org/doherty"
RAW = "Provide system feedback within 400 ms in order to keep users' attention. 用户等待时给一点事做，会觉得时间过得快很多很多很多。"

CONCEPT = {
    "id": "ux.law.doherty", "subject": "ux", "path": "定律", "goal": "记住给反馈的时限：400 毫秒以内。", "type": "concept",
    "front": "电脑回应要多快，人才不觉得在等？",
    "back": {"title": "400 毫秒以内", "term": "Doherty Threshold", "body": "回应快于 400 毫秒，人就不用等。", "example": "点了按钮马上变色。"},
    "apply": "400 毫秒内给反馈。", "source": {"title": "t", "url": URL},
}
CHOICE = {
    "id": "ui.color.contrast-rule", "subject": "ui", "path": "颜色", "goal": "记住正文对比度至少 4.5:1。", "type": "choice",
    "front": "次要小字 3:1 够吗？", "options": ["够", "不够，至少 4.5:1", "看字号", "要 7:1"], "answer": 1,
    "distractorWhy": ["没有豁免。", None, "大字才放宽。", "那是 AAA。"],
    "explain": "对比度（Contrast Ratio）普通字至少 4.5:1。", "apply": "正文按 4.5:1 做。", "source": {"title": "t", "url": URL},
}
EGG = {
    "id": "egg.t.story", "subject": "egg", "path": "x", "goal": "等待时有事做显得快。", "type": "egg",
    "title": "多走 6 倍路，投诉没了", "body": "机场让乘客多走路，投诉几乎消失。", "insight": "有事做比空等显得快。",
    "caveat": "这个故事无法核实。", "source": {"title": "t", "url": "https://example.org/nyt"},
}


def basis_ok():
    return [
        {"field": "back.body", "claim": "回应快于 400 毫秒", "kind": "quote", "url": URL, "quote": "within 400 ms"},
        {"field": "back.example", "claim": "点了按钮马上变色", "kind": "scenario"},
        {"field": "apply", "claim": "400 毫秒内给反馈", "kind": "quote", "url": URL, "quote": "Provide system feedback within 400 ms"},
    ]


class PolishTest(unittest.TestCase):
    """Astra 审核时造的四种错，现在都要报错。"""

    def errs(self, before, edit):
        after = copy.deepcopy(before)
        edit(after)
        return P.compare([before], [after])

    def test_unit_change_is_caught(self):
        e = self.errs(CONCEPT, lambda c: c.update(apply="400 秒内给反馈。"))
        self.assertTrue(any("数字或单位变了" in x for x in e), e)

    def test_ratio_change_is_caught(self):
        e = self.errs(CHOICE, lambda c: c.update(explain="对比度（Contrast Ratio）普通字至少 3:1。"))
        self.assertTrue(any("数字或单位变了" in x for x in e), e)

    def test_option_swap_is_caught(self):
        def swap(c):
            c["options"][0], c["options"][1] = c["options"][1], c["options"][0]
        e = self.errs(CHOICE, swap)
        self.assertTrue(any("options" in x for x in e), e)

    def test_caveat_removal_is_caught(self):
        e = self.errs(EGG, lambda c: c.pop("caveat"))
        self.assertTrue(any("caveat" in x for x in e), e)

    def test_title_and_english_term_are_locked(self):
        self.assertTrue(self.errs(EGG, lambda c: c.update(title="多走路，投诉没了")))
        self.assertTrue(self.errs(CHOICE, lambda c: c.update(explain="对比度普通字至少 4.5:1。")))

    def test_rewording_passes(self):
        self.assertEqual([], self.errs(CONCEPT, lambda c: c["back"].update(body="只要 400 毫秒内回应，人就不用等。")))


class BasisTest(unittest.TestCase):
    def setUp(self):
        self.raw = {URL: (L.norm(RAW), {"Via": "http"})}

    def errs(self, card=CONCEPT, items=None):
        return L.basis_checks(card, basis_ok() if items is None else items, self.raw)[0]

    def test_good_basis_passes(self):
        self.assertEqual([], self.errs())

    def test_fabricated_quote_is_caught(self):
        items = basis_ok()
        items[0]["quote"] = "within 400 ms, as proven by 50 studies"
        self.assertTrue(any("找不到" in x for x in self.errs(items=items)))

    def test_number_without_quote_is_caught(self):
        card = copy.deepcopy(CONCEPT)
        card["back"]["body"] = "回应快于 300 毫秒，人就不用等。"
        items = basis_ok()
        items[0]["claim"] = "回应快于 300 毫秒"
        self.assertTrue(any("300" in x for x in self.errs(card, items)))

    def test_number_in_back_title_needs_a_quote(self):
        card = copy.deepcopy(CONCEPT)
        card["back"]["title"] = "300 毫秒以内"
        self.assertTrue(any("back.title" in x and "300" in x for x in self.errs(card)))

    def test_claim_must_be_on_the_card(self):
        items = basis_ok()
        items[0]["claim"] = "卡上没有这句话"
        self.assertTrue(any("不是 back.body 里的原话" in x for x in self.errs(items=items)))

    def test_fact_field_without_basis_is_caught(self):
        self.assertTrue(any("apply 讲的是事实" in x for x in self.errs(items=basis_ok()[:2])))

    def test_unfetched_source_is_caught(self):
        items = basis_ok()
        items[0]["url"] = "https://example.org/never-fetched"
        self.assertTrue(any("没抓过" in x for x in self.errs(items=items)))

    def test_copying_the_source_is_caught(self):
        card = copy.deepcopy(CONCEPT)
        card["back"]["example"] = "用户等待时给一点事做，会觉得时间过得快很多。"
        items = basis_ok()
        items[1] = {"field": "back.example", "claim": card["back"]["example"], "kind": "quote", "url": URL, "quote": "within 400 ms"}
        self.assertTrue(any("连续 20 字" in x for x in self.errs(card, items)))

    def test_unverified_needs_caveat(self):
        card = copy.deepcopy(EGG)
        card.pop("caveat")
        items = [{"field": f, "claim": card[f], "kind": "unverified"} for f in ("title", "body", "insight")]
        self.assertTrue(any("caveat" in x for x in self.errs(card, items)))
        self.assertEqual([], self.errs(EGG, items))

    def test_derived_needs_how(self):
        items = basis_ok()
        items[2] = dict(items[2], kind="derived")
        self.assertTrue(any("how" in x for x in self.errs(items=items)))


class LibraryAndMockTest(unittest.TestCase):
    def test_one_card_per_knowledge_key(self):
        first = dict(CONCEPT, knowledgeKey="mcp")
        second = dict(CHOICE, knowledgeKey="MCP")
        self.assertTrue(any("知识点重复" in m for m in L.library_checks([first, second])[0]))
        self.assertTrue(L.library_checks([dict(first, mergedFrom=[second["id"]]), CHOICE])[0])
        self.assertTrue(L.library_checks([dict(first, mergedFrom=["ai.old.x"]), dict(CHOICE, mergedFrom=["ai.old.x"])])[0])

    def test_each_note_requires_its_own_evidence(self):
        card = dict(CONCEPT, notes=["第一条", "第二条"])
        items = [dict(field="notes[0]", kind="scenario", claim="第一条")]
        errors, _ = L.basis_checks(card, items, {})
        self.assertTrue(any("notes[1]" in m for m in errors))
        self.assertFalse(any("notes[0]" in m for m in errors))

    def test_duplicate_despite_new_id_and_goal(self):
        other = dict(CONCEPT, id="ux.new.id", goal="换个学习目标", front="  " + CONCEPT["front"])
        self.assertTrue(any("题面与答案重复" in m for m in L.library_checks([CONCEPT, other])[0]))
        other["front"] = "另一个应用场景？"
        self.assertFalse(L.library_checks([CONCEPT, other])[0])

    def test_duplicate_id_across_files_is_an_error(self):
        err, _ = L.library_checks([CONCEPT, copy.deepcopy(CONCEPT)])
        self.assertTrue(any("id 重复" in x for x in err))

    def test_near_duplicate_goal_is_flagged(self):
        other = dict(CONCEPT, id="ux.law.doherty-2", goal="记住给反馈的时限：400 毫秒内。")
        _, warn = L.library_checks([CONCEPT, other])
        self.assertTrue(any("考点相近" in x for x in warn))

    def test_answer_position_bias_is_flagged(self):
        cards = [dict(CHOICE, id=f"ui.t.c{i}") for i in range(12)]
        _, warn = L.library_checks(cards)
        self.assertTrue(any("答案位置不均" in x for x in warn))

    def test_overused_distractor_is_flagged(self):
        cards = [dict(CHOICE, id=f"ui.t.c{i}") for i in range(4)]
        wrong = CHOICE["options"][(CHOICE["answer"] + 1) % 4]
        _, warn = L.library_checks(cards)
        self.assertTrue(any(f"「{wrong}」当了 4 次错误选项" in x for x in warn), warn)

    def test_banned_source_is_an_error(self):
        card = dict(CHOICE, source={"title": "x", "url": "https://openstax.org/books/psychology-2e/pages/1-1"})
        self.assertTrue(any("不能用这个来源" in x for x in L.text_errors(card)))

    def test_ab_mock_must_be_a_template(self):
        ab = {"id": "ui.t.ab", "subject": "ui", "path": "x", "goal": "g", "type": "ab", "front": "哪个好？",
              "variable": "底色", "answer": "a", "term": "T", "explain": "e", "apply": "a", "source": {"title": "t", "url": URL},
              "mock": {"a": "<div>A</div>", "b": "<div>B</div>"}}
        self.assertTrue(any("{{v}}" in x or "html" in x for x in L.schema(ab)))

    def test_stale_mock_image_is_caught(self):
        ab = {"id": "ui.t.ab", "type": "ab", "mock": {"html": "<b style='{{v}}'>x</b>", "a": "color:red", "b": "color:blue"}}
        with tempfile.TemporaryDirectory() as d:
            old = L.MOCKS
            L.MOCKS = Path(d)
            try:
                for side in "ab":
                    (Path(d) / f"ui.t.ab-{side}.png").write_bytes(b"png")
                self.assertTrue(any("对不上" in x for x in L.mock_checks(ab, {})))
            finally:
                L.MOCKS = old


class EchoTest(unittest.TestCase):
    def card(self, opts, ans):
        return {"type": "choice", "front": "注册时手机号少输了一位。哪条出错提示写得最好？", "options": opts, "answer": ans}

    def test_answer_echoing_the_stem_is_flagged(self):
        w = L.warnings(self.card(["输入内容非法，请检查后重试", "错误代码 E1023", "号码少了 1 位，请补全", "哎呀，又手滑了吧～"], 2))
        self.assertTrue(any("字面" in x for x in w), w)

    def test_shared_words_in_every_option_pass(self):
        w = L.warnings(self.card(["手机号格式不对", "手机号应为 11 位", "手机号输入有误", "请检查手机号"], 1))
        self.assertFalse(any("字面" in x for x in w), w)

    def test_real_brand_in_scene_is_flagged(self):
        c = self.card(["甲", "乙", "丙", "丁"], 0)
        c["front"] = "在 12306 买票，选完座位没有返回键。"
        self.assertTrue(any("真实产品" in x for x in L.warnings(c)))

class ArrangeTest(unittest.TestCase):
    def test_option_and_reason_move_together(self):
        c = copy.deepcopy(CHOICE)
        right, why = c["options"][1], dict(zip(c["options"], c["distractorWhy"]))
        move(c, 3)
        self.assertEqual(3, c["answer"])
        self.assertEqual(right, c["options"][3])
        self.assertEqual(why, dict(zip(c["options"], c["distractorWhy"])))
        self.assertIsNone(c["distractorWhy"][3])


    def test_basis_index_follows_the_option(self):
        card = {"options": ["对", "错1", "错2", "错3"], "answer": 0, "distractorWhy": [None, "一", "二", "三"]}
        items = [{"field": "distractorWhy[1]"}, {"field": "explain"}]
        renumber(items, move(card, 2))
        self.assertEqual(card["distractorWhy"][int(items[0]["field"][-2])], "一")
        self.assertEqual(items[1]["field"], "explain")

class RealLibraryTest(unittest.TestCase):
    """正式卡片全部通过（不含依据检查：原文不入库，云端没有）。"""

    def test_formal_cards_have_no_errors(self):
        cards = [c for f in sorted(L.CARDS_DIR.glob("*.json")) for c in json.loads(f.read_text(encoding="utf-8"))]
        self.assertGreaterEqual(len(cards), 30)
        stamps = json.loads((L.MOCKS / "hashes.json").read_text(encoding="utf-8"))
        problems = []
        for c in cards:
            e = L.schema(c) or L.text_errors(c) + (L.mock_checks(c, stamps) if c["type"] == "ab" else [])
            problems += [f"{c['id']} {x}" for x in e]
        problems += L.library_checks(cards)[0]
        self.assertEqual([], problems)


if __name__ == "__main__":
    unittest.main()
