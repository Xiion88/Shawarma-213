#!/bin/bash
# Compilation (Linux/macOS) : JDK 11 + OpenJFX 17, sans outil de build.
# Variables : JAVA_HOME (JDK 11), JAVAFX_HOME (SDK OpenJFX 17)
set -e
cd "$(dirname "$0")"
JAVAC="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
JAR="${JAVA_HOME:+$JAVA_HOME/bin/}jar"
FX="${JAVAFX_HOME:-../tools/javafx-sdk-17.0.13}"
mkdir -p classes dist
"$JAVAC" -encoding UTF-8 --module-path "$FX/lib" --add-modules javafx.controls \
  -cp lib/sqlite-jdbc.jar -d classes src/main/java/dz/shawarma/caisse/*.java
cp -r src/main/resources/* classes/
echo "Main-Class: dz.shawarma.caisse.Launcher" > /tmp/caisse-manifest.mf
"$JAR" cfm dist/caisse.jar /tmp/caisse-manifest.mf -C classes .
echo "OK : dist/caisse.jar"
