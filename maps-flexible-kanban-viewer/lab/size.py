"""Measure the Viewer build and optionally enforce its production budgets."""

import argparse
import gzip
from pathlib import Path
import re

# Upper bounds in KiB (raw, gzip). Preserve the complete, lazy legacy APIs.
LAZY = {
    "js/widget-echarts.*.js": (1110, 365),
    "js/widget-x6.*.js": (790, 217),
    "widget-runtime/vue2.js": (740, 220),
}


def measure(dist, check=False):
    links = re.findall(
        r'(?:href|src)="(?:\./)?((?:css|js)/[^"]+\.(?:js|css))"',
        (dist / "index.html").read_text(),
    )
    if not links or len(links) != len(set(links)):
        raise ValueError("Missing or repeated entry assets")
    files = {p: p.read_bytes() for p in dist.rglob("*") if p.suffix in {".js", ".css"}}
    entry = {dist / link for link in links}

    def report(name, paths, raw_limit, gzip_limit):
        raw = sum(len(files[p]) for p in paths) / 1024
        zipped = sum(len(gzip.compress(files[p], compresslevel=9)) for p in paths) / 1024
        print(f"{name}: {raw:.1f} KiB, gzip {zipped:.1f} KiB")
        if check and (raw > raw_limit or zipped > gzip_limit):
            raise ValueError(f"{name} exceeds {raw_limit} KiB or gzip {gzip_limit} KiB")

    print(dist, *links)
    report("entry", entry, 482, 165)
    report("all JS + CSS", files, 3900, 1210)
    if not check:
        return
    remaining = set(files)
    for pattern, limits in LAZY.items():
        matches = set(dist.glob(pattern))
        if len(matches) != 1 or matches & entry:
            raise ValueError(f"Expected one lazy asset: {pattern}")
        report(pattern, matches, *limits)
        remaining -= matches
    for path in remaining:
        if len(files[path]) > 244 * 1024:
            raise ValueError(f"{path} exceeds 244 KiB")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    parser.add_argument("folders", nargs="+", type=Path)
    args = parser.parse_args()
    for folder in args.folders:
        measure(folder, args.check)
