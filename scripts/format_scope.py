"""Include new and edited sources without reformatting untouched legacy files."""

from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1]
MANAGER = "maps-flexible-kanban-manager"


def changed_sources(root=ROOT, base=None):
    if not (root / ".git").exists():
        return set()  # Source archive: the permanent checks still apply.

    def git(*args):
        return subprocess.check_output(["git", *args], cwd=root).decode().strip("\n")

    if not base:
        # Local branches include committed changes since they diverged from main.
        base = "HEAD"
        if git("branch", "--list", "--remote", "origin/main"):
            base = git("merge-base", "HEAD", "origin/main")
    names = git("diff", "--name-only", "-z", "--no-renames", "--diff-filter=AMT", base, "--")
    names += git("ls-files", "--others", "--exclude-standard", "-z")
    return {
        name
        for name in names.split("\0")
        if name.endswith((".java", ".py", ".vue", ".ts", ".js"))
        and (root / name).is_file()
        and not (root / name).is_symlink()
    }


def manager_files(changed):
    return set(
        path.removeprefix(MANAGER + "/")
        for path in changed
        if path.startswith((MANAGER + "/src/", MANAGER + "/tests/"))
        and path.endswith((".vue", ".ts", ".js"))
    )
