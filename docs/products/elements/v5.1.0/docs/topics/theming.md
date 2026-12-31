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
# Theming

Every colour, size, radius, layer and duration of every component is a CSS custom property, a **design token**. Change tokens and every
component follows, charts included. There are no class overrides to chase.

## Pick a theme

Load `css/drishti_tokens.css` and set `data-theme` on `<html>`, for example `light` or `terminal` (the default, dark). Each theme's name,
label and light-or-dark mode is in `themes/drishti-themes.json` of the release; read it rather than keeping your own list. Without the
attribute you get the default, or the light theme when the reader's system prefers light.

The `contrast` theme is for readers who need strong contrast: black grounds, white text and lines, one yellow accent, no soft greys,
gradients or shadows, a thick focus ring, and text at 7:1 or more on every ground. It is chosen like any other theme. The system's forced
colours still win over it.

To switch at run time, or to fix one theme, use:

```js
Drishti.theme.set('light');
Drishti.theme.themes();                       // [{ name, scheme }]
document.addEventListener('drishti:theme', (e) => console.log(e.detail.theme));
```

```html
<button type="button" data-theme-choice="simple">Simple</button>
```

For no flash on first paint add `themes/drishti-theme-boot.js` in the `<head>` (an ordinary script file, so a strict content security policy allows it).
The choice order is: an explicit pick now, the host's `data-user-theme`, the pick the browser kept, `data-default-theme`, the sheet's default.
`Drishti.theme.onThemeSaved(fn)` lets your server keep the preference. A theme you never switch can be one sheet, `themes/drishti-theme-<name>.css`;
it holds that theme's rules alone, so a page that switches themes loads the token sheet.

## Brand it

Load your sheet after the token sheet and set only the tokens you change, on `:root` for the page or on any element for one part of it.

```css
:root {
  --d-accent: #0a7d5a;        /* buttons, emphasis, the selected cell */
  --d-on-accent: #ffffff;     /* text on it */
  --d-font-sans: system-ui, sans-serif;
}
.my-sidebar { --d-surface: #f4f6f8; }
```

Keep text readable on its ground: at least 4.5:1 (WCAG AA). Check your overrides in both a light and a dark theme.

## Density

`comfortable`, `compact` or `terminal`: set each component's `density` option, or `data-density` on an ancestor.

```html
<section data-density="compact"> ... </section>
```

## One grid's look

The grid's `theme` option changes one grid (`spacing`, `fontSize`, `rowLine`, `columnLine`, `stripe`, `hover`, `accent` and others). Colour cells
from their data with `cellRules`, `rowRules`, `cellClass`, `cellStyle`, `chips` and `conditionalFormats`.

## Token reference

The families of tokens are below. Every token with its value per theme is in the [token reference](../TOKENS.md).

| Family | Names | What they hold |
|---|---|---|
| Theme colours | `--d-bg`, `--d-surface`, `--d-accent`, `--d-bad`, `--d-fill`, `--d-grad-*`, `--d-nav-*` ... | one set per theme |
| Fixed colours | `--d-on-color`, `--d-paper`, `--d-on-band`, `--d-band-*`, `--d-scrim*`, `--d-swatch-*` | the same in every theme |
| Elevation | `--d-shadow`, `--d-elev-*` | shadows by role (paper, raised, pop, menu, dialog, drawer ...) |
| Type | `--d-fs-<px>`, `--d-fs-em-<percent>`, `--d-fs-display-<n>`, `--d-font-sans` | text sizes and fonts |
| Spacing | `--d-sp-<px>`, `--d-space-xs` to `--d-space-xl` | padding, margin and gaps |
| Radius | `--d-radius`, `--d-radius-<px>`, `--d-radius-pill`, `--d-radius-control` | corners |
| Layers | `--d-z-bar` to `--d-z-confirm` | stacking order of what floats over the page |
| Breakpoints | `--d-bp-*` | the widths an `@media` may use (repeat the number, as a media query cannot read a property) |
| Densities | `--d-density-data-*`, `--d-density-control-*` | base text of the three densities |
| Motion | `--d-dur-fast`, `--d-dur-base`, `--d-dur-slow`, `--d-dur-shimmer`, `--d-ease` | all durations are 0 under `prefers-reduced-motion` |

Components that draw something also carry print and forced-colours (high contrast) rules.

## The theme in a page

Every colour, size, radius, layer and density of every component is a CSS custom property of drishti-kernel's token set. The one file is
`css/drishti_tokens.css`; `python3 tools/elements/build.py` writes the themes' table of drishti-kernel (`drishti_theme-table.js`) from it, and
`tools/elements/dist.py` writes one complete sheet per theme to `themes/`.

#### The tokens

| Family | Tokens | What they hold |
|---|---|---|
| Theme colours | `--d-bg` ... `--d-bad`, `--d-fill`, `--d-grad-*`, `--d-nav-*` | one block per theme (`data-theme` on `<html>`), the light fallback, and the print palette last; text colours read at 4.5:1 on every ground |
| Fixed colours | `--d-on-color`, `--d-paper`, `--d-on-band`, `--d-band-*`, `--d-scrim*`, `--d-swatch-*` | the same in every theme: white labels on coloured fills, scrims under dialogs, a theme menu's swatches |
| Elevation | `--d-shadow` (per theme), `--d-elev-*` | shadows by role: paper, raised, bar, pop, toast, panel, list, menu, sheet, dialog, drawer |
| Type | `--d-fs-<px>`, `--d-fs-em-<percent>`, `--d-fs-display-<n>` | absolute steps written in px (a component draws the same size whatever the host page's root text size), relative steps, fluid display sizes |
| Spacing | `--d-sp-<px>`, `--d-space-xs` ... `--d-space-xl` | padding, margin and gap steps |
| Radius | `--d-radius`, `--d-radius-<px>`, `--d-radius-pill`, `--d-radius-control` | corner radii (`--d-radius-control`: buttons and text inputs; a pill, 6px in Simple and Simple dark) |
| Layers | `--d-z-bar` ... `--d-z-confirm` | the stacking order of what floats over the page |
| Breakpoints | `--d-bp-*` | the only widths an `@media` may use (a media query cannot read a custom property, so it repeats the number) |
| Densities | `--d-density-data-*`, `--d-density-control-*` | the base text of the three densities (comfortable, compact, terminal) for data (grid, chart) and controls (inputs) |
| Motion | `--d-dur-fast`, `--d-dur-base`, `--d-dur-slow`, `--d-dur-shimmer`, `--d-ease` | `prefers-reduced-motion` sets every duration to 0 |

Components that draw something carry a `@media print` block and a `@media (forced-colors: active)` block.

#### Choosing a theme

- **Every theme, switched at run time**: load `css/drishti_tokens.css` and set `data-theme` on `<html>`: `terminal` (the default, dark), `light`,
  `blue`, `green`, `wallstreet`, `crimson`, `crimson-dark`, `terminal-green`, `terminal-crimson`, `terminal-blue`, `simple` (light) or `simple-dark` (flat, one blue accent, hairlines; chart colours `--d-series-1..8`). The list of themes is generated from the sheet: `themes/drishti-themes.json` in the release tree (`elements/drishti-kernel/drishti_themes.json` in the repository) (id, label, light or dark, menu order); a host reads it instead of keeping a list. Without the attribute the default
  theme is used, and the light one when the reader's system prefers light. `Drishti.elements.kernel.setTheme('light')` does the same from code.
- **One theme, fixed**: `themes/drishti-theme-<name>.css`, or `python3 tools/elements/cli.py pack --theme <name>` (`dark` and `light` name the
  default dark and the first light theme): every token on `:root`, no attribute needed.

#### Switching themes: Elements owns it

A host page only includes Elements; it never writes `data-theme` itself.

- **First paint, no flash**: `<script src=".../themes/drishti-theme-boot.js">` in the `<head>` (generated from the theme list; no inline script, so a strict
  CSP allows it) puts the theme in force. The page may carry the person's saved preference as `data-user-theme="<name>"` and its default as
  `data-default-theme="<name>"` on `<html>`; `data-bs-theme` on `<html>` (Bootstrap's colour modes) is kept true when the host has it.
- **One rule** (`Drishti.theme.choose()`, `chooseTheme()`): an explicit pick now, else the host's preference (`data-user-theme`), else the pick this
  browser kept (`localStorage` `drishti.theme`), else the host's default (`data-default-theme`), else the sheet's default.
- **The menu**: any element with `data-theme-choice="<name>"` switches the theme when pressed (the entry of the theme in force is marked `active` and
  `aria-pressed`); from code, `Drishti.theme.set('simple')` (or `setTheme`).
- **One event**: `drishti:theme` on `document`, detail `{theme, scheme}`, whoever switched.
- **One optional hook**: `Drishti.theme.onThemeSaved(function (name) { ... })` (or `onThemeSaved`): called after a person picked a theme (never at page load),
  so the host can keep the preference for the person (the console calls its settings API; a returned promise that rejects is ignored, the browser still
  remembers the pick).

#### Your own theme

An override after the sheet: set the tokens you change, on `:root` for the whole page or on any element for one part of it. The components follow
at once, charts included.

```css
:root {
  --d-accent: #0a7d5a;          /* buttons, emphasis, the selected cell */
  --d-on-accent: #ffffff;       /* text on it */
  --d-font-sans: "Inter", system-ui, sans-serif;
}
.my-sidebar { --d-surface: #f4f6f8; }   /* one region only */
```

Keep text tokens readable on their grounds (4.5:1, WCAG AA). The density (`comfortable`, `compact`, `terminal`) is each component's `density`
option or `data-density` on an ancestor.
