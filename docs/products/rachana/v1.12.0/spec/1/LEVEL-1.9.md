<!-- Copyright (c) 2026 Ashutosh Sinha. Specification licence: ../../LICENSE-SPEC.md. -->
# The Rachana specification, `rachana: 1`: language level 1.9, clearer names for seven grid layout words

**Normative.** This file is part of [the Rachana specification](SPEC.md): section 2.17 of its document model, kept in a file of its own so that
each file stays readable. Every convention, section number and code of SPEC.md holds here.

### 2.17 Level 1.9: clearer names for seven grid layout words [since 1.9]

Level 1.9 gives seven of the layout words of a grid or live panel (2.15.11) names that say what they do. It adds names only: each new name means
exactly what the key it renames meant, with the same values and the same rules (a partner it needs, the words it takes).

| Earlier spelling (1.7) | Name from 1.9 | Where |
|---|---|---|
| `columnGroupShow` | `showWhen` | a column |
| `lockPosition` | `fixedPlace` | a column |
| `lockPinned` | `fixedPin` | a column |
| `floatingFilters` | `filterRow` | the panel |
| `statusPanels` | `statusItems` | the panel |
| `sideBar` | `sidePanel` | the panel |
| `grandTotalRow` | `grandTotalAt` | the panel |

- **The earlier spellings stay valid at every level.** A Sutra of level 1.0 to 1.8 compiles as before, byte for byte, and says nothing about them.
- **At 1.9 an earlier spelling is a warning**, `RCH-2049`, naming the new key; the Sutra loads and gives the same view as with the new name.
- **Both spellings of one key written** on the same column or panel is `RCH-2050`: write the new name only.
- **A new name below 1.9** is `RCH-2008`, with the usual words (2.1 rule 4).
- Removing an earlier spelling needs a language level that says so; none does yet.

#### 2.17.1 ViewModel contract 1.9 [since 1.9]

A Sutra of level 1.9 gives the view the new names (`GridColumn.showWhen`, `fixedPlace`, `fixedPin`; `Grid.filterRow`, `statusItems`, `sidePanel`,
`grandTotalAt`), whichever spelling it wrote; the stamp is 1.9 only when a view carries one of them. A Sutra below 1.9 gives the names of 1.7, as before.

A painter of contract 1.7 or 1.8 gets the same words under their names of 1.7, never refused: the view it gets is the view a Sutra of level 1.8
writing the earlier spellings gives (a conformance case holds both). A painter of contract 1.6 gets none of them (the cut of contract 1.7, 2.15.11).
