# Session restoration verification (2026-11-21)

## Implementation contract

Installed server inspected read-only over SSH; source `gateway/platforms/api_server.py`:

- Authenticated `GET /api/sessions?limit=50&offset=N` returns `{object:"list",data:[...],limit,offset,has_more}`. Default excludes children, archived and hidden rows; pinned rows can be backfilled beyond limit. UI shows title/source/ID and offers next page (offset + 50); page-local deduplication by ID. No title filter (some title lookup paths can resurrect archived sessions).
- `GET /api/sessions/{id}/messages?limit=500&offset=N&order=oldest` resolves compression tip and includes ancestors; returns `{object:"list",session_id,data,pagination:{limit,offset,order,returned}}`. Explicit oldest avoids default latest-500 truncation. Fetch until fewer than 500 rows; fail rather than silently truncate at 100000 rows. Server pagination is offset-based, not snapshot-isolated.
- Message projection exposes role/content/display_kind; only non-hidden user/assistant string content displayed. Tool/system/reasoning and non-string multimodal content are not rendered. This is text conversation restoration, not an attachment viewer.
- Existing `POST /api/sessions` envelope remains `{object:"hermes.session",session:{id:...}}`. New conversation is a local selection reset; only explicit Verstuur creates the next remote session. No delete/fork/approval/config mutation API added.

Only endpoint/session ID and existing voice preferences are saved locally; no transcript/answer/history cache. Existing Keystore-encrypted CredentialStore and disabled backup/data-transfer rules unchanged. Authenticated server history is authoritative; no offline restoration. Failed history fetch disables send until successful reload or explicit New conversation; no silent blank-history send.

One executor performs all network I/O. SessionState serializes list/history/run, prevents selection/settings changes while active, and fences callbacks by operation ticket; Activity destruction additionally suppresses UI and permanently closes client (including pagination/creation races). Stop/background suppress speech without claiming remote cancellation. Loading history never calls speech. Multiple assistant.completed turns followed by new deltas retain preceding assistant turns.

## Executed

New core behaviors were introduced after targeted RED runs (missing API/state methods or failing assertions), followed by GREEN. Protocol tests use synthetic text values in the inspected source envelopes, NOT captured production responses or invented live integration results.

`JAVA_HOME=$PWD/.toolchain/jdk ANDROID_HOME=$PWD/.toolchain/android-sdk GRADLE_USER_HOME=$PWD/.toolchain/gradle-home PATH=$PWD/.toolchain/jdk/bin:$PATH ./gradlew testDebugUnitTest assembleDebug lintDebug`

- 40 JVM tests, zero failures/errors/skips (32 baseline + 8).
- Lint: 0 errors, 36 warnings (hardcoded Dutch UI text and existing missing application icon).
- Debug APK signature verified with SDK build-tools 35.0.0 apksigner (v2, one signer).
- `git diff --check` clean.

No phone install, live authenticated history request, server writes, commits, push or brain edits performed by this iteration worker.

## Parent/device acceptance still required

1. Install debug APK; open existing stored session: previous text appears without audible old answers; send one follow-up and verify same session/context.
2. Force-stop/reopen and Activity recreation: history restores; offline/401/404 visibly fails closed; reload recovers without replaying a user message.
3. Select another session (including next page); only selected history appears. Switching/New/settings/Wis disabled throughout list/history/run. Stop/background/reopen never speaks old history or late suppressed chunks.
4. New conversation cancel preserves ID; confirm clears local selection/draft but keeps old server row; no POST until Verstuur; next send gets a distinct ID. Wis scherm keeps ID; reload/reopen restores server text.
5. Recheck approved dark layout, scrolling/insets, Vosk capture, explicit transcript send, offline preview, rate and voice; approval remains external and no approval buttons introduced.
6. Concurrent server writers may change offset pages; very large histories and multimodal-only turns remain limitations, not silently cached locally.
