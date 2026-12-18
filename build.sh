#!/usr/bin/env bash
# Μεταγλώττιση του TUC Lines. Χρειάζεται JDK 17+ (javac στο PATH ή JAVA_HOME).
set -e
cd "$(dirname "$0")"
if [ -z "$JAVA_HOME" ] && ! command -v java >/dev/null; then
  echo "Δεν βρέθηκε Java. Εγκαταστήστε JDK 17+ (π.χ. sudo apt install openjdk-21-jdk) ή ορίστε JAVA_HOME." >&2; exit 1
fi
JAVAC="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
rm -rf out && mkdir -p out
"$JAVAC" -encoding UTF-8 -cp lib/tucmock-client.jar -d out $(find src -name '*.java')
echo "OK: out/"
