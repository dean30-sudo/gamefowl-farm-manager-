# GFM AI Studio Handoff Status

Last updated: 2026-11-30
Development branch: `integration/gfm-v3-database`

## Purpose
Track readiness for importing the repository into Google AI Studio without uploading a ZIP.

## Current decision
Preferred transfer: Google AI Studio Build mode -> Add files (+) -> Import from GitHub -> select the GFM repository and approved development branch. Verify the imported commit SHA before allowing code edits.

Google's current Build Mode documentation describes GitHub repository import, native Android generation using Kotlin/Jetpack Compose, and GitHub sync/export capabilities. Account/UI availability must still be confirmed in the actual user session.

## Repository facts
- Repository: `dean30-sudo/gamefowl-farm-manager-`
- Working branch: `integration/gfm-v3-database`
- Baseline branch must remain untouched.
- Default branch must not be overwritten as part of this handoff.
- Initial database slice commit: `bd2d098e46c59d11f89c61e3e75bd07ac5fbe867`
- AI Studio handoff documentation was added in subsequent commits. Confirm the latest branch head from GitHub immediately before import.

## Handoff files
- `AI_STUDIO_START_HERE.md`
- `AI_STUDIO_IMPLEMENTATION_CONTRACT.md`
- `AI_STUDIO_NO_ZIP_TRANSFER.md`
- `AI_STUDIO_MASTER_PROMPT.md`
- `AI_STUDIO_PHASE_PROMPTS.md`
- `AI_STUDIO_HANDOFF_STATUS.md`

## Readiness gate
The repository is **not yet ready for implementation handoff** because the application source is incomplete. These are outstanding:
- canonical complete Room v2 entities/DAOs/repositories integrated into the branch;
- Room v3 database provider/version/migration chain and exported schema;
- real Room migration tests;
- full domain/use-case/repository integration;
- complete feature screens wired to real persistence;
- complete localization audit;
- working backup/restore;
- build/test/device evidence.

The handoff documents are ready for review, but this is not the same as a complete source package.

## Import verification procedure
After import, verify repository, branch, and SHA. Ask the agent to perform Phase 0 only, with no edits. Compare its file inventory against this repository. Do not start implementation until discrepancies are resolved.

## Source transfer fallback
If GitHub import is not available in the user's AI Studio account, do not attempt to paste the entire project into one prompt. Use the manifest/checksum-controlled staged transfer described in `AI_STUDIO_NO_ZIP_TRANSFER.md`. This is a fallback, not an equivalent substitute for Git import on a large project.
