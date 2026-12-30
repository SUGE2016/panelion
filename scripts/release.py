"""Build public archives or validate the complete, locally signed release set."""

import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
VERSION = json.loads((ROOT / "PROJECT-METADATA.json").read_text(encoding="utf-8"))[
    "release_version"
]
PREFIX = f"panelion-{VERSION}-"
MODULE = "maps-flexible-kanban-"


def build(out):
    out.mkdir(parents=True, exist_ok=False)
    for name, tree, prefix in [
        ("source", "HEAD", f"panelion-{VERSION}/"),
        ("cli-mcp", "HEAD:hqit-kanban-cli", ""),
    ]:
        subprocess.run(
            [
                "git",
                "archive",
                "--format=zip",
                f"--prefix={prefix}",
                "-o",
                out / f"{PREFIX}{name}.zip",
                tree,
            ],
            cwd=ROOT,
            check=True,
        )
    for name in ("viewer", "manager"):
        dist = ROOT / (MODULE + name) / "dist"
        for notice in ("LICENSE.zh-CN.md", "THIRD-PARTY-NOTICES.md"):
            shutil.copyfile(ROOT / notice, dist / notice)
        shutil.copytree(
            ROOT / "third-party-notices", dist / "third-party-notices", dirs_exist_ok=True
        )
        shutil.make_archive(str(out / (PREFIX + name)), "zip", dist)
    shutil.copyfile(ROOT / (MODULE + "widgets") / "dist/import.zip", out / (PREFIX + "widgets.zip"))
    shutil.copyfile(
        ROOT / (MODULE + "service") / f"target/maps-flexible-kanban-{VERSION}.jar",
        out / (PREFIX + "service.jar"),
    )


def verify(out, complete):
    expected = {
        "source.zip": f"panelion-{VERSION}/PROJECT-METADATA.json",
        "cli-mcp.zip": "kanban_cli/mcp.py",
        "service.jar": "META-INF/MANIFEST.MF",
        "viewer.zip": "index.html",
        "manager.zip": "index.html",
        "widgets.zip": "manifest.json",
    }
    if complete:
        expected["android.apk"] = "AndroidManifest.xml"
        expected["windows-x64-setup.exe"] = None
    if {p.name for p in out.iterdir()} - {"SHA256SUMS"} != {PREFIX + n for n in expected}:
        raise ValueError("Unexpected or missing release artifacts")
    lines = []
    for suffix, entry in sorted(expected.items()):
        path = out / (PREFIX + suffix)
        if entry:
            with ZipFile(path) as archive:
                if entry not in archive.namelist() or archive.testzip():
                    raise ValueError(path)
                if suffix == "source.zip":
                    if json.loads(archive.read(entry))["release_version"] != VERSION:
                        raise ValueError("Wrong source version")
                if suffix == "widgets.zip":
                    widgets = json.loads(archive.read(entry))["widgets"]
                    if not widgets or any(w["file"] not in archive.namelist() for w in widgets):
                        raise ValueError("Incomplete widget set")
                if suffix == "service.jar" and b"Start-Class:" not in archive.read(entry):
                    raise ValueError("Missing application entry point")
        elif path.read_bytes()[:2] != b"MZ":
            raise ValueError(path)
        with path.open("rb") as stream:
            lines.append(f"{hashlib.file_digest(stream, 'sha256').hexdigest()}  {path.name}\n")
    (out / "SHA256SUMS").write_text("".join(lines), encoding="ascii", newline="\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("build", "finalize"))
    parser.add_argument("directory", type=Path)
    args = parser.parse_args()
    directory = args.directory.resolve()
    if args.action == "build":
        build(directory)
    verify(directory, args.action == "finalize")
