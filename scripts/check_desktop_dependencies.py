"""Reject fallback to the old GTK/glib chain or an unpinned Tauri checkout."""

from pathlib import Path
import subprocess
import tomllib

ROOT = Path(__file__).resolve().parents[1]
DESKTOP = ROOT / "maps-flexible-kanban-desktop/src-tauri"
REVISION = "8cbd4f2001a40ee84c444fa94f3eca8f7d48b174"
REPOSITORY = "https://github.com/tauri-apps/tauri"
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
    patches = manifest["patch"]["crates-io"]
    assert "glib" not in patches, "Remove the local glib override"
    assert not (DESKTOP / "vendor/glib").exists(), "Vendored glib must not be shipped"
    for name in TAURI_PACKAGES:
        assert patches[name] == {"git": REPOSITORY, "rev": REVISION}, name
    packages = tomllib.loads((DESKTOP / "Cargo.lock").read_text())["package"]
    assert not (
        {"tauri-plugin-opener", "zbus", "zbus_names", "zvariant", "zvariant_derive"}
        & {p["name"] for p in packages}
    ), "Unused opener dependency chain returned"
    source = f"git+{REPOSITORY}?rev={REVISION}#{REVISION}"
    for name in TAURI_PACKAGES:
        matches = [p for p in packages if p["name"] == name]
        assert len(matches) == 1 and matches[0].get("source") == source, name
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
    print("PASS: official Tauri revision pinned; single GTK/glib/WebKit chain; no glib patch")


if __name__ == "__main__":
    main()
