# Offline, Localization and Backup Specification

Status: implementation contract; not implemented or runtime-verified by this document.

## Offline-first data
- Room/SQLite is the single source of truth for business records.
- DataStore stores preferences only; never duplicate business records there.
- No account, cloud sync or remote dependency is required for core workflows.
- All reads expose Flow/StateFlow where observation is needed.
- Multi-record writes execute in Room transactions.
- Stable IDs and timestamps are assigned consistently; document UTC storage and local display policy.
- Offline state is expected. Do not block CRUD on network availability.

## Localization
- V1 languages: Burmese (my) and English (en).
- All user-facing strings, content descriptions, validation messages, empty/error states and notifications use Android resources.
- Provide values/strings.xml as fallback plus values-en and values-my resources.
- Do not translate database enum identifiers or stable persisted keys; map them to localized labels at presentation.
- Verify Burmese font rendering, line wrapping, date/number formatting, plural forms and accessibility labels.
- Language change must persist and take effect predictably without corrupting form state.

## Backup format
- Versioned archive with manifest, database snapshot and all referenced attachments.
- Manifest records app backup format version, database schema version, creation timestamp, locale-independent metadata, file paths, sizes and SHA-256 checksums.
- Reject path traversal, duplicate normalized paths, unexpected files, oversized entries and checksum mismatches.
- Never include signing keys, API keys, credentials or private runtime secrets.

## Restore safety
1. Read archive into a staging area; do not touch live DB.
2. Validate archive structure, supported versions, file sizes, checksums and attachment references.
3. Validate database integrity and foreign keys against a temporary database.
4. Apply only explicitly supported migrations in staging.
5. Show the user the backup date, farm identity/context and replacement impact.
6. Require explicit confirmation before replacing live data.
7. Keep a recoverable pre-restore snapshot until successful reopen and verification.
8. Replace atomically where platform/filesystem semantics permit; otherwise use a journaled safe swap and recovery marker.
9. On any failure, retain the original live database and provide a clear error.
10. Verify Room opens the restored DB and core queries succeed before declaring success.

## Acceptance
- Backup round-trip preserves business rows and attachment hashes.
- Corrupt manifest, checksum mismatch, unsupported schema, missing attachment, traversal path and malformed DB are rejected.
- Failed restore leaves the live database unchanged.
- Large backups do not require loading the entire archive into memory.
- Restore and backup operations show progress, cancellation behavior and actionable errors.
