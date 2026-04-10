#!/usr/bin/env python3
"""build.py – compile Java sources and package into a runnable JAR."""

import os
import sys
import glob
import shutil
import subprocess
import tempfile
from pathlib import Path

# SRC  = "src/main/java"
SRC  = "."
OUT  = "."
JAR  = "git-simple.jar"
MAIN = "git.Main"


def run(cmd: list[str], **kwargs) -> subprocess.CompletedProcess:
    """Run a command, exit on failure."""
    result = subprocess.run(cmd, **kwargs)
    if result.returncode != 0:
        sys.exit(result.returncode)
    return result


def find_java_files(src_dir: str) -> list[str]:
    """Recursively collect all .java files under src_dir."""
    return [
        str(p)
        for p in Path(src_dir).rglob("*.java")
    ]


def check_tool(name: str) -> None:
    """Abort with a helpful message if a required tool is missing."""
    if not shutil.which(name):
        sys.exit(f"error: '{name}' not found on PATH. "
                 f"Please install a JDK (Java Development Kit).")


def compile_sources(java_files: list[str], out_dir: str) -> None:
    print("Compiling...")
    Path(out_dir).mkdir(parents=True, exist_ok=True)
    run(["javac", "-encoding", "UTF-8", "-d", out_dir] + java_files)


def build_jar(out_dir: str, jar_path: str, main_class: str) -> None:
    print("Packaging...")
    # Write a temporary MANIFEST.MF
    with tempfile.NamedTemporaryFile(
        mode="w", suffix=".MF", delete=False
    ) as mf:
        mf.write(f"Main-Class: {main_class}\n")
        manifest_path = mf.name

    try:
        run(["jar", "cfm", jar_path, manifest_path, "-C", out_dir, "."])
    finally:
        os.unlink(manifest_path)


def print_usage(jar: str) -> None:
    print(f"""
Done! Run with:
  java -jar {jar} <command>

Example:
  mkdir myrepo && cd myrepo
  java -jar ../{jar} init
  echo 'hello' > README.md
  java -jar ../{jar} add README.md
  java -jar ../{jar} commit -m 'Initial commit'
  java -jar ../{jar} log
""")


def main() -> None:
    check_tool("javac")
    check_tool("jar")

    java_files = find_java_files(SRC)
    if not java_files:
        sys.exit(f"error: no .java files found under '{SRC}'")

    compile_sources(java_files, OUT)
    build_jar(OUT, JAR, MAIN)
    print_usage(JAR)


if __name__ == "__main__":
    main()