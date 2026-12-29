#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
set -eu

root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
scratch=$(mktemp -d "${TMPDIR:-/tmp}/powervoice-bridge.XXXXXX")
cleanup() {
    find "$scratch" -type f -name '*.class' -exec unlink {} \;
    find "$scratch" -depth -type d -exec rmdir {} \;
}
trap cleanup EXIT

javac -d "$scratch" "$root/android/app/src/main/java/org/powervoice/android/control/BridgeProtocol.java" \
    "$root/tests/BridgeProtocolTest.java"
java -cp "$scratch" org.powervoice.android.control.BridgeProtocolTest

javac -d "$scratch" "$root/android/app/src/main/java/org/powervoice/android/ui/feedback/CueOrder.java" \
    "$root/tests/CueOrderTest.java"
java -ea -cp "$scratch" org.powervoice.android.ui.feedback.CueOrderTest
