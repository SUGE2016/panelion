"""Check listed and changed Java files with pinned google-java-format, four-space AOSP style."""

import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import urllib.request

from format_scope import changed_sources

ROOT = Path(__file__).resolve().parents[1]
VERSION = "1.27.0"
SHA256 = "ed07239f3cb72e25bf2a0eae63e76831f9f11963bd19fc36a6f1d87016ac1763"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--fix", action="store_true")
    args = parser.parse_args()
    jar = Path(
        os.environ.get(
            "GOOGLE_JAVA_FORMAT_JAR", str(ROOT / ".cache" / f"google-java-format-{VERSION}.jar")
        )
    )
    if not jar.exists():
        jar.parent.mkdir(parents=True, exist_ok=True)
        url = f"https://repo.maven.apache.org/maven2/com/google/googlejavaformat/google-java-format/{VERSION}/google-java-format-{VERSION}-all-deps.jar"
        with urllib.request.urlopen(url, timeout=60) as response:
            data = response.read()
        if hashlib.sha256(data).hexdigest() != SHA256:
            raise RuntimeError("Formatter download checksum mismatch")
        jar.write_bytes(data)
    if hashlib.sha256(jar.read_bytes()).hexdigest() != SHA256:
        raise RuntimeError("Formatter checksum mismatch")
    files = [
        line
        for line in (ROOT / "scripts/java-format-files.txt").read_text().splitlines()
        if line and not line.startswith("#")
    ]
    files = sorted(
        set(files)
        | {p for p in changed_sources(base=os.getenv("FORMAT_BASE")) if p.endswith(".java")}
    )
    files = ["./" + name for name in files]
    java = (
        str(Path(os.environ["JAVA_HOME"]) / "bin/java") if os.environ.get("JAVA_HOME") else "java"
    )
    options = ["--replace"] if args.fix else ["--dry-run", "--set-exit-if-changed"]
    subprocess.run([java, "-jar", str(jar), "--aosp"] + options + files, cwd=ROOT, check=True)


if __name__ == "__main__":
    main()
