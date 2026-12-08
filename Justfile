set positional-arguments

_default:
    @just --list

# Build the Android debug APK.
build:
    ./android/gradlew -p android :app:assembleDebug

# Build, lint, and check the app and host tools.
check:
    ./android/gradlew -p android :app:assembleDebug :app:lintDebug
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
