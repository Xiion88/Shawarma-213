#!/bin/bash
# Lancement (Linux/macOS). Heap plafonne a 512 Mo (PC 4 Go RAM).
set -e
cd "$(dirname "$0")"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
FX="${JAVAFX_HOME:-../tools/javafx-sdk-17.0.13}"
exec "$JAVA" -Xmx512m --module-path "$FX/lib" --add-modules javafx.controls \
  -cp classes:lib/sqlite-jdbc.jar dz.shawarma.caisse.Launcher "$@"
