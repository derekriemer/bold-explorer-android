# Alpha runner

An unattended run that picks one `alpha` issue, opens a pull request, and puts the build on the
phone without risking the phone's data. It is designed for a Linux machine with `adb` access to the
phone. Nothing here merges anything.

## Pieces

- `tools/alpha-install.sh` (`make alpha-install`) backs up the phone database, prunes old backups,
  builds and installs the alpha channel.
- `tools/db.sh prune` keeps the newest N backups of one flavor.
- `tools/alpha-runner/PROMPT.md` is the prompt the scheduled run is given.

## The alpha channel

A phone holds one install per app id, and a debug build and a beta of the same id cannot coexist
(different signing keys). The `google` and `foss` flavors have different ids, so by default the
alpha channel is the **foss debug build** (`com.boldexplorer.foss`) and the stable build is the
google flavor. Set `ALPHA_APP=google` to use the other.

The two installs keep separate databases. `tools/db.sh restore <backup> --force --app <flavor>`
can move a database across flavors; it announces when it does.

## Backups

`tools/alpha-install.sh` runs `tools/db.sh backup` first, and **refuses to install if the backup
fails**, because `run-as` only reaches debuggable builds. A beta or release build on the phone
cannot be backed up this way; export GPX from the app first.

Backups default to `~/bold-explorer-backups` (override with `BOLD_EXPLORER_BACKUP_DIR`). They hold
real locations. Keep them out of this repository; if you version them, use a separate private
repository or storage. `ALPHA_BACKUPS_KEEP` (default 4) controls pruning.

If an install fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, do not uninstall: that deletes the
app's data. Restore from the backup or export GPX first.

## Exit codes of `tools/alpha-install.sh`

0 installed. 2 a tool is missing. 3 no phone over adb (nothing changed). 4 the existing install
could not be backed up (nothing changed). 5 build or install failed. 6 another run holds the lock.

## Setting it up on a Linux machine

1. `bash setup.sh` for JDK 17 and the Android SDK; clone the repository.
2. Make the phone reachable: `export PHONE_IP=... PHONE_PORT=...` (see `make adb-connect`).
3. Install and sign in to Claude Code and `gh` on the machine. Sign in with the subscription if the
   goal is to use its allowance; an API key is billed separately. Check `claude --help` for how to
   run non-interactively and how to pre-approve tools for an unattended run.
4. Run one pass by hand first: `tools/alpha-install.sh`, then the prompt in `PROMPT.md`.
5. Schedule it. A systemd timer handles time zones well; for Mountain time, three runs a day:

   ```
   # ~/.config/systemd/user/bold-explorer-alpha.timer
   [Timer]
   OnCalendar=*-*-* 07,14,21:13:00 America/Denver
   Persistent=false
   [Install]
   WantedBy=timers.target
   ```

   The matching service starts the non-interactive Claude run with the prompt from `PROMPT.md`.
   A cron line also works if your cron supports `CRON_TZ`.

## Usage gate

The prompt asks the run to read its own rate-limit information and to do nothing unless there is
headroom. Whether a session on your machine can read it is untested; if not, the run stops. A fixed
schedule and one issue per run are the fallback limits.
