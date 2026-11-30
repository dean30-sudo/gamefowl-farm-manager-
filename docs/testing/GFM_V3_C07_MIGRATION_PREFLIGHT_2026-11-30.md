# GFM v3 C-07 Migration Preflight Verification

Date: 2026-11-30

## Objective
Check the preflight query used by `GfmMigrations.MIGRATION_2_3` against the recovered full v2 SQL schema before any migration DDL is applied.

## Checks executed
Using the full `gfm_schema_v2.sql` asset in a fresh SQLite database:
1. Existing v2-style approved case with its repository-created successor event and historical approval-summary reason — accepted by preflight.
2. Approved case with no successor event — rejected by preflight.
3. Approved case with a successor event whose status differs from the case's proposed status — rejected by preflight.

## Result
**PASS — 3/3 preflight scenarios.**

The preflight deliberately does not require the existing event reason to equal the original request reason because the recovered v2 repository rewrote that reason when approving a case. New v3 approvals preserve the original request reason through the database trigger.

## Scope
SQLite query-level validation only. It does not compile the Kotlin migration, exercise Room's identity-hash validation, or run Android instrumentation.
