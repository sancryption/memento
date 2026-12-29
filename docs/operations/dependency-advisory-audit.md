# Dependency advisory audit

Baseline production audit reports 26 high, 4 critical, 25 moderate and 4 low findings. Full tooling audit reports 28 high, 4 critical, 28 moderate and 6 low. Counts are advisory findings, not distinct packages.

| Advisory | Package and path | Severity | Patched range | Exposure |
|---|---|---|---|---|
| [GHSA-r2fc-ccr8-96c4](https://github.com/advisories/GHSA-r2fc-ccr8-96c4) | apps__web>next | low | >=15.3.3 | Production server dependency |
| [GHSA-g5qg-72qw-gw5v](https://github.com/advisories/GHSA-g5qg-72qw-gw5v) | apps__web>next | moderate | >=15.4.5 | Production server dependency |
| [GHSA-xv57-4mr9-wg8v](https://github.com/advisories/GHSA-xv57-4mr9-wg8v) | apps__web>next | moderate | >=15.4.5 | Production server dependency |
| [GHSA-4342-x723-ch2f](https://github.com/advisories/GHSA-4342-x723-ch2f) | apps__web>next | moderate | >=15.4.7 | Production server dependency |
| [GHSA-7mvr-c777-76hp](https://github.com/advisories/GHSA-7mvr-c777-76hp) | apps__web>next>@playwright/test>playwright | high | >=1.55.1 | Development browser installation only |
| [GHSA-9qr9-h5gf-34mp](https://github.com/advisories/GHSA-9qr9-h5gf-34mp) | apps__web>next | critical | >=15.3.6 | Production server dependency |
| [GHSA-w37m-7fhw-fmv9](https://github.com/advisories/GHSA-w37m-7fhw-fmv9) | apps__web>next | moderate | >=15.3.7 | Production server dependency |
| [GHSA-mwv6-3258-q52c](https://github.com/advisories/GHSA-mwv6-3258-q52c) | apps__web>next | high | >=15.3.7 | Production server dependency |
| [GHSA-9g9p-9gw9-jx7f](https://github.com/advisories/GHSA-9g9p-9gw9-jx7f) | apps__web>next | moderate | >=15.5.10 | Production server dependency |
| [GHSA-h25m-26qc-wcjf](https://github.com/advisories/GHSA-h25m-26qc-wcjf) | apps__web>next | high | >=15.3.9 | Production server dependency |
| [GHSA-mrq3-vjjr-p77c](https://github.com/advisories/GHSA-mrq3-vjjr-p77c) | services__api>fastify | low | >=5.7.3 | Production server dependency |
| [GHSA-jx2c-rxcm-jvmq](https://github.com/advisories/GHSA-jx2c-rxcm-jvmq) | services__api>fastify | high | >=5.7.2 | Production server dependency |
| [GHSA-ggv3-7p47-pfv8](https://github.com/advisories/GHSA-ggv3-7p47-pfv8) | apps__web>next | moderate | >=15.5.13 | Production server dependency |
| [GHSA-3x4c-7xq6-9pq8](https://github.com/advisories/GHSA-3x4c-7xq6-9pq8) | apps__web>next | moderate | >=15.5.14 | Production server dependency |
| [GHSA-444r-cwp2-x5xf](https://github.com/advisories/GHSA-444r-cwp2-x5xf) | services__api>fastify | moderate | >=5.8.3 | Production server dependency |
| [GHSA-q4gf-8mx6-v5v3](https://github.com/advisories/GHSA-q4gf-8mx6-v5v3) | apps__web>next | high | >=15.5.15 | Production server dependency |
| [GHSA-qx2v-qp2m-jg93](https://github.com/advisories/GHSA-qx2v-qp2m-jg93) | apps__web>next>postcss | moderate | >=8.5.10 | Build-time CSS processing; repository CSS is trusted |
| [GHSA-247c-9743-5963](https://github.com/advisories/GHSA-247c-9743-5963) | services__api>fastify | high | >=5.8.5 | Production server dependency |
| [GHSA-8h8q-6873-q5fj](https://github.com/advisories/GHSA-8h8q-6873-q5fj) | apps__web>next | high | >=15.5.16 | Production server dependency |
| [GHSA-3g8h-86w9-wvmq](https://github.com/advisories/GHSA-3g8h-86w9-wvmq) | apps__web>next | low | >=15.5.16 | Production server dependency |
| [GHSA-ffhc-5mcf-pf4q](https://github.com/advisories/GHSA-ffhc-5mcf-pf4q) | apps__web>next | moderate | >=15.5.16 | Production server dependency |
| [GHSA-vfv6-92ff-j949](https://github.com/advisories/GHSA-vfv6-92ff-j949) | apps__web>next | low | >=15.5.16 | Production server dependency |
| [GHSA-gx5p-jg67-6x7h](https://github.com/advisories/GHSA-gx5p-jg67-6x7h) | apps__web>next | moderate | >=15.5.16 | Production server dependency |
| [GHSA-mg66-mrh9-m8jx](https://github.com/advisories/GHSA-mg66-mrh9-m8jx) | apps__web>next | high | >=15.5.16 | Production server dependency |
| [GHSA-h64f-5h5j-jqjh](https://github.com/advisories/GHSA-h64f-5h5j-jqjh) | apps__web>next | moderate | >=15.5.16 | Production server dependency |
| [GHSA-c4j6-fc7j-m34r](https://github.com/advisories/GHSA-c4j6-fc7j-m34r) | apps__web>next | high | >=15.5.16 | Production server dependency |
| [GHSA-wfc6-r584-vfw7](https://github.com/advisories/GHSA-wfc6-r584-vfw7) | apps__web>next | moderate | >=15.5.16 | Production server dependency |
| [GHSA-267c-6grr-h53f](https://github.com/advisories/GHSA-267c-6grr-h53f) | apps__web>next | high | >=15.5.16 | Production server dependency |
| [GHSA-36qx-fr4f-26g5](https://github.com/advisories/GHSA-36qx-fr4f-26g5) | apps__web>next | high | >=15.5.16 | Production server dependency |
| [GHSA-f88m-g3jw-g9cj](https://github.com/advisories/GHSA-f88m-g3jw-g9cj) | apps__web>next>sharp | high | >=0.35.0 | Production dependency; image optimization disabled |
| [GHSA-m99w-x7hq-7vfj](https://github.com/advisories/GHSA-m99w-x7hq-7vfj) | apps__web>next | high | >=15.5.21 | Production server dependency |
| [GHSA-89xv-2m56-2m9x](https://github.com/advisories/GHSA-89xv-2m56-2m9x) | apps__web>next | high | >=15.5.21 | Production server dependency |
| [GHSA-68g3-v927-f742](https://github.com/advisories/GHSA-68g3-v927-f742) | apps__web>next | moderate | >=15.5.21 | Production server dependency |
| [GHSA-4633-3j49-mh5q](https://github.com/advisories/GHSA-4633-3j49-mh5q) | apps__web>next | moderate | >=15.5.21 | Production server dependency |
| [GHSA-4c39-4ccg-62r3](https://github.com/advisories/GHSA-4c39-4ccg-62r3) | apps__web>next | moderate | >=15.5.21 | Production server dependency |
| [GHSA-p9j2-gv94-2wf4](https://github.com/advisories/GHSA-p9j2-gv94-2wf4) | apps__web>next | high | >=15.5.21 | Production server dependency |
| [GHSA-955p-x3mx-jcvp](https://github.com/advisories/GHSA-955p-x3mx-jcvp) | apps__web>next | moderate | >=15.5.21 | Production server dependency |
| [GHSA-6g55-p6wh-862q](https://github.com/advisories/GHSA-6g55-p6wh-862q) | apps__web>next>postcss | high | >=8.5.12 | Build-time CSS processing; repository CSS is trusted |
| [GHSA-fxqj-rqcc-2cmp](https://github.com/advisories/GHSA-fxqj-rqcc-2cmp) | apps__web>next>postcss | moderate | >=8.5.23 | Build-time CSS processing; repository CSS is trusted |
| [GHSA-r28c-9q8g-f849](https://github.com/advisories/GHSA-r28c-9q8g-f849) | apps__web>next>postcss | high | >=8.5.18 | Build-time CSS processing; repository CSS is trusted |
| [GHSA-w2qp-rph6-63g4](https://github.com/advisories/GHSA-w2qp-rph6-63g4) | services__api>fastify | moderate | >=5.12.1 | Production server dependency |
| [GHSA-p293-qw3h-jr36](https://github.com/advisories/GHSA-p293-qw3h-jr36) | apps__web>next | critical | >=15.5.24 | Production server dependency |
| [GHSA-rgj7-g3m4-5g8c](https://github.com/advisories/GHSA-rgj7-g3m4-5g8c) | apps__web>next>sharp | high | >=0.35.4 | Production dependency; image optimization disabled |
| [GHSA-2xp9-vwfh-vxw4](https://github.com/advisories/GHSA-2xp9-vwfh-vxw4) | apps__web>next | critical | >=15.5.24 | Production server dependency |
| [GHSA-4mh8-r7rc-xpvc](https://github.com/advisories/GHSA-4mh8-r7rc-xpvc) | services__api>fastify | moderate | >=5.12.5 | Production server dependency |
| [GHSA-667r-xxjv-c9mm](https://github.com/advisories/GHSA-667r-xxjv-c9mm) | services__api>fastify | high | >=5.12.2 | Production server dependency |
| [GHSA-p68q-wchp-6fh7](https://github.com/advisories/GHSA-p68q-wchp-6fh7) | services__api>fastify | high | >=5.12.2 | Production server dependency |
| [GHSA-hwr6-493r-vm6h](https://github.com/advisories/GHSA-hwr6-493r-vm6h) | services__api>fastify | high | >=5.12.2 | Production server dependency |
| [GHSA-9q9j-q6p8-xq58](https://github.com/advisories/GHSA-9q9j-q6p8-xq58) | services__api>fastify | high | >=5.12.2 | Production server dependency |
| [GHSA-wq5f-xc86-pv6w](https://github.com/advisories/GHSA-wq5f-xc86-pv6w) | apps__web>next>sharp | high | >=0.35.5 | Production dependency; image optimization disabled |
| [GHSA-4jqv-mc3x-m676](https://github.com/advisories/GHSA-4jqv-mc3x-m676) | apps__web>next | moderate | >=15.5.27 | Production server dependency |
| [GHSA-mcj8-r9mp-w47p](https://github.com/advisories/GHSA-mcj8-r9mp-w47p) | apps__web>next | moderate | >=15.5.27 | Production server dependency |
| [GHSA-2464-fhr4-w9xw](https://github.com/advisories/GHSA-2464-fhr4-w9xw) | apps__web>next | critical | >=15.5.28 | Production server dependency |
| [GHSA-p3m5-59mp-jv5r](https://github.com/advisories/GHSA-p3m5-59mp-jv5r) | apps__web>next | high | >=15.5.28 | Production server dependency |
| [GHSA-mrhx-c7xc-m3w5](https://github.com/advisories/GHSA-mrhx-c7xc-m3w5) | apps__web>zod | high | >=4.6.6 | Production validation; API body limit 8192 bytes; migration to v4 requires compatibility review |
| [GHSA-26hh-7cqf-hhc6](https://github.com/advisories/GHSA-26hh-7cqf-hhc6) | apps__web>next | high | >=15.5.18 | Production server dependency |
| [GHSA-7qx7-33qx-rqx2](https://github.com/advisories/GHSA-7qx7-33qx-rqx2) | apps__web>next | moderate | >=15.5.29 | Production server dependency |
| [GHSA-f3mh-rxg3-f5g2](https://github.com/advisories/GHSA-f3mh-rxg3-f5g2) | apps__web>next | moderate | >=15.5.29 | Production server dependency |
| [GHSA-pc58-hwjq-p385](https://github.com/advisories/GHSA-pc58-hwjq-p385) | apps__web>next | moderate | >=15.5.29 | Production server dependency |

## Remediation decisions

Next.js 15.3.1 → 15.5.29; Fastify 5.3.2 → 5.12.6; Playwright 1.52.0 → 1.55.1; direct PostCSS 8.5.3 → 8.5.23; ESLint 9.26.0 → 9.39.4; Turbo 2.5.4 → 2.9.14. All remain in their existing major versions. Next.js brings patched Sharp transitively. Fastify now types error-handler inputs as unknown, requiring an explicit Error/statusCode guard.

Remaining production and full-workspace audit counts are identical: 3 high, 2 moderate, 0 critical, 0 low.

Four PostCSS advisories remain through Next.js, which pins 8.4.31 exactly. The direct CSS tool is patched, but replacing the framework internal pin would override its declared dependency. Deferred pending upstream adoption or dedicated framework compatibility qualification. These affect processing untrusted CSS/source maps. This repository processes trusted source CSS and accepts no CSS uploads. They do not block the current deployment topology; untrusted CSS builds must be prohibited.

Zod has no patched v3 release in the advisory. The fix requires v4.6.6 and a major-version migration with validation/error behavior changes. Retained v3 to preserve authentication and API validation contracts. Actual installations include apps/web, services/api and packages/schemas even though the audit deduplicates the path to apps/web. API requests have an 8192-byte body limit and bounded collection schemas. Web validation handles scalar form fields and environment values. The shared unbounded cleanup schema has no runtime consumers. This is a mitigated availability risk, not a proven absence of exposure. It does not independently block the current bounded deployment; accepting unbounded collections would require remediation first.

The old unpatched Next.js/Fastify release should not be recommended for production. Deployment of these changes remains conditional on passing verification. No force upgrades or dependency overrides were used.

- [GHSA-xffm-g5w8-qvg7](https://github.com/advisories/GHSA-xffm-g5w8-qvg7) affects .>eslint>@eslint/plugin-kit. Development tooling only; patched by the same-major parent update.

- [GHSA-3qcw-2rhx-2726](https://github.com/advisories/GHSA-3qcw-2rhx-2726) affects .>turbo. Development tooling only; patched by the same-major parent update.

- [GHSA-hcf7-66rw-9f5r](https://github.com/advisories/GHSA-hcf7-66rw-9f5r) affects .>turbo. Development tooling only; patched by the same-major parent update.

## Verification commands

Passed pnpm contracts:validate, pnpm clients:check-drift, pnpm security:check, pnpm build --force --concurrency=2, pnpm typecheck --force --concurrency=2, and pnpm install --frozen-lockfile --offline --ignore-scripts --store-dir C:/Users/phosp/AppData/Local/pnpm/store/v10.

The initial Fastify build/typecheck failed on unknown error-handler input and passed after the explicit type guard. An initial integration attempt was blocked by stopped Docker; Docker Desktop was started for the rerun. A lint attempt encountered a command-shim path error during installation and was rerun afterward.

Native code and contracts were untouched. The owner has completed human UI/accessibility/native review. Native build/device checks were not rerun for these JavaScript dependency changes.

The intermediate Fastify 5.12.5 audit additionally reported GHSA-389g-gv7q-r4x8 (header propertyNames normalization). It was resolved by 5.12.6. This is a production dependency at services/api > fastify. The application performs explicit authorization and does not use propertyNames header deny-lists.

All original Next.js, Fastify, Sharp and Playwright findings are resolved in the final lockfile. The four PostCSS rows and the Zod row above remain open. The extra development-only ESLint and Turbo findings are resolved. Advisory links in the inventory provide the upstream affected and patched ranges for each finding.

Passed pnpm lint --force --concurrency=2 and pnpm test --force --concurrency=2 after the final installation. The workspace test command skips database-dependent tests without environment variables; dedicated disposable runs supplied those variables. Passed pnpm --filter @memento/auth test:release (3 tests), node --test database/runtime-roles.test.mjs before and after pg_dump/pg_restore, node --test database/schema-static.test.mjs database/migration.test.mjs (4 tests), Prisma migrate deploy and migrate diff, scheduler lifecycle-postgres.test.mjs, API lifecycle.test.mjs and device-sync.test.mjs (13 tests), and API auth.test.mjs (1 test). No database tests in these dedicated runs skipped.

The first pnpm --filter @memento/web test:e2e --workers=1 --timeout=120000 run passed 5/6 and failed the real-account Library loading assertion at five seconds. The unchanged suite was rerun without concurrent builds. This timeout remains recorded even if the retry passes.

The unchanged final browser rerun passed 6/6 in 22.6 seconds, including real registration, verification, reset, cookie rotation and revocation. The complete disposable integration rerun exited 0. Final git diff --check passed. Restricted flags and generated-client drift checks passed again.

Release recommendation: the updated dependency set is suitable for the existing bounded, metadata-only deployment with the five documented residual advisories accepted as mitigated risks. Reassess before introducing untrusted CSS processing or unbounded Zod collections. The initial browser timeout is a non-blocking test reliability limitation. Fastify's disableRequestLogging option remains supported in v5 but emits a deprecation warning. No commits or pushes were performed. Owner review of this uncommitted diff is the next handoff.
