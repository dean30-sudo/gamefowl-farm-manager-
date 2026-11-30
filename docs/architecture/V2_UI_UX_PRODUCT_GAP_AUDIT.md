# GFM v2 UI/UX and Product-Scope Gap Audit

**Date:** 2026-11-30  
**Source:** Uploaded complete v2.0.2 archive only  
**Status:** Static source inspection; no device screenshot or runtime test.

## Objective

Identify visible product and UX gaps in the complete source baseline while v3 source recovery remains incomplete.

## Verified observations

### Navigation and information architecture

- Five top-level destinations: Home, Birds, Breeding, Hatch, More.
- Health, Feeding/Inventory, and Reports are nested under More.
- The top app bar uses the generic title `Gamefowl Farm Manager` on all top-level screens; only nested routes have distinct titles.
- The More screen currently exposes Health & Vaccination, Feeding & Inventory, Read-only Reports, Appearance, local operator selection, and an Offline data note.
- The visible More screen does not expose a working backup/restore workflow. It displays a warning that backup/restore requires a verified encrypted package.

### Localization

- The archive has only `app/src/main/res/values/strings.xml` and `themes.xml`.
- `strings.xml` contains only `app_name`.
- No `values-my` or `values-en` resource directory is present in the archive.
- Screen labels, dialogs, helper text, and navigation labels are mostly hard-coded English Compose strings.

**Impact:** Burmese/English language selection and complete localization are not implemented in this source snapshot.

### Visual system

- The source defines a considered visual palette: forest greens, ivory/parchment surfaces, moss dark surfaces, restrained brass accents, and semantic status colors.
- Spacing tokens and 8/12/16 dp radii are present.
- A shared component file provides cards, section headers, dropdown selectors, and status text.
- The visual token foundation exists, but no screenshots or device rendering evidence were supplied; actual premium visual quality, density, typography hierarchy, motion, responsive layout and cross-screen consistency cannot be certified from tokens alone.

### Product completeness and accessibility

The source reports and static inspection leave the following unverified or incomplete:
- Encrypted backup/restore, integrity validation, pre-restore backup, atomic activation and rollback.
- Burmese localization and language selection.
- TalkBack/content descriptions, keyboard navigation, font scaling, contrast and touch-target checks.
- Loading, empty, recoverable error and retry-state coverage across all screens.
- Device-based UI and visual acceptance.
- Complete Hatch assignment/outcome workflows and explicit chick creation evidence.
- Full multi-farm data isolation/integrity.

## Priority recommendations

1. **P0 — Source integrity:** recover exact v3 database/repository source before changing the app source.
2. **P1 — Localization foundation:** replace user-facing hard-coded strings with resources; add Burmese and English resource sets and language selection.
3. **P1 — Recovery safety:** implement and test a versioned encrypted backup package with manifest/checksum, attachment inclusion, staged validation, pre-restore backup and rollback.
4. **P1 — Accessibility/state completeness:** audit all eight screens for semantics, 48dp targets, scalable typography, contrast and explicit loading/empty/error/retry states.
5. **P2 — Premium consistency:** define per-screen title/subtitle patterns, navigation labels, card hierarchy, spacing, iconography and form/dialog patterns; validate with screenshots on a real device.
6. **P2 — Scope clarity:** keep Finance excluded, Feeding observation-only, Reports read-only and all operations offline-first.

## Status and limitations

- This is a static review of the uploaded v2 source, not the later v3 handoff.
- No code was changed.
- No Android build, app launch, screenshot, TalkBack or device test was performed in this session.
- Do not treat the design tokens as proof of premium UX acceptance.
