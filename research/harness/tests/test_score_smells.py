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


if __name__ == "__main__":
    unittest.main()
