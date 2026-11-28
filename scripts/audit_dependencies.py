"""Audit complete npm graphs and Maven/Gradle runtime and build dependencies."""

import argparse
import concurrent.futures
import json
from pathlib import Path
import re
import subprocess
import tempfile
import urllib.request
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
NPM = {
    "Viewer": "maps-flexible-kanban-viewer",
    "Manager": "maps-flexible-kanban-manager",
    "Desktop": "maps-flexible-kanban-desktop",
    "Widgets pack": "maps-flexible-kanban-widgets/build/pack",
}


def execute(command, directory):
    result = subprocess.run(command, cwd=directory, capture_output=True, text=True)
    if result.returncode:
        raise RuntimeError(result.stderr[-2000:] or result.stdout[-2000:])
    return result.stdout


def api(path, payload=None):
    request = urllib.request.Request(
        "https://api.osv.dev/v1/" + path,
        data=None if payload is None else json.dumps(payload).encode(),
        headers={"Content-Type": "application/json"},
    )
    with urllib.request.urlopen(request, timeout=90) as response:
        return json.load(response)


def audit_npm():
    result = {}
    for name, folder in NPM.items():
        run = subprocess.run(
            [
                "npm",
                "audit",
                "--json",
                "--prefer-offline",
                "--fetch-retries=1",
                "--fetch-timeout=20000",
                "--registry=https://registry.npmjs.org",
            ],
            cwd=ROOT / folder,
            capture_output=True,
            text=True,
        )
        data = json.loads(run.stdout)
        if "metadata" not in data:
            raise RuntimeError("npm audit failed for " + name)
        result[name] = data
    return result


def maven_plugin_realms(log):
    realms = {}
    current = None
    for line in log.splitlines():
        created = re.search(r"Created new class realm plugin>([\w.-]+:[\w.-]+):([\w.+-]+)", line)
        if created:
            current = created[1]
            realms[current] = {"version": created[2], "artifacts": set()}
        included = re.search(
            r"Included: ([\w.-]+):([\w.-]+):(?:jar|maven-plugin):(?:[\w.-]+:)?([\w.+-]+)\s*$", line
        )
        if current and included:
            realms[current]["artifacts"].add((included[1] + ":" + included[2], included[3]))
    if not realms or any(not item["artifacts"] for item in realms.values()):
        raise RuntimeError("Missing Maven plugin realm evidence")
    return realms


def validate_declared_plugins(pom, realms):
    ns = {"m": "http://maven.apache.org/POM/4.0.0"}
    root = ET.fromstring(pom)
    declared = {}
    for path in ["m:build/m:plugins/m:plugin", "m:profiles/m:profile/m:build/m:plugins/m:plugin"]:
        for plugin in root.findall(path, ns):
            name = (
                plugin.findtext("m:groupId", "org.apache.maven.plugins", ns)
                + ":"
                + plugin.findtext("m:artifactId", namespaces=ns)
            )
            if name not in realms:
                raise RuntimeError("Declared plugin was not exercised: " + name)
            overrides = []
            for dependency in plugin.findall("m:dependencies/m:dependency", ns):
                coordinate = (
                    dependency.findtext("m:groupId", namespaces=ns)
                    + ":"
                    + dependency.findtext("m:artifactId", namespaces=ns)
                )
                version = dependency.findtext("m:version", namespaces=ns)
                if (coordinate, version) not in realms[name]["artifacts"]:
                    raise RuntimeError(
                        "Plugin override not loaded: " + coordinate + ":" + str(version)
                    )
                overrides.append((coordinate, version))
            declared[name] = overrides
    return declared


def resolved_plugin_artifacts(text, realms, declared):
    result = {}
    current = None
    for line in text.splitlines():
        match = re.match(
            r"(\s+)([\w.-]+):([\w.-]+):(?:jar|maven-plugin):(?:[\w.-]+:)?([\w.+-]+)\s*$", line
        )
        if not match:
            continue
        name, version = match[2] + ":" + match[3], match[4]
        if len(match[1]) == 3:
            if name not in realms or version != realms[name]["version"]:
                raise RuntimeError("Unexpected resolved plugin: " + name + ":" + version)
            current = name
            result[current] = {(name, version)}
        elif current:
            result[current].add((name, version))
    if set(result) != set(realms):
        raise RuntimeError("Incomplete resolved Maven plugin inventory")
    for plugin, overrides in declared.items():
        if not set(overrides) <= result[plugin]:
            raise RuntimeError("Resolved plugin overrides differ from loaded versions: " + plugin)
    return result


def high_findings(result, include_available=False):
    count = sum(
        v["metadata"]["vulnerabilities"][level]
        for v in result["npm"].values()
        for level in ["high", "critical"]
    )
    jvm = result.get("jvm", {})
    active_ids = {identifier for hit in jvm.get("findings", []) for identifier in hit["ids"]}
    return count + sum(
        jvm["advisories"][identifier].get("database_specific", {}).get("severity")
        in ["HIGH", "CRITICAL"]
        for identifier in active_ids
    )


def audit_jvm():
    coordinates = {}

    def add(name, version, scope):
        coordinates.setdefault((name, version), set()).add(scope)

    with tempfile.TemporaryDirectory(prefix="kanban-dependency-audit-") as directory:
        directory = Path(directory)
        for goal, scope in [
            ("dependency:list", "Service runtime"),
        ]:
            output = directory / (scope.replace(" ", "-") + ".txt")
            execute(
                ["sh", "mvnw", "-B", goal, "-DincludeScope=runtime", "-DoutputFile=" + str(output)],
                ROOT / "maps-flexible-kanban-service",
            )
            for line in output.read_text().splitlines():
                match = re.match(
                    r"\s*([\w.-]+):([\w.-]+):(jar|maven-plugin):([\w.+-]+)(?::(?:compile|runtime|provided))?",
                    re.sub(r"\x1b\[[0-9;]*m", "", line),
                )
                if match:
                    add(match[1] + ":" + match[2], match[4], scope)
        # Execute the documented build and audit tool, then scan the loaded realms.
        log = execute(
            ["sh", "mvnw", "-B", "-X", "clean", "test", "package", "dependency:list"],
            ROOT / "maps-flexible-kanban-service",
        )
        realms = maven_plugin_realms(log)
        declared = validate_declared_plugins(
            (ROOT / "maps-flexible-kanban-service/pom.xml").read_text(), realms
        )
        output = directory / "resolved-plugins.txt"
        execute(
            [
                "sh",
                "mvnw",
                "-B",
                "dependency:resolve-plugins",
                "-DincludeArtifactIds=" + ",".join(sorted(name.split(":")[1] for name in realms)),
                "-DoutputFile=" + str(output),
            ],
            ROOT / "maps-flexible-kanban-service",
        )
        resolved = resolved_plugin_artifacts(output.read_text(), realms, declared)
        for plugin, artifacts in resolved.items():
            for name, version in artifacts:
                add(name, version, "Maven resolved plugin: " + plugin)
        for realm in realms.values():
            for name, version in realm["artifacts"]:
                add(name, version, "Maven build")
        inventory = {
            "declared_plugins": sorted(declared),
            "plugins": {
                name: {
                    "version": realm["version"],
                    "loaded": sorted(realm["artifacts"]),
                    "resolved": sorted(resolved[name]),
                    "verified_overrides": declared.get(name, []),
                }
                for name, realm in sorted(realms.items())
            },
        }
        output = directory / "gradle.json"
        execute(
            [
                "sh",
                "gradlew",
                "-I",
                str(ROOT / "scripts/audit-build.gradle"),
                "testDebugUnitTest",
                "assembleDebug",
                "auditBuildDependencies",
                "-PauditOutput=" + str(output),
                "--no-daemon",
            ],
            ROOT / "maps-flexible-kanban-android",
        )
        for item in json.loads(output.read_text()):
            add(item["name"], item["version"], item["scope"])
    packages = list(coordinates)
    hits = []
    for start in range(0, len(packages), 100):
        batch = packages[start : start + 100]
        response = api(
            "querybatch",
            {
                "queries": [
                    {"package": {"ecosystem": "Maven", "name": name}, "version": version}
                    for name, version in batch
                ]
            },
        )
        for key, item in zip(batch, response["results"], strict=True):
            if item.get("vulns"):
                hits.append(
                    {
                        "name": key[0],
                        "version": key[1],
                        "scopes": sorted(coordinates[key]),
                        "ids": [v["id"] for v in item["vulns"]],
                    }
                )
    ids = sorted({identifier for hit in hits for identifier in hit["ids"]})
    with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
        details = dict(pool.map(lambda identifier: (identifier, api("vulns/" + identifier)), ids))
    return {
        "packages_checked": len(packages),
        "findings": hits,
        "advisories": details,
        "maven_inventory": inventory,
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--npm-only", action="store_true")
    parser.add_argument(
        "--fail-on-high",
        action="store_true",
        help="Fail on any high/critical finding in the complete resolved inventory",
    )
    parser.add_argument(
        "--fail-on-active-high",
        action="store_true",
        help="Compatibility alias for --fail-on-high",
    )
    parser.add_argument("--output", type=Path, default=ROOT / "artifacts/dependency-audit.json")
    args = parser.parse_args()
    result = {"npm": audit_npm()}
    if not args.npm_only:
        result["jvm"] = audit_jvm()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n")
    high = high_findings(result)
    print("Audit saved:", args.output, "high/critical records:", high)
    print(
        "Strict resolved-inventory high/critical records:",
        high_findings(result, include_available=True),
    )
    if (args.fail_on_high and high_findings(result, include_available=True)) or (
        args.fail_on_active_high and high
    ):
        raise SystemExit(1)


if __name__ == "__main__":
    main()
