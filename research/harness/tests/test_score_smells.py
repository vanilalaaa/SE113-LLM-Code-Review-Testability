"""Chạy: python -I -m unittest discover -s research/harness/tests"""

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from score_smells import Item, match, to_group  # noqa: E402


class ToGroupTest(unittest.TestCase):
    def test_codes_and_names_map_to_three_groups(self):
        self.assertEqual(to_group("CTL-2"), "Controllability")
        self.assertEqual(to_group("Controllability"), "Controllability")
        self.assertEqual(to_group("obs-1"), "Observability")
        self.assertEqual(to_group("Observability"), "Observability")
        self.assertEqual(to_group("CPX-1"), "Complexity")
        self.assertEqual(to_group("Complexity & Coupling"), "Complexity")

    def test_outside_rubric_is_none(self):
        self.assertIsNone(to_group("Naming"))
        self.assertIsNone(to_group(""))
        self.assertIsNone(to_group(None))


def it(group, line):
    return Item(group, line, group)


class MatchTest(unittest.TestCase):
    def test_same_group_within_three_lines_is_tp(self):
        pairs, fp, fn = match([it("Controllability", 27)], [it("Controllability", 30)])
        self.assertEqual((len(pairs), len(fp), len(fn)), (1, 0, 0))

    def test_four_lines_off_is_fp_and_fn(self):
        pairs, fp, fn = match([it("Controllability", 27)], [it("Controllability", 31)])
        self.assertEqual((len(pairs), len(fp), len(fn)), (0, 1, 1))

    def test_other_group_same_line_does_not_match(self):
        pairs, fp, fn = match([it("Controllability", 10)], [it("Observability", 10)])
        self.assertEqual((len(pairs), len(fp), len(fn)), (0, 1, 1))

    def test_line_minus_one_is_always_fp(self):
        pairs, fp, fn = match([it("Complexity", 1)], [it("Complexity", -1)])
        self.assertEqual((len(pairs), len(fp), len(fn)), (0, 1, 1))

    def test_one_label_matches_at_most_one_finding(self):
        pairs, fp, fn = match([it("Controllability", 10)], [it("Controllability", 10), it("Controllability", 11)])
        self.assertEqual((len(pairs), len(fp), len(fn)), (1, 1, 0))

    def test_greedy_prefers_closest_pair(self):
        # Finding ở dòng 12 gần nhãn 13 hơn nhãn 10; nhãn 10 vẫn khớp được finding 9.
        truth = [it("Controllability", 10), it("Controllability", 13)]
        pred = [it("Controllability", 12), it("Controllability", 9)]
        pairs, fp, fn = match(truth, pred)
        self.assertEqual((len(pairs), len(fp), len(fn)), (2, 0, 0))
        self.assertIn((truth[1], pred[0]), pairs)

    def test_empty_truth_makes_every_finding_fp(self):
        # Trường hợp PELA: code tốt, LLM bịa smell -> FP.
        pairs, fp, fn = match([], [it("Observability", 5)])
        self.assertEqual((len(pairs), len(fp), len(fn)), (0, 1, 0))


JAVA = """package x;

/** Lớp mẫu: chú thích có { và } không được tính. */
public class A {
    private static final String S = "{ not a block }";
    private final int[] xs = {1, 2};

    @Override
    public String toString() {
        return S;
    }

    public int big(int a) {
        Runnable r = () -> {
            System.out.println("}");
        };
        if (a > 0) {
            return 1;
        }
        return 0;
    }

    record R(int v) {
        R {
            if (v < 0) throw new IllegalArgumentException();
        }
    }
}
"""


class MethodRangesTest(unittest.TestCase):
    def test_finds_methods_and_skips_comments_strings_lambdas(self):
        from score_smells import method_ranges
        # toString: khai báo ở dòng 9 (sau annotation dòng 8); big: 13-21; compact constructor của record: 24-26.
        self.assertEqual(method_ranges(JAVA), [(9, 11), (13, 21), (24, 26)])

    def test_enclosing_method_line(self):
        from score_smells import enclosing_method_line, method_ranges
        ranges = method_ranges(JAVA)
        self.assertEqual(enclosing_method_line(ranges, 17), 13)  # if bên trong big()
        self.assertEqual(enclosing_method_line(ranges, 13), 13)  # chính dòng khai báo
        self.assertIsNone(enclosing_method_line(ranges, 5))      # field, ngoài method


class MethodLevelTest(unittest.TestCase):
    RANGES = [(60, 102), (163, 185)]

    def test_complexity_inside_method_maps_to_declaration(self):
        from score_smells import to_method_level
        kept, dups = to_method_level([it("Complexity", 94)], self.RANGES)
        self.assertEqual([(k.group, k.line) for k in kept], [("Complexity", 60)])
        self.assertEqual(dups, [])
        pairs, fp, fn = match([it("Complexity", 60)], kept)
        self.assertEqual((len(pairs), len(fp), len(fn)), (1, 0, 0))

    def test_two_complexity_findings_in_one_method_count_once(self):
        from score_smells import to_method_level
        kept, dups = to_method_level([it("Complexity", 75), it("Complexity", 94)], self.RANGES)
        self.assertEqual(len(kept), 1)
        self.assertEqual(len(dups), 1)
        pairs, fp, fn = match([it("Complexity", 60)], kept)
        self.assertEqual((len(pairs), len(fp), len(fn)), (1, 0, 0))

    def test_line_level_groups_are_untouched(self):
        from score_smells import to_method_level
        items = [it("Observability", 90), it("Observability", 90), it("Controllability", 170)]
        kept, dups = to_method_level(items, self.RANGES)
        self.assertEqual(kept, items)
        self.assertEqual(dups, [])

    def test_complexity_outside_any_method_keeps_its_line(self):
        from score_smells import to_method_level
        kept, _ = to_method_level([it("Complexity", 20)], self.RANGES)
        self.assertEqual(kept[0].line, 20)


class WrappedOutputTest(unittest.TestCase):
    """File output của research/llm/run_llm_review.py: findings nằm trong "parsed"."""

    def _write(self, d, data):
        import json
        p = Path(d) / "P01_C2.json"
        p.write_text(json.dumps(data), encoding="utf-8")
        return p

    def test_ok_record_reads_parsed_findings(self):
        import tempfile
        from score_smells import load_findings
        with tempfile.TemporaryDirectory() as d:
            p = self._write(d, {"meta": {"model": "x"}, "status": "OK", "errors": [], "raw": "{}",
                                "parsed": {"class_name": "A", "refactored_code": "", "findings": [
                                    {"code": "CTL-2", "smell": "Controllability", "line": 12},
                                    {"code": "OBS-2", "line": 30}]}})
            kept, skipped = load_findings(p)
        self.assertEqual([(k.group, k.line) for k in kept], [("Controllability", 12), ("Observability", 30)])
        self.assertEqual(skipped, [])

    def test_failed_record_raises_instead_of_zero_findings(self):
        import tempfile
        from score_smells import LlmOutputError, load_findings
        for status in ("API_ERROR", "INVALID_OUTPUT", "DRY_RUN"):
            with self.subTest(status=status), tempfile.TemporaryDirectory() as d:
                p = self._write(d, {"status": status, "parsed": None, "errors": ["boom"]})
                with self.assertRaises(LlmOutputError):
                    load_findings(p)


class EndToEndTest(unittest.TestCase):
    def test_score_and_agreement_write_expected_csv(self):
        import csv
        import json
        import tempfile

        import score_smells

        with tempfile.TemporaryDirectory() as d:
            r = Path(d)
            (r / "labels").mkdir()
            (r / "llm" / "outputs").mkdir(parents=True)
            final = {"id": "S01", "smells": [
                {"code": "CTL-2", "line": 20, "reason": "now()"},
                {"code": "OBS-2", "line": 40, "reason": "catch rỗng"},
                {"code": "CTL-2", "line": 5, "reason": "tham số", "is_smell": False},
            ]}
            (r / "labels" / "S01.json").write_text(json.dumps(final), encoding="utf-8")
            (r / "labels" / "S01_uyen.json").write_text(json.dumps(final), encoding="utf-8")
            (r / "labels" / "S01_vy.json").write_text(json.dumps(
                {"smells": [{"code": "CTL-2", "line": 21}]}), encoding="utf-8")
            (r / "llm" / "outputs" / "S01_C2.json").write_text(json.dumps({"findings": [
                {"smell": "Controllability", "line": 22, "reason": "", "suggested_refactor": ""},
                {"smell": "Complexity", "line": -1, "reason": "", "suggested_refactor": ""},
            ]}), encoding="utf-8")
            (r / "llm" / "outputs" / "S01_C1_mapped.json").write_text(json.dumps({"findings": [
                {"smell": "OBS-2", "line": 41}, {"smell": "Naming", "line": 3},
            ]}), encoding="utf-8")

            old = score_smells.RESEARCH
            score_smells.RESEARCH = r
            try:
                score_smells.main(["score"])
                score_smells.main(["agreement"])
            finally:
                score_smells.RESEARCH = old

            with (r / "results" / "smells.csv").open(encoding="utf-8") as fh:
                rows = {(x["id"], x["condition"]): x for x in csv.DictReader(fh)}
            c2 = rows[("S01", "C2")]
            self.assertEqual((c2["tp"], c2["fp"], c2["fn"]), ("1", "1", "1"))
            self.assertEqual((c2["precision"], c2["recall"]), ("0.5000", "0.5000"))
            c1 = rows[("S01", "C1")]
            self.assertEqual((c1["tp"], c1["fp"], c1["fn"], c1["n_unmapped"]), ("1", "0", "1", "1"))
            self.assertEqual(rows[("ALL", "C2")]["precision"], "0.5000")

            with (r / "results" / "label_agreement.csv").open(encoding="utf-8") as fh:
                ag = {x["id"]: x for x in csv.DictReader(fh)}
            self.assertEqual(ag["S01"]["agreed"], "1")
            self.assertEqual(ag["S01"]["agreement"], "0.5000")  # 1 khớp / (1 + 1 chỉ Uyên có)

    def test_method_level_default_and_strict_sensitivity_run(self):
        """CPX-1 ở dòng khai báo; C1 sửa 2 chỗ trong thân method -> mặc định 1 TP (1 bản gộp), strict 0 TP."""
        import csv
        import json
        import tempfile

        import score_smells

        with tempfile.TemporaryDirectory() as d:
            r = Path(d)
            for sub in ("labels", "llm/outputs", "subjects", "src"):
                (r / sub).mkdir(parents=True)
            (r / "src" / "A.java").write_text(JAVA, encoding="utf-8")
            (r / "subjects" / "classes.csv").write_text(
                "id,file_path\nS01," + (r / "src" / "A.java").as_posix() + "\n", encoding="utf-8")
            (r / "labels" / "S01.json").write_text(json.dumps(
                {"smells": [{"code": "CPX-1", "line": 13}]}), encoding="utf-8")
            (r / "llm" / "outputs" / "S01_C1_mapped.json").write_text(json.dumps({"findings": [
                {"smell": "Complexity", "line": 17}, {"smell": "Complexity", "line": 20},
                {"smell": "none", "line": 9}]}), encoding="utf-8")

            old_r, old_root = score_smells.RESEARCH, score_smells.ROOT
            score_smells.RESEARCH, score_smells.ROOT = r, Path("/")
            try:
                score_smells.main(["score"])
                score_smells.main(["score", "--strict-lines"])
            finally:
                score_smells.RESEARCH, score_smells.ROOT = old_r, old_root

            def row(name):
                with (r / "results" / name).open(encoding="utf-8") as fh:
                    return {(x["id"], x["condition"]): x for x in csv.DictReader(fh)}[("S01", "C1")]

            m = row("smells.csv")
            self.assertEqual((m["tp"], m["fp"], m["fn"], m["n_merged"], m["n_unmapped"]), ("1", "0", "0", "1", "1"))
            s = row("smells_strict.csv")
            self.assertEqual((s["tp"], s["fp"], s["fn"], s["n_merged"]), ("0", "2", "1", "0"))


class MultiRunTest(unittest.TestCase):
    """Nhiều lần chạy, C3, và lớp cấy smell (smell cấy tách khỏi smell tự nhiên)."""

    def setUp(self):
        import tempfile

        import score_smells
        self.mod = score_smells
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.r = Path(tmp.name)
        (self.r / "labels").mkdir()
        (self.r / "llm" / "outputs").mkdir(parents=True)
        old = score_smells.RESEARCH
        self.addCleanup(setattr, score_smells, "RESEARCH", old)
        score_smells.RESEARCH = self.r

    def write(self, rel, data):
        import json
        (self.r / rel).write_text(json.dumps(data), encoding="utf-8")

    def out(self, name, *findings, **extra):
        self.write(f"llm/outputs/{name}.json",
                   {"findings": [{"smell": s, "line": n} for s, n in findings], **extra})

    def seeded_labels(self):
        self.write("labels/S1s.json", {"annotator": "seeded", "smells": [
            {"code": "CTL-2", "line": 20, "reason": "cấy: now()"},
            {"code": "OBS-2", "line": 40, "reason": "cấy: catch rỗng"},
            {"code": "CPX-1", "line": 60, "reason": "tự nhiên (từ bản gốc)"}]})

    def score(self):
        self.mod.main(["score"])

    def rows(self, name):
        import csv
        with (self.r / "results" / name).open(encoding="utf-8") as fh:
            return list(csv.DictReader(fh))

    def test_unsuffixed_file_is_run_one_and_runs_are_separate(self):
        self.write("labels/S1.json", {"smells": [{"code": "CTL-2", "line": 20}]})
        self.out("S1_C1_mapped", ("CTL-2", 20), ("OTHER", 3), ("none", 4))
        self.out("S1_C1_run2_mapped", ("OTHER", 3))
        self.out("S1_C1_changes", ("", 3))
        self.out("S1_C3_run1", ("CTL-2", 21))
        self.score()
        got = {(x["id"], x["condition"], x["run"]): (x["tp"], x["fp"], x["fn"], x["n_unmapped"])
               for x in self.rows("smells.csv")}
        want = {("C1", "1"): ("1", "0", "0", "2"), ("C1", "2"): ("0", "0", "1", "1"), ("C3", "1"): ("1", "0", "0", "0")}
        self.assertEqual(got, {(i, *k): v for i in ("S1", "ALL") for k, v in want.items()})

    def test_c1_without_complete_mapping_is_pending_not_missed(self):
        self.write("labels/S1.json", {"smells": [{"code": "CTL-2", "line": 20}]})
        self.out("S1_C1_run1")
        self.out("S1_C1_run2_mapped", ("CTL-2", 20), ("", 3))
        self.out("S1_C1_run3", status="API_ERROR")
        self.score()
        self.assertEqual(self.rows("smells.csv"), [])
        self.assertEqual([x["outcome"] for x in self.rows("smells_detail.csv")],
                         ["PENDING_MAPPING", "PENDING_MAPPING", "INVALID_OUTPUT"])

    def test_two_candidates_for_run_one_stop_the_script(self):
        self.write("labels/S1.json", {"smells": []})
        self.out("S1_C2")
        self.out("S1_C2_run1")
        with self.assertRaises(SystemExit):
            self.score()

    def test_seeded_recall_excludes_natural_smells(self):
        self.seeded_labels()
        self.write("labels/S1.json", {"smells": [{"code": "CPX-1", "line": 59}]})
        self.out("S1_C3_run1", ("CPX-1", 59))
        self.out("S1s_C3_run1", ("CTL-2", 20), ("CPX-1", 60))
        self.out("S1s_C3_run2", ("CTL-2", 20), ("OBS-2", 40))
        self.score()
        rec = {(x["dataset"], x["origin"], x["group"], x["run"]): (x["tp"], x["n_labels"])
               for x in self.rows("smells_recall.csv")}
        self.assertEqual(rec[("seeded", "seeded", "ALL", "1")], ("1", "2"))
        self.assertEqual(rec[("seeded", "seeded", "ALL", "2")], ("2", "2"))
        self.assertEqual(rec[("seeded", "seeded", "ALL", "ALL")], ("3", "4"))
        self.assertEqual(rec[("seeded", "seeded", "Observability", "ALL")], ("1", "2"))
        self.assertEqual(rec[("seeded", "natural", "ALL", "ALL")], ("1", "2"))
        self.assertEqual(rec[("original", "natural", "ALL", "ALL")], ("1", "1"))
        totals = {(x["dataset"], x["run"]): x["tp"] for x in self.rows("smells.csv") if x["id"] == "ALL"}
        self.assertEqual(totals, {("original", "1"): "1", ("seeded", "1"): "2", ("seeded", "2"): "2"})

    def test_recall_by_code_ignores_line_and_counts_each_finding_once(self):
        self.write("labels/S1.json", {"smells": [{"code": "CPX-1", "line": 20}, {"code": "CPX-1", "line": 60},
                                                 {"code": "OBS-3", "line": 80}]})
        self.write("llm/outputs/S1_C2.json", {"findings": [
            {"code": "CPX-1", "smell": "Complexity", "line": 40}, {"code": "OBS-2", "smell": "Observability", "line": 80}]})
        self.score()
        row = next(x for x in self.rows("smells_recall.csv") if (x["group"], x["run"]) == ("ALL", "1"))
        self.assertEqual((row["tp"], row["tp_code"], row["n_labels"]), ("1", "1", "3"))
        # OBS-2 cùng dòng, cùng nhóm với OBS-3: tính TP theo quy tắc chính, nhưng không đúng mã.

    def test_unknown_origin_in_seeded_file_is_an_error(self):
        self.write("labels/S1s.json", {"annotator": "seeded", "smells": [{"code": "CTL-2", "line": 20}]})
        with self.assertRaises(ValueError):
            self.score()

    def test_stability_uses_matching_rule(self):
        self.write("labels/S1.json", {"smells": []})
        for k, f in enumerate([[("CTL-2", 20)], [("CTL-2", 22)], [("CTL-2", 20), ("OBS-2", 50)]], 1):
            self.out(f"S1_C3_run{k}", *f)
            self.out(f"S1_C2_run{k}")
        self.out("S1_C1_mapped", ("CTL-2", 20))
        self.score()
        st = {x["condition"]: (x["n_runs"], x["identical"], x["jaccard"]) for x in self.rows("smells_stability.csv")}
        self.assertEqual(st, {"C1": ("1", "", ""), "C2": ("3", "yes", "1.0000"),
                              "C3": ("3", "no", "0.6667")})  # (1 + 1/2 + 1/2) / 3


if __name__ == "__main__":
    unittest.main()
