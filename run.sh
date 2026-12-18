#!/usr/bin/env bash
# Εκκίνηση του TUC Lines (μεταγλωττίζει αν χρειάζεται). Χρειάζεται JDK 17+.
set -e
cd "$(dirname "$0")"
if [ -z "$JAVA_HOME" ] && ! command -v java >/dev/null; then
  echo "Δεν βρέθηκε Java. Εγκαταστήστε JDK 17+ (π.χ. sudo apt install openjdk-21-jdk) ή ορίστε JAVA_HOME." >&2; exit 1
fi
if [ ! -f config/app.properties ]; then
  cp config/app.properties.example config/app.properties
  echo "Δημιουργήθηκε το config/app.properties – συμπληρώστε api.key=<κλειδί ομάδας> για πληρωμές, καιρό και πρακτορεία."
fi
[ -d out ] || ./build.sh
J="${JAVA_HOME:+$JAVA_HOME/bin/}"
exec "${J}java" -Dfile.encoding=UTF-8 -cp out:lib/tucmock-client.jar gr.tuc.tuclines.app.Main "$@"
