import unittest
from release import Commit, plan, with_entry
from datetime import UTC, datetime


class Planner(unittest.TestCase):
    def test_archive_rules_alone_trigger_a_patch(self):
        last = (0, 1, 0)
        change = Commit(
            "248264a",
            "perf(php): exclude development files from Composer archives",
            ("php/.gitattributes",),
        )
        release = plan(last, last, [change], "")
        self.assertIsNotNone(release)
        self.assertEqual(release.version, (0, 1, 1))

    def test_versions(self):
        last = (0, 1, 0)
        for subject, version in [
            ("feat(php): new", (0, 2, 0)),
            ("fix!: breaking", (0, 2, 0)),
            ("chore(deps): update", (0, 1, 1)),
            ("perf: faster", (0, 1, 1)),
            ("revert: restore", (0, 1, 1)),
            ("fix: defect", (0, 1, 1)),
        ]:
            change = Commit("abc", subject, ("php/src/HttpError.php",))
            result = plan(last, last, [change], "")
            self.assertEqual(result.version, version)
            entry = with_entry("", result, datetime.now(UTC))
            self.assertEqual(plan(last, version, [], entry).notes, result.notes)
        test = Commit("abc", "feat: unrelated", ("php/tests/Test.php",))
        self.assertIsNone(plan(last, last, [test], ""))
        self.assertTrue(plan((0, 0, 0), last, [], "## 0.1.0 (initial)\nFirst").prepared)
