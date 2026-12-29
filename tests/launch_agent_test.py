# SPDX-License-Identifier: GPL-3.0-only

import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest


ROOT = Path(__file__).resolve().parent.parent
FAKE_ADB = """#!/bin/sh
if [ "$1" = devices ]; then
    if [ "$FIXTURE_STATE" != offline ]; then
        printf 'fixture device transport_id:%s\\n' "$FIXTURE_TRANSPORT"
    fi
    exit 0
fi
case "$3 ${4-}" in
    "get-state ")
        [ "$FIXTURE_STATE" != offline ] && printf 'device\\n'
        ;;
    "shell getprop")
        printf 'PKG110\\n'
        ;;
    "shell "*)
        case "$4" in
            *"bridge.sh recover "*)
                [ "$FIXTURE_STATE" != bridge_error ] || exit 1
                echo '{"appBridge":"running"}'
                exit 0
                ;;
            *" rearm "*)
                printf 'rearm\\n' >> "$HOME/adb-actions"
                case "$FIXTURE_STATE" in
                    racing_stop) state=stopped; desired=disabled ;;
                    *) state=running; desired=enabled ;;
                esac
                ;;
            *)
                state=$FIXTURE_STATE
                desired=enabled
                case "$FIXTURE_STATE" in
                    disabled) state=stopped; desired=disabled ;;
                    racing_stop) state=stopped ;;
                    bridge_error) state=running ;;
                esac
                ;;
        esac
        printf '{"state":"%s","desired":"%s"}\\n' "$state" "$desired"
        ;;
    *) exit 1 ;;
esac
"""


class ScheduledRecoveryTest(unittest.TestCase):
    def test_phone_outcomes_and_rearm(self):
        with tempfile.TemporaryDirectory() as scratch:
            home = Path(scratch)
            data = home / "Library/Application Support/PowerVoice"
            cli = data / "runner/bin/power-voice"
            cli.parent.mkdir(parents=True)
            shutil.copy2(ROOT / "bin/power-voice", cli)
            adb = home / "platform-tools/adb"
            adb.parent.mkdir()
            adb.write_text(FAKE_ADB)
            adb.chmod(0o700)
            (data / "agent.json").write_text(json.dumps({
                "serial": "fixture", "sdk": scratch, "configuredAt": "fixture-config",
            }))
            actions = home / "adb-actions"

            for state, outcome, exit_code, rearm in (
                ("running", "running", 0, False),
                ("stopped", "rearmed", 0, True),
                ("disabled", "disabled", 0, False),
                ("racing_stop", "disabled", 0, True),
                ("failed", "failed", 1, False),
                ("bridge_error", "bridge_unavailable", 1, False),
                ("offline", "device_unavailable", 0, False),
            ):
                with self.subTest(state=state):
                    actions.unlink(missing_ok=True)
                    result = subprocess.run(
                        [sys.executable, ROOT / "host/launch_agent.py", "_tick"],
                        env=dict(os.environ, HOME=scratch, FIXTURE_STATE=state, FIXTURE_TRANSPORT=state),
                        text=True, capture_output=True, timeout=5,
                    )
                    self.assertEqual(result.returncode, exit_code, result.stderr)
                    receipt = json.loads((data / "last-check.json").read_text())
                    self.assertEqual(receipt["outcome"], outcome)
                    self.assertTrue(receipt["checkedAt"])
                    self.assertNotIn("serial", receipt)
                    self.assertEqual(actions.exists(), rearm)
                    if outcome in ("running", "rearmed"):
                        self.assertEqual(receipt["phone"]["appBridge"], "running")
                    if state == "running":
                        # A second tick on the same transport must not touch the phone.
                        subprocess.run(
                            [sys.executable, ROOT / "host/launch_agent.py", "_tick"],
                            env=dict(os.environ, HOME=scratch, FIXTURE_STATE="stopped", FIXTURE_TRANSPORT=state),
                            check=True, timeout=5,
                        )
                        self.assertFalse(actions.exists())
                        self.assertEqual(json.loads((data / "last-check.json").read_text()), receipt)
                        receipt["checkedAt"] = "2020-01-01T00:00:00+00:00"
                        (data / "last-check.json").write_text(json.dumps(receipt))
                        subprocess.run(
                            [sys.executable, ROOT / "host/launch_agent.py", "_tick"],
                            env=dict(os.environ, HOME=scratch, FIXTURE_STATE="stopped", FIXTURE_TRANSPORT=state),
                            check=True, timeout=5,
                        )
                        self.assertTrue(actions.exists())

            result = subprocess.run(
                [sys.executable, ROOT / "host/launch_agent.py", "_check"],
                env=dict(os.environ, HOME=scratch, FIXTURE_STATE="running"),
                text=True, capture_output=True, timeout=5, check=True,
            )
            manual = json.loads((data / "last-manual-check.json").read_text())
            scheduled = json.loads((data / "last-check.json").read_text())
            self.assertEqual(manual, json.loads(result.stdout))
            self.assertEqual(manual["outcome"], "running")
            self.assertEqual(scheduled["outcome"], "device_unavailable")


if __name__ == "__main__":
    unittest.main()
