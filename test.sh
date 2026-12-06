#!/bin/sh
# Compiles the platform-independent core and runs its tests. Needs only a JDK 17+.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -encoding UTF-8 -Xlint:all -d "$out" core/src/com/terravox/core/*.java core/test/CoreTests.java
java -cp "$out" CoreTests
rm -rf "$out"
