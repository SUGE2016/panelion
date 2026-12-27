"""Reject fallback to the old GTK/glib chain or non-registry Tauri dependencies."""

import json
from pathlib import Path
import subprocess
import tomllib

ROOT = Path(__file__).resolve().parents[1]
DESKTOP = ROOT / "maps-flexible-kanban-desktop/src-tauri"
TAURI_PACKAGES = {
    "tauri",
    "tauri-runtime",
    "tauri-runtime-wry",
    "tauri-build",
    "tauri-macros",
    "tauri-codegen",
    "tauri-utils",
}


def main():
    manifest = tomllib.loads((DESKTOP / "Cargo.toml").read_text())
    patches = manifest.get("patch", {}).get("crates-io", {})
    assert "glib" not in patches, "Remove the local glib override"
    assert not (DESKTOP / "vendor/glib").exists(), "Vendored glib must not be shipped"
    assert TAURI_PACKAGES.isdisjoint(patches), "Use stable crates.io releases"
    packages = tomllib.loads((DESKTOP / "Cargo.lock").read_text())["package"]
    assert not (
        {"tauri-plugin-opener", "zbus", "zbus_names", "zvariant", "zvariant_derive"}
        & {p["name"] for p in packages}
    ), "Unused opener dependency chain returned"
    assert not any(p["name"] == "chrono" for p in packages), "chrono returned to the lock file"
    upstream = json.loads((ROOT / "UPSTREAM-DEPENDENCIES.json").read_text())
    assert upstream["published_release"]
    assert {p["name"] for p in upstream["packages"]} == TAURI_PACKAGES
    for expected in upstream["packages"]:
        name = expected["name"]
        matches = [p for p in packages if p["name"] == name]
        assert len(matches) == 1 and matches[0]["source"].startswith("registry+"), name
        assert expected["version"].count(".") == 2 and "-" not in expected["version"], name
        assert all(matches[0][key] == value for key, value in expected.items()), name
    for name, prefix in [("gtk", "0.19."), ("glib", "0.22."), ("webkit2gtk", "3.")]:
        matches = [p for p in packages if p["name"] == name]
        assert len(matches) == 1 and matches[0]["version"].startswith(prefix), name
        assert matches[0].get("source", "").startswith("registry+"), name
    tree = subprocess.run(
        [
            "cargo",
            "tree",
            "--locked",
            "--target",
            "all",
            "--all-features",
            "--prefix",
            "none",
            "--format",
            "{p}",
        ],
        cwd=DESKTOP,
        check=True,
        capture_output=True,
        text=True,
    ).stdout
    assert not any(line.startswith("chrono v") for line in tree.splitlines()), (
        "Unmaintained chrono entered the build graph"
    )
    print("PASS: stable Tauri releases; single GTK/glib/WebKit chain; no glib patch")


if __name__ == "__main__":
    main()
