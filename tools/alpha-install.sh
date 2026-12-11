#!/usr/bin/env bash
# Build the alpha channel and put it on the phone, without ever risking the phone's data.
#
# The order is the point: the database holds trails that cannot always be re-walked, so a backup
# comes before anything that could replace the app, and a failed backup stops the install. Exit
# codes let an unattended caller tell "skipped, phone not there" from "something is wrong":
#
#   0  installed (or nothing needed doing)
#   2  a required tool is missing
#   3  no phone reachable over adb — nothing was changed
#   4  an install exists but its database could not be backed up — nothing was changed
#   5  the build or the install failed
#   6  another run holds the lock
#
# Settings (environment):
#   ALPHA_APP            google | foss        which install is the alpha channel (default foss)
#   ALPHA_BACKUPS_KEEP   number               backups kept per flavor (default 4)
#   ALPHA_SKIP_BACKUP    1                    install without a backup — loud and deliberate
#   PHONE_IP, PHONE_PORT                      wireless adb target, as for `make adb-connect`
#   ALPHA_GRADLE         command              default ./gradlew
#   ALPHA_LOCK           path                 lock file (default under /tmp)
#   BOLD_EXPLORER_BACKUP_DIR                  where tools/db.sh keeps backups
set -euo pipefail

cd "$(dirname "$0")/.."

APP="${ALPHA_APP:-foss}"
KEEP="${ALPHA_BACKUPS_KEEP:-4}"
GRADLE="${ALPHA_GRADLE:-./gradlew}"
LOCK="${ALPHA_LOCK:-/tmp/bold-explorer-alpha-install.lock}"

log() { echo "[alpha-install] $*"; }
fail() {
    local code="$1"
    shift
    echo "[alpha-install] $*" >&2
    exit "$code"
}

case "$APP" in
    google) APP_ID=com.boldexplorer;      TASK=":app:installGoogleDebug" ;;
    foss)   APP_ID=com.boldexplorer.foss; TASK=":app:installFossDebug" ;;
    *)      fail 2 "ALPHA_APP must be google or foss, got '$APP'" ;;
esac

command -v adb >/dev/null 2>&1 || fail 2 "adb is not installed or not on PATH"
command -v flock >/dev/null 2>&1 || fail 2 "flock is not installed (util-linux)"

# One run at a time: a second would race the first for the same phone and the same build outputs.
exec 9>"$LOCK"
flock -n 9 || fail 6 "another alpha-install run holds $LOCK"

# 1. The phone. Try the wireless target if one is configured, then require an answer.
if ! adb get-state >/dev/null 2>&1 && [ -n "${PHONE_IP:-}" ] && [ -n "${PHONE_PORT:-}" ]; then
    log "no device yet; connecting to $PHONE_IP:$PHONE_PORT"
    adb connect "$PHONE_IP:$PHONE_PORT" >/dev/null 2>&1 || true
fi
adb get-state >/dev/null 2>&1 || fail 3 "no phone reachable over adb. Nothing was changed. (Set PHONE_IP and PHONE_PORT, or run: make adb-connect)"

# 2. Back up before anything can replace the app.
if adb shell pm list packages "$APP_ID" 2>/dev/null | tr -d '\r' | grep -qx "package:$APP_ID"; then
    if [ "${ALPHA_SKIP_BACKUP:-0}" = 1 ]; then
        log "WARNING: ALPHA_SKIP_BACKUP=1 — installing over $APP_ID without a database backup"
    else
        log "backing up the $APP database from the phone"
        if ! tools/db.sh backup --app "$APP"; then
            fail 4 "could not back up $APP_ID, so the install was NOT done. Usually the installed build is not debuggable (a beta or release APK). Export your trails as GPX first, then decide."
        fi
        tools/db.sh prune --keep "$KEEP" --app "$APP"
    fi
else
    log "$APP_ID is not installed on the phone; first install, nothing to back up"
fi

# 3. Build and install. Never uninstall to get past a signature conflict: that deletes the data.
log "building and installing $TASK"
if ! $GRADLE "$TASK"; then
    fail 5 "build or install failed. If the message was INSTALL_FAILED_UPDATE_INCOMPATIBLE, the installed copy was signed differently; do NOT uninstall it, because that deletes its data. Export GPX or restore from the backup above first."
fi

# 4. Say what is on the phone now.
adb shell pm list packages "$APP_ID" 2>/dev/null | tr -d '\r' | grep -qx "package:$APP_ID" ||
    fail 5 "install reported success but $APP_ID is not on the phone"
log "installed: $(adb shell dumpsys package "$APP_ID" 2>/dev/null | tr -d '\r' | grep -m1 versionName | sed 's/^ *//')"
log "done"
