# Phase 5 Windows release readiness

22 December 2026. Release sign-off is open. The session ran on Windows 11 26H2 build 26300.10253 with NTFS. The release probes used disposable processes, an isolated Windows profile, and synthetic workspace files.

## Release matrix

| Check | Result | Evidence or remaining requirement |
| --- | --- | --- |
| Interactive sign-in startup | Partial, blocked on a controlled sign-in | The Windows `Schedule` service was running. An in-memory `Schedule.Service.NewTask(0)` definition serialized a user logon trigger, interactive token, least-privilege principal, and the built agent executable. Actual automatic launch requires signing out and signing back in on an isolated Windows test session with the product task installed. |
| Reboot recovery | Blocked | Full Windows reboot and subsequent sign-in require a dedicated Windows test machine or an owner-approved host maintenance window. The process restart probe covers persisted scan and outbox recovery within the running OS. |
| Forced agent termination and restart | Passed after fix | The baseline published tray agent resumed its frontier but timed out at 40 seconds before observing media written while stopped. The corrected published tray agent retained 15 queued directories through forced termination, then recovered both fixture items with exactly two unique outbox entries. The restarted agent exited when sent the normal stop signal. |
| Sleep/wake recovery | Blocked | `powercfg /a` reported S0 Low Power Idle and hibernation. An actual sleep/wake cycle requires a controlled Windows test session or owner-approved host power transition. |
| Physical drive remount | Blocked | `Get-Disk` reported one online NVMe disk. `Get-Volume` showed fixed NTFS volumes only. Acceptance requires a disposable supported removable drive and a physical disconnect/reconnect. The Windows regression suite covers an unavailable root, directory replacement, and return of the original identity. |
| Sustained watcher overflow | Passed | The baseline and post-fix probes each ran five rounds. Each round paused the process hosting the production `DetectionWorker` while creating 900 ignored files and one media fixture. Each run produced five native `WATCHER_OVERFLOW` events and five distinct media rows and outbox entries after 4,500 noise files. |
| MSIX packaging and build | Publish preflight passed. Signed MSIX validation blocked. | The corrected publish included the WPF executable plus the agent executable, DLL, dependency manifest, and runtime config. The published agent DLL hash matched the corrected Release build. The MSIX manifest still has the placeholder identity and publisher. Release packaging requires the approved publisher identity, matching signing material configured externally, and MSIX tooling. MakeAppx was unavailable on the checked host. |

## Restart defect

Resuming a saved frontier skipped changes made while the agent was stopped in directories that frontier had already consumed. `DetectionWorker` now schedules its short follow-up interval after finishing a persisted sweep on startup. The next sweep creates a fresh frontier and checks those directories. Unsynced rows and their event identities remain in the existing SQLite store.

The focused command was `dotnet test apps/windows/Memento.Tests/Memento.Tests.csproj -c Release --filter FullyQualifiedName~StartupRescanFindsFilesInDirectoriesAlreadyVisitedBeforeInterruption`. Against the baseline worker, the test failed at the 15-second deadline. It passed in the post-fix Windows suite. It writes a file after the root directory has been consumed, starts the production worker with the child directory still queued, and requires an available media row and exactly one outbox event.

## Regression commands

Run the workspace checks and Windows suite below. The Linux API command and disposable database setup are in the [Phase 5 handoff](phase-5-windows-detection-handoff.md#verification).

```powershell
pnpm install --frozen-lockfile
pnpm contracts:validate
pnpm clients:check-drift
pnpm security:check
pnpm lint
pnpm typecheck
pnpm test
pnpm build --filter '!@memento/web'
pnpm db:validate
pnpm windows:build
pnpm windows:test
dotnet list apps/windows/Memento.sln package --vulnerable --include-transitive
docker compose -f infra/docker/docker-compose.yml config --quiet
git diff --check
```

The baseline rerun passed 15 Windows tests on NTFS and 42 Linux API and PostgreSQL tests with zero skips. After the fix, the Windows build passed and all 16 Windows tests passed with zero skips. The Linux API and PostgreSQL rerun passed all 42 tests with zero skips. The lockfile install, contract validation, generated client drift, security checks, lint, typecheck, workspace tests, filtered workspace build, Prisma validation, and Compose configuration validation exited 0. The final incremental Windows build reported the existing generated-client CA1716 warning. NuGet reported no known vulnerabilities for the six Windows projects from its configured source.

The temporary probe was rebuilt with `dotnet build .phase5-release-check/ReleaseProbe.csproj -c Release --no-restore -p:BuildProjectReferences=false`. The post-fix artifact was built with `dotnet publish apps/windows/Memento.App/Memento.App.csproj -c Release --no-build -o .phase5-release-check/published-fixed`. The final repeat used these commands from the Windows sandbox.

```powershell
dotnet .phase5-release-check/bin/Release/net10.0-windows/ReleaseProbe.dll crash C:/MEMENTO/.phase5-release-check/crash-resume C:/MEMENTO/.phase5-release-check/published-fixed/Memento.Agent.exe
dotnet .phase5-release-check/bin/Release/net10.0-windows/ReleaseProbe.dll overflow C:/MEMENTO/.phase5-release-check/overflow-resume
```
