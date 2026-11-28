"""Require zero ESLint errors and warnings in Manager source and tests."""

from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]


def main():
    return subprocess.run(
        [
            "node",
            "node_modules/eslint/bin/eslint.js",
            "src",
            "tests",
            "--ext",
            ".vue,.ts,.js",
            "--max-warnings",
            "0",
        ],
        cwd=ROOT / "maps-flexible-kanban-manager",
        check=False,
    ).returncode


if __name__ == "__main__":
    sys.exit(main())
