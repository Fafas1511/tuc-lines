#!/usr/bin/env bash
# Αυτόματοι έλεγχοι κανόνων πεδίου (χωρίς GUI/δίκτυο). Με --live: έλεγχοι πληρωμών στον mock server (χρειάζεται κλειδί).
set -e
cd "$(dirname "$0")"
./build.sh >/dev/null
J="${JAVA_HOME:+$JAVA_HOME/bin/}"
mkdir -p out-test
"${J}javac" -encoding UTF-8 -cp out:lib/tucmock-client.jar -d out-test $(find test -name '*.java')
if [ "$1" = "--live" ]; then
  "${J}java" -cp out:out-test:lib/tucmock-client.jar gr.tuc.tuclines.LiveGatewayTest
else
  "${J}java" -cp out:out-test:lib/tucmock-client.jar gr.tuc.tuclines.SelfTest
fi
