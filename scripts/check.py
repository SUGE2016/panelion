"""Run the same core quality gate locally and in GitHub Actions."""

import os
from pathlib import Path
import subprocess
import sys
import tempfile

from format_scope import changed_sources, manager_files

ROOT = Path(__file__).resolve().parents[1]


def run(command, directory=ROOT, env=None):
    print("CHECK", directory.name, " ".join(command), flush=True)
    subprocess.run(command, cwd=directory, env=env, check=True)


def main():
    run(
        [
            sys.executable,
            "-m",
            "ruff",
            "check",
            "scripts",
            "examples",
            "hqit-kanban-cli",
            "hqit-IdP-OIDC",
        ]
    )
    changed = changed_sources(base=os.getenv("FORMAT_BASE"))
    python_files = sorted(
        p
        for p in changed
        if p.startswith(("hqit-kanban-cli/", "hqit-IdP-OIDC/")) and p.endswith(".py")
    )
    run([sys.executable, "-m", "ruff", "format", "--check", "scripts", "examples", *python_files])
    run([sys.executable, "scripts/test_format_scope.py"])
    run([sys.executable, "scripts/check_metadata.py"])
    run([sys.executable, "scripts/check_desktop_dependencies.py"])
    run([sys.executable, "scripts/check_java_format.py"])
    run([sys.executable, "scripts/test_dependency_audit.py"])
    run(["sh", "mvnw", "-B", "test", "package"], ROOT / "maps-flexible-kanban-service")
    run(["cargo", "build", "--release", "--locked"], ROOT / "s3box")
    run(["cargo", "test", "--locked"], ROOT / "s3box")
    run([sys.executable, "scripts/test_upload_limits.py"])
    run(
        [sys.executable, "-m", "unittest", "discover", "-s", "tests", "-v"],
        ROOT / "hqit-kanban-cli",
    )

    run([sys.executable, "-m", "unittest", "discover", "-s", "tests", "-v"], ROOT / "hqit-IdP-OIDC")

    run(["node", "build/pack/check-boundary.js"], ROOT / "maps-flexible-kanban-widgets")
    run(["node", "--test", "tests/state.test.cjs"], ROOT / "maps-flexible-kanban-widgets")
    with tempfile.TemporaryDirectory(prefix="kanban-desktop-tests-") as directory:
        binary = str(Path(directory) / "config-path-tests")
        run(
            [
                "rustc",
                "--test",
                "maps-flexible-kanban-desktop/src-tauri/src/config_path.rs",
                "-o",
                binary,
            ]
        )
        run([binary])

    env = os.environ.copy()
    env.update(
        CYPRESS_INSTALL_BINARY="0", NODE_OPTIONS="--openssl-legacy-provider", HUSKY="0", CI="true"
    )
    registry = os.environ.get("NPM_CONFIG_REGISTRY", "https://registry.npmjs.org")
    manager = ROOT / "maps-flexible-kanban-manager"
    run(
        ["npm", "ci", "--ignore-scripts", "--registry=" + registry, "--no-audit", "--no-fund"],
        manager,
        env,
    )
    run([sys.executable, "scripts/check_frontend.py"], env=env)
    run(
        [
            "node",
            "node_modules/prettier/bin/prettier.cjs",
            "--check",
            *sorted(
                set((ROOT / "scripts/manager-format-files.txt").read_text().splitlines())
                | manager_files(changed)
            ),
        ],
        manager,
        env,
    )
    run(["node", "node_modules/vue-tsc/bin/vue-tsc.js", "--noEmit"], manager, env)
    run(["npm", "run", "test", "--", "--run"], manager, env)
    run(["npm", "run", "build"], manager, env)

    viewer = ROOT / "maps-flexible-kanban-viewer"
    run(["npm", "ci", "--registry=" + registry, "--no-audit", "--no-fund"], viewer, env)
    run(
        [
            "node",
            "node_modules/eslint/bin/eslint.js",
            "src",
            "tests/unit",
            "--ext",
            ".vue,.js",
            "--max-warnings",
            "0",
        ],
        viewer,
        env,
    )
    run(["npm", "run", "test:unit", "--", "--reporter", "dot"], viewer, env)
    run(["npm", "run", "build"], viewer, env)
    run([sys.executable, "lab/size.py", "--check", "dist"], viewer)
    run([sys.executable, "scripts/test_dev_servers.py"])
    with tempfile.TemporaryDirectory(prefix="kanban-openapi-") as directory:
        spec = str(Path(directory) / "openapi.json")
        run(
            [sys.executable, "scripts/test_auth.py"],
            env={**os.environ, "PANELION_OPENAPI_OUTPUT": spec},
        )
        run([sys.executable, "scripts/check_api.py", spec])
        run([sys.executable, "scripts/test_api_rules.py"])
    run([sys.executable, "scripts/test_authoring_flow.py"])
    run([sys.executable, "scripts/test_api_limits.py"])
    run([sys.executable, "scripts/test_app_access.py"])
    run([sys.executable, "scripts/test_editor_delegation.py"])
    run([sys.executable, "scripts/test_scoped_workflow.py"])
    run(
        [
            "node",
            "--test",
            "integrations/node-red/test/routing.test.cjs",
            "integrations/node-red/test/embed.test.cjs",
        ]
    )
    run([sys.executable, "scripts/test_node_red_plugin.py"])
    run([sys.executable, "scripts/test_vendor_runtime.py"])
    run(
        [
            "npm",
            "ci",
            "--legacy-peer-deps",
            "--replace-registry-host=always",
            "--ignore-scripts",
            "--registry=" + registry,
            "--no-audit",
            "--no-fund",
        ],
        ROOT / "maps-flexible-kanban-widgets/build/pack",
        env,
    )
    run([sys.executable, "scripts/test_widget_runtimes.py"], env=env)
    run([sys.executable, "scripts/test_demo_browser.py"])
    desktop = ROOT / "maps-flexible-kanban-desktop"
    run(
        ["npm", "ci", "--ignore-scripts", "--registry=" + registry, "--no-audit", "--no-fund"],
        desktop,
        env,
    )
    run(["npm", "run", "build"], desktop, env)
    run([sys.executable, "scripts/test_backup_csp.py"])

    print("PASS: all core CI checks", flush=True)


if __name__ == "__main__":
    main()
