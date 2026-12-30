set positional-arguments

_default:
    @just --list

# Build the Android debug APK.
build:
    ./android/gradlew -p android --offline --no-daemon --max-workers=3 ${ZP_GRADLE_REFRESH:+--rerun-tasks} :app:assembleDebug

# Build, lint, and check the app and host tools.
check:
    ./android/gradlew -p android --offline --no-daemon --max-workers=3 :app:assembleDebug :app:lintDebug
    sh tests/check.sh
    sh tests/bridge_check.sh
    python3 tests/launch_agent_test.py

# Build and lint the standalone motion preview.
motion-preview:
    ./android/gradlew -p android/motion :motion-preview:assembleDebug :motion-preview:lintDebug

# Build and lint the standalone theme preview.
theme-preview:
    ./android/gradlew -p android/theme :theme-preview:assembleDebug :theme-preview:lintDebug

# Install the built APK on the USB Ace 5, optionally specifying its ADB serial.
reinstall serial="":
    ./bin/power-voice reinstall "${1-}"

# Build and reinstall on the Ace 5 with an in-place update.
redeploy serial="": build (reinstall serial)

# Commit the supplied paths using the repository's usual hooks and identity.
commit message +paths:
    #!/bin/sh
    set -eu
    message=$1
    shift
    for path do
        case "$path" in
            ''|.|./|..|../|/*|:*) printf 'Pass explicit repository-relative paths.\n' >&2; exit 2 ;;
        esac
    done
    git --literal-pathspecs add -- "$@"
    git --literal-pathspecs diff --cached --check -- "$@"
    git --literal-pathspecs commit --only -m "$message" -- "$@"
    git status --short --branch

# Push the checked-out main branch to origin and verify the remote commit.
push:
    #!/bin/sh
    set -eu
    if [ "$(git branch --show-current)" != main ]; then
        printf 'Switch to main before running this recipe.\n' >&2
        exit 1
    fi
    commit=$(git rev-parse HEAD)
    git push --porcelain origin "${commit}:refs/heads/main"
    remote=$(git ls-remote --exit-code origin refs/heads/main | cut -f1)
    if [ "$remote" != "$commit" ]; then
        printf 'origin/main readback differs from %s.\n' "$commit" >&2
        exit 1
    fi
    printf 'origin/main %s\n' "$commit"

# Z-Platform manages launchd and the per-project staging directory.
zp_root := env("ZP_ROOT", "../Z-Platform")

dev:
    zp status powervoice-rearm

test:
    python3 -B "{{zp_root}}/recipe.py" test bin/power-voice host/launch_agent.py tests/launch_agent_test.py

lint:
    python3 -B "{{zp_root}}/recipe.py" python host/launch_agent.py
    bash -n tests/check.sh

install:
    cmp host/launch_agent.py "$HOME/Library/Application Support/PowerVoice/runner/host/launch_agent.py"
    test -s android/app/build/outputs/apk/debug/app-debug.apk
    python3 -B "{{zp_root}}/recipe.py" install

clean:
    python3 -B "{{zp_root}}/recipe.py" clean

# The test recipe runs this target in a disposable checkout.
_zp-test:
    test -n "$ZP_TEST_HOME" && test "$HOME" = "$ZP_TEST_HOME"
    python3 -B tests/launch_agent_test.py
