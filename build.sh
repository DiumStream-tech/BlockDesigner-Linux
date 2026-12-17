#!/usr/bin/env bash
# Build BlockDesigner for Linux. The self-updater is intentionally not part of this script.
set -Eeuo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

APP_NAME="BlockDesigner"
REQUIRED_JAVA_MAJOR=26
TASK="${1:-portable}"

info()  { printf '\033[1;34m[INFO]\033[0m %s\n' "$*"; }
ok()    { printf '\033[1;32m[ OK ]\033[0m %s\n' "$*"; }
warn()  { printf '\033[1;33m[WARN]\033[0m %s\n' "$*" >&2; }
error() { printf '\033[1;31m[ERROR]\033[0m %s\n' "$*" >&2; }

usage() {
    cat <<USAGE
${APP_NAME} Linux build helper

Usage: ./build.sh [target]

Targets:
  portable   Build dist/${APP_NAME}-<version>-linux-<arch>.tar.gz (default)
  appimage   Build dist/${APP_NAME}/ self-contained application directory
  deb        Build a Debian/Ubuntu .deb package (requires dpkg-deb)
  test       Run the Gradle test suite
  all        Run tests and build portable + .deb packages
  clean      Remove Gradle build output and dist/
  help       Show this help

Requirements:
  - Linux x86_64 or ARM64
  - JDK ${REQUIRED_JAVA_MAJOR} (JAVA_HOME recommended)
  - Internet access on first run to download the Gradle distribution/dependencies

Examples:
  ./build.sh
  ./build.sh appimage
  ./build.sh deb
  ./build.sh all
USAGE
}

check_linux() {
    if [[ "$(uname -s)" != "Linux" ]]; then
        error "This script builds Linux packages and must run on Linux."
        exit 1
    fi

    case "$(uname -m)" in
        x86_64|aarch64|arm64) ;;
        *) error "Unsupported architecture: $(uname -m). Supported: x86_64 and ARM64."; exit 1 ;;
    esac
}

check_java() {
    if ! command -v java >/dev/null 2>&1; then
        error "Java was not found. Install JDK ${REQUIRED_JAVA_MAJOR} and set JAVA_HOME/PATH."
        exit 1
    fi

    local java_version java_major
    java_version="$(java -version 2>&1 | awk -F '"' '/version/ { print $2; exit }')"
    java_major="${java_version%%.*}"
    if [[ "$java_major" == "1" ]]; then
        java_major="$(printf '%s' "$java_version" | cut -d. -f2)"
    fi

    if [[ "$java_major" != "$REQUIRED_JAVA_MAJOR" ]]; then
        error "JDK ${REQUIRED_JAVA_MAJOR} is required; found Java ${java_version:-unknown}."
        error "Select JDK ${REQUIRED_JAVA_MAJOR}, for example: export JAVA_HOME=/path/to/jdk-26"
        exit 1
    fi
    ok "Using Java ${java_version} ($(command -v java))"
}

check_system_tools() {
    if [[ ! -x "$ROOT_DIR/gradlew" ]]; then
        if [[ -f "$ROOT_DIR/gradlew" ]]; then
            chmod +x "$ROOT_DIR/gradlew"
            info "Made Gradle wrapper executable."
        else
            error "Gradle wrapper not found: $ROOT_DIR/gradlew"
            exit 1
        fi
    fi

    if [[ "$TASK" == "deb" || "$TASK" == "all" ]] && ! command -v dpkg-deb >/dev/null 2>&1; then
        error "dpkg-deb is required for Debian packages. Install it with your distribution's package manager."
        exit 1
    fi
}

run_gradle() {
    info "Running: ./gradlew $*"
    ./gradlew --no-daemon --console=plain "$@"
}

print_output() {
    printf '\n'
    ok "Build command completed. Output directory: $ROOT_DIR/dist"
    if [[ -d "$ROOT_DIR/dist" ]]; then
        find "$ROOT_DIR/dist" -maxdepth 2 -type f -printf '  %P\n' 2>/dev/null | sort || true
    fi
}

case "$TASK" in
    help|-h|--help)
        usage
        exit 0
        ;;
    clean)
        info "Removing Gradle build output and dist/"
        rm -rf "$ROOT_DIR/build" "$ROOT_DIR/app/build" "$ROOT_DIR/core/build" \
            "$ROOT_DIR/assets/build" "$ROOT_DIR/render/build" "$ROOT_DIR/worldgen/build" \
            "$ROOT_DIR/plugin-api/build" "$ROOT_DIR/dist"
        ok "Clean complete."
        exit 0
        ;;
    portable|appimage|deb|test|all) ;;
    *)
        error "Unknown target: $TASK"
        usage
        exit 2
        ;;
esac

check_linux
check_java
check_system_tools

# jpackage requires a full JDK, not a stripped-down Java runtime.
if [[ "$TASK" != "test" ]] && ! command -v jpackage >/dev/null 2>&1; then
    warn "jpackage was not found on PATH. Gradle will use the JDK 26 toolchain it detects."
fi

case "$TASK" in
    test)
        run_gradle test
        ;;
    appimage)
        run_gradle :app:linuxAppImage
        ;;
    portable)
        run_gradle :app:linuxPortable
        ;;
    deb)
        run_gradle :app:linuxDeb
        ;;
    all)
        run_gradle test
        run_gradle :app:linuxPortable
        run_gradle :app:linuxDeb
        ;;
esac

print_output
