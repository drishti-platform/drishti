<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  This file is the confidential and proprietary property of Ashutosh Sinha.
  Unauthorised copying, use, modification, distribution or disclosure of this
  file, via any medium, is strictly prohibited except with the express prior
  written permission of the copyright holder.

  See the LICENSE file in the root of this repository for the full terms.
-->

# Hot memory: Admin > Caches tab mock-ups

Two screens, self-contained HTML (open in a browser; `#light` for the light theme). Sample figures only. Owner picks one; then the tab is built (plan step H11).

- `A-tiers-and-grid.html`: four tier/freshness cards on top, then ONE filterable grid of entries (module, target, date, variant, tier, size, leases, stamps, pin), schedules and health below. Fast for admins who think in rows.
- `B-by-date-matrix.html`: a memory bar, then the newest 15 business dates as a resident/mapped matrix with pins; a detail drawer per date lists targets and variants and holds the actions. Fast for admins who think in dates.

**Owner pick (2026-12-17): A, plus B's memory bar (used against budget) at the top above the tier cards. B's date matrix is not built.** Built as `/admin/caches/hot` (Admin > Caches > Hot memory): `drishti-console/web/templates/admin/caches_hot.html`, `drishti_admin-hot.js`, `drishti_admin-hot.css`.

## Build checklist (after the pick)

- [ ] Tab "Hot memory" in Admin > Caches (Elements grid for the entries; no bespoke widget: stop rule).
- [ ] Data only from `GET /api/v1/admin/hot` (status, filters module/target/date/variant), `/schedules`, `/health`; actions only `POST /load` (`at` = schedule), `/pin`, `/unpin`, `DELETE` (filter or `all=true`). Nothing the API does not offer.
- [ ] Admin role only; every action shows the audit result; refusals shown in the server's words.
- [ ] Variant column (base shown as "base"); pin and delete act on the whole date.
- [ ] Tier budgets from status (residentBytes, mappedBytes, diskBytes) against `drishti.hot.*` limits; freshness from each stamp (asOf, refreshedAt, checkedAt).
- [ ] Redraw rate capped, newest values (live-data rule); empty state when hot memory is off or health is DOWN.
- [ ] Dark and light themes, phone width, keyboard operable, static asset names `drishti_*`.
- [ ] One browser test (ON lane): list, pin, unpin, delete with a variant; docs and screenshots updated.
