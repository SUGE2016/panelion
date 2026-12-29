"""Exercise format selection with an actual index and an explicit base tree."""

from pathlib import Path
import subprocess
import tempfile
import unittest

from format_scope import MANAGER, changed_sources, manager_files


class FormatScopeTest(unittest.TestCase):
    def test_edited_staged_renamed_deleted_and_untracked(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)

            def git(*args):
                return subprocess.check_output(["git", *args], cwd=root, text=True).strip()

            git("init", "-q")
            for name in ("Old.java", "Unchanged.java", "Delete.java", "Before.java"):
                (root / name).write_text("class Example {}\n")
            git("add", "--", "Old.java", "Unchanged.java", "Delete.java", "Before.java")
            base = git("write-tree")
            (root / "Old.java").write_text("class Changed {}\n")
            (root / "Delete.java").unlink()
            git("mv", "Before.java", "After.java")
            new = f"{MANAGER}/tests/a test.ts"
            (root / new).parent.mkdir(parents=True)
            (root / new).touch()
            changed = changed_sources(root, base)
            self.assertEqual(changed, {"Old.java", "After.java", new})
            self.assertEqual(manager_files(changed), {"tests/a test.ts"})

    def test_only_manager_source_and_tests(self):
        self.assertEqual(
            manager_files({f"{MANAGER}/src/Main.vue", f"{MANAGER}/public/config.js", "app.js"}),
            {"src/Main.vue"},
        )


if __name__ == "__main__":
    unittest.main()
