# GFM Source Transfer to Google AI Studio Without ZIP Upload

## Preferred route: import the GitHub repository
Use the Google AI Studio Build experience's repository import option if it is available in the user's account and current UI.

1. Open the GFM repository in GitHub and confirm the intended branch and latest commit.
2. In Google AI Studio, open Build mode and look for the GitHub import option in the add/import menu.
3. Authorize GitHub access only to the GFM repository if the permission flow supports repository-scoped access.
4. Select repository `dean30-sudo/gamefowl-farm-manager-`.
5. Select the explicitly approved development branch, not the default branch.
6. After import, ask the agent to report the loaded branch and commit SHA and inspect `AI_STUDIO_START_HERE.md`.
7. Compare the loaded SHA with GitHub before allowing edits.
8. Keep AI Studio changes on a separate branch or export them as a reviewable diff. Do not overwrite the source-of-truth branch blindly.

**Important:** UI labels and availability can differ by account, region and product rollout. Do not assume GitHub import is available until the user sees it in their AI Studio interface. This document does not assert that a ZIP upload or repository import is universally supported.

## Fallback if repository import is unavailable
Do not paste a large project into one prompt. Use a staged, auditable transfer:
1. Provide the Start Here file and implementation contract first.
2. Transfer specification documents individually, preserving exact paths and filenames.
3. Transfer source files in small logical groups, one file per code block or supported file attachment.
4. Include a manifest with each file's repository path, commit SHA, blob SHA, byte size and SHA-256 where available.
5. Ask the agent to acknowledge each batch and list received paths before proceeding.
6. After each batch, compare the received file list and checksums. Missing or truncated files must be resent.
7. Do not begin implementation until the complete manifest is reconciled.

This fallback is a last resort for a small project slice. For the full Android repository, a Git-based import/clone workflow is strongly preferred; manually pasting hundreds of source files is error-prone and should not be treated as an equivalent transfer.

## First import verification prompt
After importing, send:

"Do not modify any files yet. Read AI_STUDIO_START_HERE.md and AI_STUDIO_IMPLEMENTATION_CONTRACT.md, then inspect the repository. Report the exact repository, branch, commit SHA, file count, build system, source modules, missing files, placeholders, and tests available. Explicitly identify any document you could not read. Do not claim the project is complete. Wait for the next implementation instruction."

## Version integrity
Every handoff must identify an exact commit SHA. A branch name alone is not sufficient because the branch can move. Any AI-generated changes must be reviewed as a diff against the imported commit before acceptance.
