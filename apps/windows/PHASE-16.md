# Windows capture expiration verification

The isolated worktree starts at main 64044fddf16926ae0043d8ac4931990251f1b587. The owner waived the missing Phase 15 maintenance document. No shared schema or API changed.

## Deployment and recovery

Stop both Windows processes and back up the local detection SQLite database with its journal before upgrading. Deploy the matching App and Agent together. The App output now targets net10.0-windows10.0.19041.0. Startup applies the additive 20261230090000_CaptureDecisions migration. Existing media do not generate historical capture prompts. Capture rows retain decision metadata with the media row. Preserve the database and queued event IDs for forward repair. Dropping Captures would discard pending decisions.

Select only the intended media directories in Settings and start detection. The watcher wakes reconciliation, which rechecks Windows handles and samples. The tray agent uses its existing notification icon when the shell is closed. A background WPF shell uses a Windows toast. A foreground shell shows a nonactivating card. A burst gets one automatic prompt. Manual review is available from the preview for pending captures. Automatic prompts require recent creation and readiness within five minutes. The Library retains its existing 500-row projection limit.

Device-bound decisions wait for observation acceptance. A timeout reuses the same event ID and absolute instant. Local-only decisions do not automatically transfer to a subsequently enrolled account. A rejected decision remains marked for review. Resolving a server-side lifecycle conflict beyond initial version 1 still needs a separate renewed-review path.

## Verification commands

Run from the worktree root in PowerShell.

```powershell
pnpm windows:build
dotnet test apps/windows/Memento.sln -c Release --no-build --filter "FullyQualifiedName~Capture|FullyQualifiedName~WindowsUi|FullyQualifiedName~LifecycleContract|FullyQualifiedName~ObservationSyncTests|FullyQualifiedName~CheckpointRecoveryAndAtomicOutboxUseRealSqlite|FullyQualifiedName~WindowsCleanupJournalTests"
$files = @(git diff --name-only 2>$null; git ls-files --others --exclude-standard) | Where-Object { $_ -like '*.cs' }; dotnet format whitespace apps/windows/Memento.sln --no-restore --include $files --verify-no-changes
pnpm contracts:validate
pnpm clients:check-drift
pnpm security:check
dotnet list apps/windows/Memento.sln package --vulnerable --include-transitive --no-restore
$changes = @(git diff --name-only 2>$null; git ls-files --others --exclude-standard)
git diff --check 2>$null; Write-Output "diff=$LASTEXITCODE"
$added = @(git diff -U0 2>$null | Where-Object { $_ -match '^\+[^+]' }; git ls-files --others --exclude-standard | ForEach-Object { Get-Content -LiteralPath $_ })
$hits = $added | Select-String -Pattern '[B]EGIN .*PRIVATE KEY|gh[pousr]_[0-9A-Za-z]{32,}|AKIA[A-Z0-9]{16}|sk-[A-Za-z0-9]{24,}|C:\\Users\\|File\.(Delete|Move|Replace|Copy)\(|[R]ecycleBin|StageAsync\(|Console\.Write|\.LogInformation\('
Write-Output "Added-line secret, personal-path, mutation and logging pattern hits=$(@($hits).Count)"
$changes | ForEach-Object { if (Select-String -LiteralPath $_ -Pattern '[ \t]+$' -Quiet) {Write-Output "Trailing space $_"} }
git status -sb

```

Release rebuild passed with 52 warnings and zero errors. Selected tests passed 35 of 35. Formatting, contracts, drift, security defaults, diff and the limited added-line pattern scan passed. NuGet reported no vulnerable packages. The scan is not a full secret audit. No Web or Android changes. No shared database changes.

An earlier run used an existing theme test that initialized the default store. Its local database and thumbnail effects are unknown. The test now disables automatic startup. The final selected test run used the isolated setup. No live cleanup tests were authorized.

Interactive checks still needed on a disposable Windows profile include toast registration and activation after restart, the agent-only tray click, Windows notification suppression, Narrator, real high contrast and 200% monitor scaling, and live signed server reconnect. Simulated scaling and UI automation peer checks do not establish those OS results.

## Merge verification — 30 December 2026

Scope review: only `apps/windows/` implementation, tests, this document, and the DEBUG-only fixed synthetic data-directory override are included. No shared contracts or backend schema changed. The native SQLite migration is additive; the selected suite covers empty-store initialization and upgrade from WindowsCleanupCheckpoints. Unrelated authentication/web work and `web-comparison/` remain untouched in the original worktree.

- `pnpm windows:build`: passed, zero errors, eight warnings on the initial incremental merge check; the final rebuild passed with 46 warnings and zero errors.
- The documented `dotnet test` filter above, extended with `FullyQualifiedName~SyntheticSessionTests`: passed, 37 tests, zero failures/skips.
- Documented `dotnet format whitespace ... --verify-no-changes`: initially failed on existing formatting in two changed agent files; corrected with `dotnet format whitespace apps/windows/Memento.sln --no-restore --include apps/windows/Memento.Agent/AgentControl.cs apps/windows/Memento.Agent/DetectionWorker.cs`, then passed.
- `pnpm contracts:validate`, `pnpm clients:check-drift`, `pnpm security:check`: passed.
- `dotnet list apps/windows/Memento.sln package --vulnerable --include-transitive --no-restore`: passed; no vulnerable packages reported by configured NuGet sources.
- Documented added-line secret/personal-path/mutation/logging scan: zero hits. Changed-file trailing-whitespace scan: zero hits. `git diff --check`: passed.
- Safety review: `CleanupReviewViewModel.IsNativeCleanupExecutionEnabled` remains false; registration capabilities remain detection only. `FEATURE_VAULT_ENABLED`, `FEATURE_REMOTE_CLEANUP_COMMANDS_ENABLED`, `FEATURE_BROWSER_PUSH_ENABLED`, and `FEATURE_EXPERIMENTAL_HEURISTICS_ENABLED` remain false in repository defaults. No flags were enabled.

The full unfiltered `pnpm windows:test` suite was not run because it includes live Recycle Bin platform execution tests; this merge uses the documented isolated selection. No live app, agent, or personal-media inspection was performed during this merge task. Workspace-wide web/backend lint, typecheck, tests, and build were not run because this diff is Windows-only. No deployment or platform-release qualification is claimed. The disposable-profile interactive checks and signed live reconnect listed above remain open. The source architecture PDF is absent from the worktree; this merge does not change architecture.

The first PR Windows CI run (52716820683) built successfully but failed the capture-card dark-theme assertion (72 passed, one failed). The test asserted directly after swapping application resources; it now pumps the WPF dispatcher before checking the unchanged expected dark color, matching the existing theme regression test. The follow-up local Release build passed with 58 warnings and zero errors, and the documented isolated selection again passed 37/37. The initial CI failure is retained as evidence; a new hosted run must pass before merge.

The second hosted run (52717513532) passed the capture-card assertion but exposed cross-test process state: the hover test saw dark colors and crash recovery hit SQLite disk I/O (71 passed, two failed). UI regression cases shared application resources, a separate UI test changes those resources, and database fixture teardown calls process-wide ClearAllPools. Windows test execution is now serialized with xUnit CollectionBehavior, and UI regression setup reloads resources before every case. All tests and assertions remain enabled. The isolated local selection passed 37/37 after these changes; Release build passed with 58 warnings and zero errors. Hosted full-suite verification is still required before merge.
