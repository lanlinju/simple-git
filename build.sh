#!/usr/bin/env bash
# build.sh – compile and create a runnable jar
set -e

SRC=src/main/java
OUT=out
JAR=git-simple.jar
MAIN=git.Main

echo "Compiling..."
mkdir -p "$OUT"
find "$SRC" -name "*.java" | xargs javac -d "$OUT"

echo "Packaging..."
# write manifest
echo "Main-Class: $MAIN" > /tmp/MANIFEST.MF
jar cfm "$JAR" /tmp/MANIFEST.MF -C "$OUT" .

echo ""
echo "Done! Run with:"
echo "  java -jar $JAR <command>"
echo ""
echo "Example:"
echo "  mkdir myrepo && cd myrepo"
echo "  java -jar ../$JAR init"
echo "  echo 'hello' > README.md"
echo "  java -jar ../$JAR add README.md"
echo "  java -jar ../$JAR commit -m 'Initial commit'"
echo "  java -jar ../$JAR log"
