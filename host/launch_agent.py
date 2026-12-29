# SPDX-License-Identifier: GPL-3.0-only
"""Manage a per-user PowerVoice check with macOS launchd."""

import argparse
from contextlib import contextmanager
from datetime import datetime, timezone
import fcntl
import json
import os
from pathlib import Path
import plistlib
import re
import subprocess
import sys
import tempfile


LABEL = "org.powervoice.rearm"
PROBE_INTERVAL = 120
HEALTH_INTERVAL = 900
ADB_TIMEOUT = 8
SUCCESS = {"running", "rearmed", "disabled"}
HOME = Path.home()
DATA = HOME / "Library/Application Support/PowerVoice"
PLIST = HOME / "Library/LaunchAgents" / f"{LABEL}.plist"
DOMAIN = f"gui/{os.getuid()}"
SERVICE = f"{DOMAIN}/{LABEL}"
RUNNER = DATA / "runner"
WORKER = Path("host/launch_agent.py")
CLI = Path("bin/power-voice")
CONFIG = DATA / "agent.json"
RECEIPT = DATA / "last-check.json"
MANUAL_RECEIPT = DATA / "last-manual-check.json"


def run(args, timeout=ADB_TIMEOUT, env=None):
    return subprocess.run(args, capture_output=True, text=True, timeout=timeout,
                          env=env, check=False)


def launchctl(*args):
    result = run(["/bin/launchctl", *args])
    if result.returncode:
        raise RuntimeError(result.stderr.strip() or f"launchctl {args[0]} failed.")
    return result.stdout


def job_state():
    result = run(["/bin/launchctl", "print", SERVICE])
    if result.returncode == 113:
        return {"loaded": False, "running": False, "lastExitCode": None}
    if result.returncode:
        raise RuntimeError(result.stderr.strip() or "Cannot inspect launchd.")
    path = re.search(r"^\s*path = (.+)$", result.stdout, re.MULTILINE)
    if not path or Path(path[1]) != PLIST:
        raise RuntimeError(f"An unrelated LaunchAgent uses {LABEL}.")
    state = re.search(r"^\s*state = (.+)$", result.stdout, re.MULTILINE)
    exit_code = re.search(r"^\s*last exit code = (-?\d+)$", result.stdout, re.MULTILINE)
    return {
        "loaded": True,
        "running": bool(state and state[1] == "running"),
        "lastExitCode": int(exit_code[1]) if exit_code else None,
    }


def atomic_write(path, contents, mode=0o600):
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as temporary:
        scratch = Path(temporary.name)
        try:
            temporary.write(contents)
            temporary.close()
            scratch.chmod(mode)
            scratch.replace(path)
        finally:
            scratch.unlink(missing_ok=True)


def json_bytes(value):
    return (json.dumps(value, indent=2) + "\n").encode()


def read_json(path):
    try:
        return json.loads(path.read_bytes())
    except FileNotFoundError:
        return None


@contextmanager
def locked(name):
    DATA.mkdir(mode=0o700, parents=True, exist_ok=True)
    with (DATA / name).open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        yield


def installed_plist():
    try:
        definition = plistlib.loads(PLIST.read_bytes())
    except FileNotFoundError:
        return None
    arguments = definition.get("ProgramArguments", [])
    if definition.get("Label") != LABEL or arguments[1:] != [str(RUNNER / WORKER), "_tick"]:
        raise RuntimeError(f"Refusing to replace an unrelated plist at {PLIST}.")
    return definition


def install(serial):
    if not serial or serial.startswith("-") or any(char.isspace() for char in serial):
        raise ValueError("Enter one device serial from adb devices.")
    sdk = Path(os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME")
               or HOME / "Library/Android/sdk").expanduser().resolve()
    if not os.access(sdk / "platform-tools/adb", os.X_OK):
        raise RuntimeError("Android platform-tools not found. Set ANDROID_SDK_ROOT.")

    source = Path(__file__).resolve().parent.parent
    python = Path(sys.executable).absolute()
    definition = {
        "Label": LABEL,
        "ProgramArguments": [str(python), str(RUNNER / WORKER), "_tick"],
        "EnvironmentVariables": {"HOME": str(HOME)},
        "RunAtLoad": True,
        "StartInterval": PROBE_INTERVAL,
        "ProcessType": "Background",
    }
    files = {
        RUNNER / WORKER: ((source / WORKER).read_bytes(), 0o600),
        RUNNER / CLI: ((source / CLI).read_bytes(), 0o700),
        CONFIG: (json_bytes({"serial": serial, "sdk": str(sdk),
                             "configuredAt": timestamp()}), 0o600),
        PLIST: (plistlib.dumps(definition), 0o600),
    }
    with locked("manage.lock"):
        installed_plist()
        loaded = job_state()["loaded"]
        previous = {
            path: (path.read_bytes(), mode) if path.exists() else (None, mode)
            for path, (_, mode) in files.items()
        }
        if loaded:
            launchctl("bootout", SERVICE)
        try:
            for path, (contents, mode) in files.items():
                path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
                atomic_write(path, contents, mode)
            launchctl("bootstrap", DOMAIN, str(PLIST))
        except (OSError, RuntimeError, subprocess.TimeoutExpired):
            if job_state()["loaded"]:
                launchctl("bootout", SERVICE)
            for path, (contents, mode) in previous.items():
                if contents is None:
                    path.unlink(missing_ok=True)
                else:
                    atomic_write(path, contents, mode)
            if loaded:
                launchctl("bootstrap", DOMAIN, str(PLIST))
            raise


def remove():
    with locked("manage.lock"):
        installed_plist()
        if job_state()["loaded"]:
            launchctl("bootout", SERVICE)
        PLIST.unlink(missing_ok=True)


def device_command(config, operation):
    env = dict(os.environ, ANDROID_SDK_ROOT=config["sdk"])
    try:
        adb = Path(config["sdk"]) / "platform-tools/adb"
        if not os.access(adb, os.X_OK):
            return {"state": "adb_missing"}
        if operation == "status":
            connection = run([adb, "-s", config["serial"], "get-state"], env=env)
            if connection.returncode or connection.stdout.strip() != "device":
                return {"state": "device_unavailable"}
        result = run([RUNNER / CLI, "--serial", config["serial"], operation], env=env,
                     timeout=20 if operation == "app-recover" else ADB_TIMEOUT)
        if result.returncode:
            if "Expected OnePlus Ace 5" in result.stderr:
                return {"state": "unsupported_device"}
            return {"state": f"{operation}_failed"}
        phone = json.loads(result.stdout)
        if operation == "app-recover":
            if phone.get("appBridge") in ("running", "skipped"):
                return {"state": phone["appBridge"]}
            return {"state": "bridge_failed"}
        if isinstance(phone, dict) and isinstance(phone.get("state"), str):
            return phone
    except subprocess.TimeoutExpired:
        return {"state": f"{operation}_timed_out"}
    except (OSError, ValueError):
        pass
    return {"state": f"{operation}_failed"}


def timestamp():
    return datetime.now(timezone.utc).isoformat()


def transport(config):
    """Query the local ADB server only. Never connect or wake a phone."""
    adb = Path(config["sdk"]) / "platform-tools/adb"
    result = run([adb, "devices", "-l"])
    if result.returncode:
        raise RuntimeError("Cannot read the ADB device list.")
    for line in result.stdout.splitlines():
        fields = line.split()
        if fields[:2] == [config["serial"], "device"]:
            return next((x[13:] for x in fields[2:] if x.startswith("transport_id:")), "connected")
    return None


def check_phone(receipt_path):
    started = timestamp()
    config = read_json(CONFIG)
    if config is None:
        raise RuntimeError("Install the LaunchAgent first.")

    connection = None
    if receipt_path == RECEIPT:
        connection = transport(config)
        previous = receipt_for(RECEIPT, config)
        if previous and previous.get("transport") == connection:
            if connection is None and previous["outcome"] == "device_unavailable":
                return previous
            age = (datetime.now(timezone.utc) - datetime.fromisoformat(previous["checkedAt"])).total_seconds()
            if previous["outcome"] in SUCCESS | {"failed", "not_installed"} and 0 <= age < HEALTH_INTERVAL:
                return previous
    if receipt_path == RECEIPT and connection is None:
        phone = {"state": "device_unavailable"}
    else:
        phone = device_command(config, "status")
    outcome = phone["state"]
    if phone.get("desired") == "disabled":
        outcome = "disabled"
    elif outcome == "stopped" and phone.get("desired") == "enabled":
        # The phone rechecks the enabled flag under its own control lock.
        phone = device_command(config, "rearm")
        outcome = phone["state"]
        if phone.get("desired") == "disabled":
            outcome = "disabled"
        elif outcome == "running":
            outcome = "rearmed"

    if phone["state"] == "running" and phone.get("desired") == "enabled":
        bridge = device_command(config, "app-recover")["state"]
        phone["appBridge"] = bridge
        if bridge not in ("running", "skipped"):
            outcome = "bridge_unavailable"

    # Keep target identifiers in the local config, outside the reported receipt.
    receipt = {
        "transport": connection,
        "startedAt": started,
        "checkedAt": timestamp(),
        "configuredAt": config["configuredAt"],
        "outcome": outcome,
        "phone": phone,
    }
    atomic_write(receipt_path, json_bytes(receipt))
    return receipt


def receipt_for(path, config):
    receipt = read_json(path)
    if receipt and config and receipt.get("configuredAt") == config.get("configuredAt"):
        return receipt
    return None


def status(live=False):
    definition = installed_plist()
    config = read_json(CONFIG)
    result = {
        "schemaVersion": 1,
        "label": LABEL,
        "installed": definition is not None,
        **job_state(),
        "scheduleHoursLocal": [slot["Hour"] for slot in definition.get("StartCalendarInterval", [])]
        if definition else [],
        "probeSeconds": definition.get("StartInterval") if definition else None,
        "healthSeconds": HEALTH_INTERVAL if definition and definition.get("StartInterval") else None,
        "lastCheck": receipt_for(RECEIPT, config),
        "lastManualCheck": receipt_for(MANUAL_RECEIPT, config),
    }
    if live:
        result["phoneNow"] = device_command(config, "status") if config else None
    return result


def start_check():
    with locked("manage.lock"):
        definition = installed_plist()
        if not definition or not job_state()["loaded"]:
            raise RuntimeError("Install the LaunchAgent first.")
        python, worker, _ = definition["ProgramArguments"]
        result = run([python, worker, "_check"], timeout=6 * ADB_TIMEOUT + 3)
        print(result.stdout, end="")
        print(result.stderr, end="", file=sys.stderr)
        return result.returncode


def main():
    parser = argparse.ArgumentParser(prog="power-voice agent")
    commands = parser.add_subparsers(dest="command", required=True)
    setup = commands.add_parser("install", help="Install or update the macOS LaunchAgent")
    setup.add_argument("--serial", required=True)
    inspect = commands.add_parser("status", help="Print LaunchAgent and last check JSON")
    inspect.add_argument("--live", action="store_true", help="Also query the phone over ADB")
    commands.add_parser("check", help="Run the installed check and print its receipt")
    commands.add_parser("remove", help="Remove the LaunchAgent and keep the last receipt")
    if len(sys.argv) == 2 and sys.argv[1] in {"_tick", "_check"}:
        manual = sys.argv[1] == "_check"
        with locked("check.lock"):
            receipt = check_phone(MANUAL_RECEIPT if manual else RECEIPT)
        if manual:
            print(json.dumps(receipt))
        # Unplugged is the normal idle state for a scheduled check.
        if not manual and receipt["outcome"] == "device_unavailable":
            return 0
        return int(receipt["outcome"] not in SUCCESS)

    args = parser.parse_args()
    if sys.platform != "darwin":
        parser.error("LaunchAgent management requires macOS.")
    if args.command == "install":
        install(args.serial)
    elif args.command == "check":
        return start_check()
    elif args.command == "remove":
        remove()
    print(json.dumps(status(getattr(args, "live", False))))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, RuntimeError, ValueError, subprocess.TimeoutExpired) as error:
        print(f"PowerVoice: {error}", file=sys.stderr)
        sys.exit(1)
