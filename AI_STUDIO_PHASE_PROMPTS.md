# GFM — Phase-by-Phase AI Studio Prompts

Use one prompt at a time after the repository inventory is accepted. Do not ask the agent to build the entire app in one generation.

## Phase 0 — Import and comprehension (no edits)
"Read AI_STUDIO_START_HERE.md, AI_STUDIO_IMPLEMENTATION_CONTRACT.md, AI_STUDIO_NO_ZIP_TRANSFER.md, AI_STUDIO_MASTER_PROMPT.md and all linked project specifications. Do not edit any file. Inspect the repository and report exact branch/commit, modules, source completeness, Room schema/migrations, navigation, implemented features, placeholders, localization, tests, build status and conflicts. Wait."

## Phase 1 — Recover and integrate canonical data layer
"Implement only the data-layer recovery/integration phase. First reconcile the verified v2 source archive against the existing branch and provenance records. Do not treat unverified v3 handoff claims as canonical. Preserve v2 schema compatibility, entities, DAOs and repository behavior where valid. Integrate the approved v3 database migration only after checking every migration precondition and removing conflicting repository-side duplicate writes. Export Room schemas. Add Room migration tests using the real prior schema. Run all available SQLite, JVM and instrumentation tests. Report every changed file, test result and unresolved blocker. Do not touch feature UI."

## Phase 2 — Domain and application workflows
"Implement domain models, validation policies, use cases, repository interfaces and transactional workflows for the approved feature scope. Enforce all invariants in the acceptance specification. Do not build fake persistence or mock production behavior. Add unit and repository tests. Report acceptance-criteria coverage."

## Phase 3 — Premium UI and navigation
"Implement the complete approved navigation and premium Compose UI for every in-scope feature. Follow GFM_V1_PREMIUM_UI_SPEC.md. Connect real ViewModels and persisted repositories. Implement loading, empty, content, validation and error states. No placeholder buttons or fake data. Add Compose UI tests and provide screenshots for each major workflow. Verify Burmese and English layout."

## Phase 4 — Localization, settings and backup/restore
"Complete Burmese and English resources and locale switching. Implement versioned backup with manifest, checksums and attachments, plus staged safe restore. Validate malformed archives, path traversal, checksum mismatch, unsupported versions and rollback safety. Add round-trip and failure tests. Do not replace live data until staging validation succeeds."

## Phase 5 — Quality, security and performance
"Run static checks, unit tests, Room migration tests, instrumentation tests and accessibility/performance checks. Review permissions, exported components, data handling and backup contents. Fix defects, not tests. Provide device/emulator screenshots and logs. Mark unrun checks explicitly."

## Phase 6 — Release candidate preparation
"Prepare a release candidate only after all prior gates pass. Verify applicationId, versionCode/versionName, manifest, launcher icon, signing setup and build variants. Do not generate or expose signing secrets. Build APK/AAB only when authorized and environment supports it. Record SHA-256, build logs, test reports and install/device test evidence. Do not publish or deploy."

## Required report after every phase
- Objective and scope
- Source branch and base/head commit
- Files added/modified
- Acceptance criteria covered
- Commands run and exact outcomes
- Tests PASS / FAIL / NOT RUN
- Build result
- Data migration and compatibility impact
- Remaining risks and next phase
