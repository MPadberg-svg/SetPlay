# SetPlay Task Orchestration Rules (Mandatory Engineering Contract)

This document defines the non-negotiable concurrency, state-machine, and task-scheduling invariants for SetPlay's catalog synchronization engine (`app/src/main/java/com/example/data/sync/` and `IptvRepository`). Every developer and coding agent modifying sync, playlist lifecycle, or ViewModel refresh triggers **MUST** obey these rules.

---

## 1. The Task-Management & PH-11 Orchestration Invariants

1. **Single Source of Truth (SSOT) in Room (`sync_section_state`, Room v14)**
   - The `sync_section_state` Room table is the **only** queue store.
   - Task metadata (`status`, `queuePriority`, `queueSequence`, `requestedCategoryId`, `forceFullReconcile`, `ownerWorkerId`, `heartbeatMs`, `lane`, `checkpointStage`, `checkpointOffset`, `yieldRequested`) lives in SQLite behind `CatalogTaskOrchestrator.orchestrationMutex` and per-lane mutexes (`liveLock`, `catalogLock`).
   - Zero RAM-only pending queues (`pendingQueue`, `activeRequestKey`) are permitted anywhere in the codebase.

2. **Strict Finite State Machine (`CatalogTaskStateMachine`)**
   - Every status mutation must pass `CatalogTaskStateMachine.requireValidTransition(from, to)`.
   - Allowed transitions:
     - `IDLE` → `{ PENDING, IDLE }`
     - `PENDING` → `{ RUNNING, PENDING, IDLE, FAILED }`
     - `RUNNING` → `{ RUNNING, COMPLETED, INTERRUPTED, FAILED, IDLE }` (**`RUNNING → PENDING` is strictly forbidden**)
     - `COMPLETED | INTERRUPTED | FAILED` → `{ PENDING, IDLE }`
   - Illegal transitions must be rejected and logged — never silently persisted.

3. **Deterministic Priority Hierarchy (`TaskPriority`)**
   - Tasks drain strictly by `ORDER BY queuePriority ASC, queueSequence ASC`:
     - `P0` — `USER_RESUME` (`rank = 0`): Explicit user Resume of an `INTERRUPTED` or `FAILED` section; always preempts waiting sections.
     - `P1` — `CATEGORY_REFRESH` (`rank = 1`): Explicit category-scoped pull-to-refresh.
     - `P2` — `USER_SECTION_SYNC` (`rank = 2`): Explicit user-triggered full section sync.
     - `P3` — `INITIAL_ACCOUNT_SYNC` (`rank = 3`): Onboarding / full account sync (`LIVE` → `SERIES` → `MOVIE` via monotonic `queueSequence`).
     - `P4` — `BACKGROUND_CHECK` (`rank = 4`): Low-priority periodic re-rank / background refresh.
   - Re-enqueuing an already-`PENDING` task upgrades `queuePriority` in-place if the new rank is higher (smaller integer) and merges `requestedCategoryId` / `forceFullReconcile`.

4. **Two-Lane Orchestration (`LANE_LIVE` vs `LANE_CATALOG`, ADR-011)**
   - Sync execution is partitioned into two independent lanes:
     - `LANE_LIVE = "LIVE"` (guarded by `liveLock`, executing under `UNIQUE_LIVE_RUNNER_NAME = "setplay_catalog_sync_live_lane"`): Dedicated exclusively to `LIVE` section tasks so Live TV channel/category updates never wait behind large Movies/Series catalogs.
     - `LANE_CATALOG = "CATALOG"` (guarded by `catalogLock`, executing under `UNIQUE_CATALOG_RUNNER_NAME = "setplay_catalog_sync_catalog_lane"`): Shared sequentially by `MOVIE` and `SERIES` sections.
   - At most **1** task may be `RUNNING` in `LANE_LIVE` and at most **1** task may be `RUNNING` in `LANE_CATALOG` simultaneously (`claimNextTaskForLane(context, lane, workerId)`). `MOVIE` and `SERIES` never run concurrently with each other.
   - Legacy `UNIQUE_RUNNER_NAME = "setplay_catalog_sync_queue"` and single-arg `claimNextTask(context, workerId)` remain supported as backward-compatible bridges delegating to the lane-aware scheduler.
   - A failure in one section marks that section `FAILED` (or `INTERRUPTED` for transient network errors) and **continues** the lane drain loop so remaining `PENDING` sections are never stranded.

5. **Resumable Checkpoint Stages & Cooperative Preemption (ADR-011)**
   - `LANE_CATALOG` tasks track progress through deterministic `checkpointStage` transitions in `sync_section_state`:
     - `NONE` → `DOWNLOADED` → `GROUPED` → `PUBLISHED` (resetting to `NONE` with `checkpointOffset = 0` and `yieldRequested = false` on terminal `COMPLETED`).
   - When a higher-priority task (`P0 USER_RESUME` or `P1 CATEGORY_REFRESH`) is enqueued in `LANE_CATALOG` while the sibling catalog section (`MOVIE` vs `SERIES`) is currently `RUNNING` at a lower priority (`queuePriority > incoming.rank`), `CatalogTaskOrchestrator` sets `yieldRequested = true` on the active `RUNNING` row.
   - At safe batch/stage boundaries (`DOWNLOADED`, `GROUPED`, or chunked DB persistence), `IptvRepository.syncPlaylistSection` detects `isYieldRequested`, saves its current `checkpointStage` and `checkpointOffset`, and throws `CatalogYieldPreemptedException`.
   - `CatalogTaskOrchestrator.preemptAndRequeueWithCheckpoint(...)` then transitions the yielding task strictly via **`RUNNING → INTERRUPTED → PENDING`** (never `RUNNING → PENDING`), preserving its checkpoint so it resumes without losing work after the higher-priority task completes.

6. **Network Fairness & Interactive Single-Flight (`XtreamClient`, ADR-011)**
   - `IptvRepository.syncOkHttpClient` configures `Dispatcher().apply { maxRequests = 16; maxRequestsPerHost = 2 }` to cap concurrent connections to the provider panel and prevent HTTP 429 / connection resets when `LANE_LIVE` and `LANE_CATALOG` overlap.
   - Interactive user requests (`getSeriesInfo`, `getVodInfo`, `getShortEpg`) execute on `interactiveOkHttpClient` rather than the bulk sync pool, with per-key single-flight deduplication (`inFlightSeriesInfo` Mutex/CompletableDeferred) and bounded retry with backoff on transient socket/429/5xx errors.

7. **Deterministic Title Identity, User-State Carry-Over & 85% 2-Run Deletion Guard (ADR-009, ADR-010, ADR-012)**
   - `TitleIdentityEngine` is the single deterministic grouping and `titleKey` engine across both full and incremental sync (`CatalogDiffEngine`), enforcing hard conflict guards on divergent `tmdbId`, `abs(yearA - yearB) > 1`, distinct movie editions (`Extended`, `Director's Cut`, `Unrated`, `IMAX`, `Theatrical`, `Remastered`, `Special Edition`, `Ultimate Edition`, `Final Cut`, `Collector's Edition`), and distinct sequel/part markers (`extractSequelMarker`).
   - User state (favourites, watch progress, and watched flags) is persisted in `title_user_state` (`TitleUserStateEntity`, keyed by `playlistId + streamType + titleKey + seasonNumber + episodeNumber`) and mirrored to `streams` / `vod_catalog_groups` so favourites and resume positions survive provider `streamId` re-numbering and Preferred VOD Language switches.
   - **85% Retention 2-Run Deletion Guard**: If a sync fetch returns `< 85%` of the existing local item count (or `< 10` items when `localCount >= 50`), deletions are skipped on the first anomalous run (`consecutiveLowCountRuns = 1` in `setplay_deletion_guard_v1` SharedPreferences) and only applied if a second consecutive run (`>= 2`) confirms the shrinkage (or `forceFullReconcile == true` with `remoteCount > 0`).
   - Routine `syncPlaylistSection` executions do **not** run global `purgeAllAdultContent()`; adult content filtering runs inline during stream ingestion and via startup housekeeping / explicit parental-control toggles.

8. **Lease Ownership & 45-Second Heartbeat Watchdog**
   - `claimNextTaskForLane(context, lane, workerId)` atomically persists `status = RUNNING`, `ownerWorkerId = workerId`, and `heartbeatMs = now`.
   - While executing a claimed task, `CatalogSyncWorker` updates `heartbeatMs` every **5 seconds** via `SyncSectionStateDao.updateHeartbeat(...)`.
   - Before enqueuing or claiming tasks, `CatalogTaskOrchestrator` runs `recoverStaleRunningTasks(now - 45_000L, now)` so any worker killed by the OS or crashed mid-sync is automatically transitioned to `INTERRUPTED` with its lease cleared, unblocking the lane.

9. **Account-Switch & Deletion Cancellation**
   - Switching active playlists (`switchPlaylist`, `syncSpecificPlaylist`, `addCustomPlaylist`, `applySyncedVaultFromPeer`) or deleting a playlist (`deletePlaylist`) **MUST** call `CatalogTaskOrchestrator.cancelPlaylistTasks(context, previousPlaylistId)` before activating or enqueueing the new playlist.
   - Cancelled tasks reset cleanly to `IDLE` in Room (clearing checkpoints and `yieldRequested`) and cancel active lane runners if owned by the cancelled playlist.

10. **Playback Isolation**
    - Streaming playback uses dedicated `IptvRepository.playbackOkHttpClient`; catalog sync uses isolated `IptvRepository.syncOkHttpClient` and throttles via `PlaybackResourceGovernor`.
    - `CatalogUpdateCheckWorker` checks `CatalogTaskOrchestrator.hasActiveOrPendingTasks(applicationContext)` on entry and exits immediately with `Result.success()` whenever user/account sync work is active or pending.

11. **Zero Fire-and-Forget State Writes**
    - Room upserts (`PENDING`, `RUNNING`, terminal transitions) must commit synchronously inside `CatalogTaskOrchestrator` **before** calling `ensureRunnerActive(...)` or returning to callers.
    - No background `schedulerScope.launch { dao.upsert(...) }` writes that can race with `CatalogSyncWorker` startup.

---

## 2. Forbidden Anti-Patterns Checklist

Before merging any change, verify none of the following exist:

- [ ] **NEVER** call `repository.syncPlaylistSection(...)` or `repository.rebuildVodCatalogGroups(...)` directly from a `ViewModel` or Composable.
- [ ] **NEVER** run a competing inline `for (sec in listOf("LIVE", "SERIES", "MOVIE"))` loop inside `viewModelScope` or outside `CatalogSyncWorker`.
- [ ] **NEVER** store queued/active sync state in RAM maps (`LinkedHashMap`, `ConcurrentHashMap`, `@Volatile activeKey`).
- [ ] **NEVER** transition `RUNNING → PENDING` directly (including during cooperative preemption, which **MUST** transition `RUNNING → INTERRUPTED → PENDING`).
- [ ] **NEVER** allow `MOVIE` and `SERIES` to run concurrently in `LANE_CATALOG`.
- [ ] **NEVER** bypass `CatalogTaskStateMachine.requireValidTransition(...)` when persisting `sync_section_state` updates.
- [ ] **NEVER** return `Result.retry()` from `CatalogSyncWorker` while other `PENDING` tasks remain in Room (prevents WorkManager exponential backoff from blocking the entire queue).
- [ ] **NEVER** fire asynchronous, un-awaited DB writes to mark `PENDING` after waking WorkManager.
- [ ] **NEVER** omit `cancelPlaylistTasks(...)` when switching or deleting a playlist.

---

## 3. Required Regression Test Gate

Any PR or change touching `data/sync/`, `StreamVaultDao.kt`, `StreamVaultDatabase.kt`, `IptvRepository.kt`, or ViewModel sync triggers **MUST** pass 100% of the following tests in `ExampleRobolectricTest.kt`, `CatalogTwoLaneOrchestratorTest.kt`, `TitleIdentityEngineTest.kt`, `UserStateCarryOverTest.kt`, `DeletionGuardTest.kt`, and `VodLanguageAndShelfHonestyTest.kt` plus both Phone and TV APK debug builds:

1. **User Reproduction (Interrupted Movie Resume)**: Account sync (`LIVE`, `SERIES`, `MOVIE`) → complete `LIVE` → interrupt `MOVIE` while `SERIES` is `PENDING` → `resumeSection(MOVIE)` gets `P0` (`USER_RESUME`), claims ahead of `SERIES`, and `SERIES` drains right after `MOVIE`.
2. **Strict FSM Guard**: `RUNNING → PENDING` is rejected; `PENDING → RUNNING → INTERRUPTED → PENDING → RUNNING → COMPLETED` succeeds.
3. **Two-Lane Concurrency & Preemption (`CatalogTwoLaneOrchestratorTest`)**: `LANE_LIVE` drains concurrently with `LANE_CATALOG`; `MOVIE` and `SERIES` never run concurrently; `P0`/`P1` requests set `yieldRequested = true` on a lower-priority running sibling and preempt via `RUNNING → INTERRUPTED → PENDING` with `checkpointStage` preserved.
4. **TitleIdentityEngine & User-State Carry-Over (`TitleIdentityEngineTest`, `UserStateCarryOverTest`)**: Conflict guards prevent false merges across TMDB IDs, release years (`> 1` year apart), editions, and sequels; favourites and playback positions persist in `title_user_state` across provider `streamId` changes and language switches.
5. **85% 2-Run Deletion Guard (`DeletionGuardTest`)**: First anomalous drop (`< 85%` retention) suppresses mass deletion; second consecutive drop confirms and applies removals.
6. **45-Second Stale Lease Watchdog**: A `RUNNING` row with `heartbeatMs < now - 45_000L` recovers to `INTERRUPTED` and unblocks the next `PENDING` task.
7. **Account Switch Cancellation**: Switching from Playlist 1 to Playlist 2 cancels Playlist 1's `PENDING`/`RUNNING` rows across both lanes before enqueueing Playlist 2.

Verification commands:
```bash
./gradlew --no-daemon --max-workers=2 :app:testDebugUnitTest --console=plain
./gradlew assembleDebug -PSETPLAY_TARGET=PHONE
./gradlew assembleDebug -PSETPLAY_TARGET=TV
```
