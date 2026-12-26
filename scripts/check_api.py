"""Check the running service's OpenAPI contract against reviewed legacy names."""

import json
from pathlib import Path
import subprocess
import sys

HERE = Path(__file__).resolve().parent
METHODS = {"get", "put", "post", "patch", "delete", "head", "options", "trace"}


def fingerprints(document, issue):
    path = issue["path"]
    rule = issue["code"]
    if len(path) >= 2 and path[0] == "paths":
        route = path[1]
        if rule in {"product-path", "product-resource"}:
            methods = METHODS.intersection(document["paths"][route])
            if methods:
                return {f"{rule} {method.upper()} {route}" for method in methods}
        if (
            rule == "product-query"
            and len(path) == 6
            and path[2] in METHODS
            and path[3] == "parameters"
        ):
            param = document["paths"][route][path[2]]["parameters"][int(path[4])]
            if "name" in param:
                return {f"{rule} {path[2].upper()} {route} {param['name']}"}
    return {f"{rule} {' '.join(map(str, path))}: {issue['message']}"}


def violations(spec):
    document = json.loads(spec.read_text(encoding="utf-8"))
    if not document.get("paths"):
        raise ValueError("Missing OpenAPI paths")
    result = subprocess.run(
        [
            "npm",
            "exec",
            "--yes",
            "--ignore-scripts",
            "--prefer-offline",
            "--package=@stoplight/spectral-cli@6.17.1",
            "--",
            "spectral",
            "lint",
            "--ruleset",
            str(HERE / "spectral.yaml"),
            "--format=json",
            "--quiet",
            str(spec),
        ],
        stdout=subprocess.PIPE,
        text=True,
        encoding="utf-8",
    )
    if result.returncode not in (0, 1) or not result.stdout.strip():
        result.check_returncode()
    if not result.stdout.strip():
        raise RuntimeError("Spectral produced no diagnostic report")
    errors = set()
    for issue in json.loads(result.stdout):
        if issue["severity"] == 0:
            errors.update(fingerprints(document, issue))
    if result.returncode and not errors:
        result.check_returncode()
    return errors


def main(spec):
    baseline = set((HERE / "api-legacy.txt").read_text(encoding="utf-8").splitlines())
    current = violations(spec)
    for entry in sorted(baseline - current):
        print("Remove unused API exception:", entry)
    for entry in sorted(current - baseline):
        print("OpenAPI error:", entry)
    if current != baseline:
        raise SystemExit(1)
    print(f"PASS: OpenAPI, {len(current)} legacy exceptions")


if __name__ == "__main__":
    main(Path(sys.argv[1]))
