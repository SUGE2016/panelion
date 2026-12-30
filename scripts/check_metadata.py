"""Validate metadata and license consistency without changing dependency versions."""

import ast
import json
from pathlib import Path
import re
import tomllib
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def check_action_runtimes(workflows):
    # First official major of each action using the Node 24 runner.
    minimum = {
        "checkout": 5,
        "setup-java": 5,
        "setup-node": 5,
        "setup-python": 6,
        "upload-artifact": 6,
    }
    for path in workflows.glob("*.y*ml"):
        refs = re.findall(r"""uses:\s*["']?actions/([\w-]+)@v(\d+)\b""", path.read_text())
        for action, major in refs:
            if action in minimum:
                assert int(major) >= minimum[action], (path, action, major)


def main():
    check_action_runtimes(ROOT / ".github/workflows")
    metadata = read_json(ROOT / "PROJECT-METADATA.json")
    version = metadata["release_version"]
    assert re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version)
    assert all(m["version"] == version for m in metadata["modules"])
    idp = ROOT / "hqit-IdP-OIDC"
    assert tomllib.loads((idp / "pyproject.toml").read_text())["project"]["version"] == version
    assert read_json(idp / "ui/package.json")["version"] == version
    assert ET.parse(idp / "tools/identity-migrations/pom.xml").findtext("{*}version") == version
    viewer = ROOT / "maps-flexible-kanban-viewer"
    assert read_json(viewer / "build/html/package.json")["version"] == version
    assert (
        read_json(viewer / "package-lock.json")["packages"]["node_modules/html-minifier-terser"][
            "resolved"
        ]
        == "build/html"
    )
    for path, token in [
        ("maps-flexible-kanban-service/src/main/resources/application.yml", f"Version: {version}"),
        ("maps-flexible-kanban-viewer/public/config.js", f"version: '{version}'"),
        (
            "maps-flexible-kanban-manager/src/store/modules/useConfigStore.ts",
            f"version: 'v{version}'",
        ),
    ]:
        assert token in (ROOT / path).read_text(encoding="utf-8"), path
    source = read_json(ROOT / "SOURCE-MANIFEST.json")
    assert {m["module"] for m in metadata["modules"]} == {m["module"] for m in source["modules"]}
    original_license = (ROOT / "LICENSE.zh-CN.md").read_bytes()
    for module in metadata["modules"]:
        directory = ROOT / module["module"]
        license_path = directory / module["license_file"]
        assert license_path.is_file(), license_path
        if module["module"] != "s3box":
            assert license_path.read_bytes() == original_license, license_path
        if (directory / "package.json").exists():
            assert read_json(directory / "package.json")["version"] == module["version"]
    package_paths = [ROOT / row["module"] / "package.json" for row in metadata["modules"]]
    package_paths.append(ROOT / "maps-flexible-kanban-widgets/build/pack/package.json")
    for path in package_paths:
        if not path.exists():
            continue
        package = read_json(path)
        assert package.get("private") is True, path
        assert package["repository"]["url"] == "git+" + metadata["public_repository"] + ".git"
        assert package["repository"]["directory"] == path.parent.relative_to(ROOT).as_posix()
        assert package["license"] == "SEE LICENSE IN LICENSE.zh-CN.md", path
        assert (path.parent / "LICENSE.zh-CN.md").read_bytes() == original_license
        assert package["packageManager"] == "npm@" + metadata["node_toolchain"]["npm"]
        assert package.get("engines", {}).get("node"), path
        assert not (path.parent / "pnpm-lock.yaml").exists(), path
        if package.get("dependencies") or package.get("devDependencies"):
            lock = read_json(path.parent / "package-lock.json")
            root = lock["packages"][""]
            for key in ["name", "version", "dependencies", "devDependencies", "license", "engines"]:
                assert root.get(key) == package.get(key), (path, key)
    viewer = ROOT / "maps-flexible-kanban-viewer"
    packages = read_json(viewer / "package-lock.json")["packages"]
    for path, entry in packages.items():
        if path.endswith("node_modules/vue") and entry["version"].startswith("2."):
            assert entry.get("name") == "vue-patched", path
        if path.endswith("node_modules/@vue/compiler-sfc"):
            assert not entry["version"].startswith("2."), path
    desktop = ROOT / "maps-flexible-kanban-desktop"
    cargo = tomllib.loads((desktop / "src-tauri/Cargo.toml").read_text())["package"]
    assert cargo["version"] == read_json(desktop / "package.json")["version"]
    assert cargo["version"] == read_json(desktop / "src-tauri/tauri.conf.json")["version"]
    assert (desktop / "src-tauri" / cargo["license-file"]).read_bytes() == original_license
    assert cargo["publish"] is False
    s3box = tomllib.loads((ROOT / "s3box/Cargo.toml").read_text())["package"]
    assert s3box["license"] == "Apache-2.0"
    versions = {m["module"]: m["version"] for m in metadata["modules"]}
    assert s3box["version"] == versions["s3box"]
    pom = ET.parse(ROOT / "maps-flexible-kanban-service/pom.xml").getroot()
    ns = {"m": "http://maven.apache.org/POM/4.0.0"}
    assert pom.findtext("m:version", namespaces=ns) == versions["maps-flexible-kanban-service"]
    assert "ECNU" in pom.findtext("m:licenses/m:license/m:name", namespaces=ns)
    assert (ROOT / "hqit-IdP-OIDC/VERSION").read_text().strip() == versions["hqit-IdP-OIDC"]
    tree = ast.parse((ROOT / "hqit-kanban-cli/kanban_cli/__init__.py").read_text())
    cli_version = next(
        ast.literal_eval(node.value)
        for node in tree.body
        if isinstance(node, ast.Assign)
        and any(
            isinstance(target, ast.Name) and target.id == "__version__" for target in node.targets
        )
    )
    assert cli_version == versions["hqit-kanban-cli"]
    gradle = (ROOT / "maps-flexible-kanban-android/app/build.gradle").read_text()
    assert (
        re.search(r'versionName "([^"]+)"', gradle)[1] == versions["maps-flexible-kanban-android"]
    )
    assert int(re.search(r"versionCode (\d+)", gradle)[1]) > 0
    for path in (ROOT / "maps-flexible-kanban-widgets/packages/widgets").glob("*/widget.json"):
        widget = read_json(path)
        for key in ["entry", "icon"]:
            assert (path.parent / widget[key]).is_file(), (path, key)
    # Independently packaged login pages must ship the same theme and mark.
    viewer = ROOT / "maps-flexible-kanban-viewer"
    manager = ROOT / "maps-flexible-kanban-manager"
    idp = ROOT / "hqit-IdP-OIDC/static"
    for asset in (manager / "src/assets/panelion-login.css", idp / "panelion.css"):
        assert asset.read_text() == (viewer / "src/assets/panelion-login.css").read_text(), asset
    for asset in (manager / "public/menuFavicon.png", idp / "panelion.png"):
        assert asset.read_bytes() == (viewer / "public/menuFavicon.png").read_bytes(), asset
    manifest = ET.parse(ROOT / "maps-flexible-kanban-android/app/src/main/AndroidManifest.xml")
    for element in manifest.iter():
        assert not (element.text or "").strip(), element.tag
        assert not (element.tail or "").strip(), element.tag
    for key in ["kanban.homepage", "kanban.scm.url"]:
        assert pom.findtext("m:properties/m:" + key, namespaces=ns) == metadata["public_repository"]
    assert pom.findtext("m:developers/m:developer/m:name", namespaces=ns) == "HQIT"
    for icon in read_json(desktop / "src-tauri/tauri.conf.json")["bundle"]["icon"]:
        assert (desktop / "src-tauri" / icon).is_file(), icon
    print(
        f"PASS: metadata for {len(metadata['modules'])} modules, "
        f"{sum(path.exists() for path in package_paths)} npm manifests, locks, licenses and widget entries"
    )


if __name__ == "__main__":
    main()
