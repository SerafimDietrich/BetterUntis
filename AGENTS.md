# AGENTS.md

## Workflow and commits

- Split work into **one commit per logical item or fix**. Never batch unrelated changes into one commit.
- Commit subjects are short, imperative one-liners matching project history (e.g. "Add daily messages notification", "Fix typos"). No long commit bodies.
- Stage only the files changed for the task, by explicit path. Never `git add -A` or `git add .`.
- Commit and push to the current task branch after each logical unit. The user explicitly authorized pushing and tests via CI-built APKs, so push frequently.
- No version bumps, changelog edits, or unrelated refactoring unless explicitly requested.
- Check `git status` before editing to avoid touching unrelated work.

## Code quality

- Minimal comments. Only KDocs documenting non-obvious constraints; code should explain itself.
- Follow existing code style (tabs, naming, structure). Make the smallest correct change.
- Use imports instead of inline fully-qualified names.
- Centralize hardcoded values as constants: no magic strings, colors, or request codes repeated in multiple places.
- Remove dead code (unused fields, methods, parameters) when encountered.
- Terminology: favorite timetables are called **bookmarks** (proto field `bookmarks`). Never use "favorite" in new code.
- When using protobuf-generated accessors, verify the exact generated names against `app/src/main/proto/settings.proto` (repeated fields generate plural forms like `removeCalendarSyncBookmarks(Int)`).
- Verify Android/framework API behavior against AOSP sources or official documentation instead of assuming. In particular, SQL selection arguments must match the selection placeholders in order.
- Android string resources trim leading/trailing whitespace; wrap values in quotes to preserve significant spaces (e.g. `"[Cancelled] "`).

## Building and CI monitoring

- The sandbox has no JDK/Android SDK: **GitHub Actions CI is the only compile check**. Never claim code compiles without a green CI run.
- After every push, monitor the runs for the pushed commit:

  ```bash
  gh api repos/SerafimDietrich/BetterUntis/actions/runs --jq '.workflow_runs[:2][] | "\(.name) \(.head_sha[0:7]) \(.status) \(.conclusion)"'
  ```

- Workflows: **Build APK** (Gms + Foss debug matrix) and **Build App**. Each takes roughly 4–5 minutes. Poll until both show `completed`.
- On failure, fetch the log with the explicit repository (without `--repo`, `gh` may resolve the wrong repository):

  ```bash
  gh run view <run-id> --repo SerafimDietrich/BetterUntis --log
  ```

- Report the CI result to the user after every push.

## Debugging together with the user

- The user installs CI-built debug APKs and pastes logcat or crash logs. Analyze the exact exception first and fix the demonstrated root cause, not a guessed symptom.
- Large log uploads are saved under `/tmp/agent-files/...`; extract relevant lines with `jq`/`grep` instead of reading whole files into context.
- After a fix: commit, push, watch CI, then ask the user to install the new APK and retest.

## CalendarContract (calendar sync) gotchas

- All provider calls must go through the sync adapter's `ContentProviderClient` **and** use `asSyncAdapter()` URIs (`CALLER_IS_SYNCADAPTER=true` plus `ACCOUNT_NAME`/`ACCOUNT_TYPE` query parameters). Otherwise writes fail with "Only sync adapters may write to account_name".
- Never write provider-only columns (e.g. `Events.CALENDAR_ACCESS_LEVEL` fails with "Only the provider may write to ..."). The read-only access level belongs on the Calendars table.
- All-day events must be stored at **UTC midnight** with `EVENT_TIMEZONE=UTC`; local midnight shifts them by a day in positive timezones.
- Sync adapter threads can be interrupted by the system: catch `InterruptedException` around `runBlocking` in `onPerformSync`, otherwise the app process crashes.
- Bound network fetches inside syncs with a timeout so a stalled fetch cannot block the sync forever.
