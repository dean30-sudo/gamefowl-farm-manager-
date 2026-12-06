# GFM Source Transfer to Google AI Studio Without ZIP Upload

## Preferred route: import the GitHub repository

The active source is already committed to a dedicated development branch. Do not attempt to upload the large ZIP archives.

1. Open repository `dean30-sudo/gamefowl-farm-manager-` in GitHub.
2. Confirm the development branch `feature/gfm-v3-room-migration-integration`.
3. Confirm the latest branch commit SHA from GitHub. The code checkpoint before the handoff documentation updates is `29508f0c0a9799453e59cec44c731de69b494145`; the live branch head is newer because the AI Studio handoff documents were updated afterward. Always use the live GitHub head, not this historical code checkpoint.
4. In Google AI Studio Build mode, use the GitHub import option if it is available in the user's account and current UI.
5. Authorize access only to this repository if repository-scoped access is offered.
6. Import the exact development branch, not the default branch.
7. After import, ask the agent to report the repository, branch, and exact commit SHA it loaded.
8. Open `AI_STUDIO_START_HERE.md` and `AI_STUDIO_FINAL_COMPLETION_PROMPT.md`.
9. The active Android project root is **`recovered-v2.0.2/`**. Run Gradle commands from this directory. The repository-root `app/`, `core/`, `data/`, `domain/`, and `feature/` folders are an earlier scaffold, not the active recovered app.
10. Keep AI Studio changes on a separate branch or export a reviewable diff. Do not merge to the default branch.

**Availability note:** AI Studio UI labels and GitHub import availability may vary by account and rollout. Confirm the import option in the user's actual session. This guide does not claim GitHub import is universally enabled.

## Fallback if repository import is unavailable

Do not paste the entire project into one prompt and do not use a ZIP upload if the current AI Studio UI rejects ZIPs.

Use a staged, checksum-controlled transfer:
1. Transfer `AI_STUDIO_START_HERE.md`, `AI_STUDIO_FINAL_COMPLETION_PROMPT.md`, `AI_STUDIO_IMPLEMENTATION_CONTRACT.md`, and the required specification documents first.
2. Transfer the complete `recovered-v2.0.2/` project tree, preserving every relative path and filename. Do not mix files from the repository-root scaffold.
3. Transfer source in logical groups: Gradle/build files; Room entities/DAOs/database/migrations; repositories/policies; feature screens/ViewModels; resources/navigation/theme; tests/fixtures/tools; documentation.
4. Provide a manifest with repository path, file size, Git blob SHA and commit SHA. Generate SHA-256 for the exact transfer where possible.
5. Ask the agent to acknowledge each batch by listing every received path. Re-send missing or truncated files.
6. Reconcile the complete file manifest before implementation. Missing schema exports or source files must be reported, not silently substituted with older files.

Manual transfer is a fallback and is not equivalent to a verified Git import. If the UI cannot support the full project, transfer only a bounded phase with all its dependencies and tests.

## First import verification prompt

Send:

"Do not edit files yet. Read AI_STUDIO_START_HERE.md and AI_STUDIO_FINAL_COMPLETION_PROMPT.md. Report the exact repository, branch, commit SHA, and file count. Confirm that you identified recovered-v2.0.2/ as the active Android project root and that you will not use the repository-root scaffold as the app. List any missing files or documents. Then proceed with the implementation sequence in the final completion prompt; do not stop at an audit-only report."

## Version integrity

A branch name alone is not sufficient. Every handoff must identify the exact imported commit SHA. Review all AI-generated changes as a diff against that imported SHA before acceptance.
