#!/bin/bash
# Compile and run. Needs a JDK (Java 17+), not just a JRE.
set -e
cd "$(dirname "$0")"
if ! command -v javac >/dev/null 2>&1; then
  echo "ERROR: 'javac' not found. Install a JDK (Java 17 or newer), e.g. https://adoptium.net"; exit 1
fi
mkdir -p out
javac -encoding UTF-8 -d out src/*.java
echo "Compiled OK. Starting server..."
java -cp out Main
