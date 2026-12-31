<!--
  Drishti Elements

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY.

  This file is the proprietary property of Ashutosh Sinha.
  Copying, use, modification or distribution of this file, via any medium,
  is not permitted except with the express prior written permission of the
  copyright holder.

  See the LICENSE file in the root of this repository.
-->
# Accessibility conformance report

**Self-assessed** against WCAG 2.2, levels A and AA. No outside auditor has reviewed it, and no screen reader (NVDA, JAWS, VoiceOver) has been
run against these libraries. It is not a VPAT. It says what the automated tests check and what they do not.

## What is tested

| Area | Test | What it shows |
|---|---|---|
| Rules a tool can decide | `tests/test_elements_a11y_browser.py`: axe-core 4.10.2, rules tagged WCAG 2.0, 2.1, 2.2 A and AA, on every playground demo of the gallery (dark and light) and on the libraries, reference, host example and minimal pages | names, roles, ARIA validity, contrast of drawn text, form labels, as far as a tool can decide them |
| Grid by keyboard | `tests/test_elements_semantics_browser.py` | role and name, row count, column headers, the focused cell announced with its column, the cell menu opened by Shift+F10, closed by Escape, focus returned |
| Form by keyboard | same | every control has a name; a wrong entry is marked invalid, its message tied to the field, an alert raised |
| Dialog by keyboard | same | role and name, focus moves in and stays in, a missing reason is said, Escape closes, focus returns to what opened it |
| More controls by keyboard | `tests/test_elements_inputs_more_browser.py` | the number input as a spin button (value, bounds and value text; Up, Down, Page keys, Home, End; a wrong entry marked invalid with its message tied), the slider and the range slider (each thumb's value, bounds and text; arrows, Page keys, Home, End; thumbs never cross), the masked input's described shape and incomplete message, the tags input's list and remove buttons by keyboard with additions and removals announced, the accordion's headings and regions (Up, Down, Home, End; a disabled section skipped), the wizard's current step and the focus on a new step's heading, a refusal raised as an alert; every form-associated input submitted, refused when required and empty or wrong, reset and turned off by a fieldset |
| Right to left | `tests/test_elements_rtl_browser.py`, `tests/test_elements_grid_words_browser.py` | a form and a dialog mirror; no physical side in the stylesheets; the grid flows from the right |
| More contrast | `tests/test_elements_rtl_browser.py` | muted and faint text become the ink colour |

## By principle

| Principle | Position |
|---|---|
| Perceivable | Text alternatives, roles and contrast as far as axe decides them. Charts, maps and graphs offer their figures as tables; this is not tested for every kind. |
| Operable | Keyboard paths scripted for the grid, a form, a dialog and the controls of drishti-inputs-more (results below). Other components have their keys documented in the gallery but no scripted pass. Target size, dragging alternatives and focus not obscured (2.4.11, 2.5.7, 2.5.8) are not tested. |
| Understandable | Errors are named and tied to fields in forms. Labels can be said in another language; the page's `lang` attribute is the host's to set. |
| Robust | Name, role and value checked by axe and the semantics tests, not with assistive technology. |

## Not covered

- Real screen readers, screen magnification, voice control and switch devices.
- axe's "incomplete" results (what it cannot decide), and content a host passes in.
- Reflow at 320 px and text spacing for every component (1.4.10, 1.4.12); charts and canvas drawings by keyboard beyond their table view.
- Safari (WebKit).

## High contrast

The theme `contrast` reads at 7:1 or more (AAA) for text and 3:1 or more for lines and marks, tints and fixed colours included.
`tests/test_elements_contrast.py` and `tests/test_elements_contrast_tokens.py` compute the pairs from the token values; no page has been run
through axe under this theme.

## Results

Browsers: [POLICY.md](POLICY.md#browsers).

- **Chromium:** the keyboard and screen-reader semantics, right-to-left, more-contrast and axe tests pass; axe has no open finding. The code
  editor's scroll box is excluded from the run (it is scrolled with the text cursor).
- **Firefox:** the same tests pass, but for one touch-screen test of the tree grid, which needs a browser feature only Chromium offers (emulating
  a touch screen on a live page) and is marked with that reason. The census comparison with the recorded pages is a Chromium measurement (style and boxes differ by engine) and is
  marked the same way; its two-run stability test runs on Firefox too. In Firefox the playground's error message does not name the line; the code
  runs and the error is shown.
- **WebKit:** not tested.
- **drishti-inputs-more** (number input, slider, masked input, tags input, accordion, wizard): its keyboard tests and its gallery pages under axe
  exist; no result is recorded for them on any engine.
