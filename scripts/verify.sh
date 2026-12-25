#!/usr/bin/env bash
# Execute the core regression suite without Maven or external dependencies.
set -euo pipefail
cd "$(dirname "$0")/.."
build="$(mktemp -d)"
trap 'rm -rf "$build"' EXIT
if command -v javac >/dev/null 2>&1; then
  compiler=(javac --release 21)
else
  compiler=(java -m jdk.compiler/com.sun.tools.javac.Main -source 21 -target 21)
fi
"${compiler[@]}" -Xlint:all -Werror -d "$build" \
  src/main/java/turing/*.java src/test/java/turing/RegressionSuite.java
java -cp "$build" turing.RegressionSuite
