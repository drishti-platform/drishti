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
# Tutorial 28 · The phone top bar

> Commands: Linux and macOS `python3 tools/drishti.py X`; Windows `py -3.13 tools\drishti.py X` (same arguments).

On a phone the console's top bar is one slim row, and everything else (the menus, the business date, the theme, search and your account) drops down in two sheets. This tutorial walks the bar on a narrow window, with the keyboard and with a finger.

## Time to complete

About 10 minutes.

## Before you start

- [Tutorial 1, steps 1 and 2](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on) done: a running server and console, signed in.
- A narrow window: a phone, or a desktop browser window made 640 pixels wide or narrower (the bar changes at 640 pixels; wider windows keep the desktop bar).

## What you will learn

- what the one row holds and what each sheet holds;
- how to go to a page, pause live updates and move to the previous business day from a phone;
- the keys that close a sheet and keep the focus in it.

## Step 1 · Read the row

**In the UI.** Open `/t` (the terminal) in the narrow window. The top bar is one row, 52 pixels high: the menu button at the left; the page you are on (`Views › Terminal`) with a second line (`Live · 2026-12-11`); a **Live** chip; the more button (three dots).

![The phone top bar at 390 pixels: the menu button, Views › Terminal with Live · 2026-12-11 under it, the Live chip and the more button](img/t28-bar/01-the-row.jpg)

*The one row, in the Simple theme at 390 pixels.*

**You should see** only that row; the five desktop menus are not in it. **On the command line** there is nothing to run: the bar is drawn by the console. **YAML:** none; the bar has no setting (it changes at 640 pixels by itself).

## Step 2 · Go to a page

**In the UI.** Tap the menu button. A sheet opens under the bar with every menu as a heading and its items in 44 pixel rows; the page you are on is marked, and the rest of the page is dimmed under a scrim. Tap **Pivot**.

![The navigation sheet: the Views menu as a heading with its items in tall rows, Terminal marked as the current page, the rest of the page dimmed under a scrim](img/t28-bar/02-navigation-sheet.jpg)

*The navigation sheet: the menu's items in 44 pixel rows, the current page marked, the page behind it dimmed.*

**You should see** the Pivot page, the sheet closed and the title line saying `Views › Pivot`.

**From the command line:** none; the menu's items are the functions your role and lens may open ([Admin → Functions](../guides/ADMIN_GUIDE.md) switches a mnemonic for the site). **YAML:** none; this step only reads.

## Step 3 · Pause live updates

**In the UI.** Tap the **Live** chip: it is a link, and the page reloads with live updates paused; the chip now says **Paused** and the second line says `As of ...`. Tap it again to resume.

**You should see** the chip change between *Live* and *Paused* (its accessible name says which and what a tap does). While live, a page redraws at most four times a second and always with the newest values; paused, it draws nothing new.

**From the command line:** none. **YAML:** none; the choice is yours and is kept with your own settings.

## Step 4 · Choose a business day, the theme and search

The **`>` button** beside the menu button opens the command line: the same one as on the desktop bar, with the keyboard's Go key running the command (`TRD 1000015`).

**In the UI.** Tap the more button. The second sheet holds the **As of** date with **Go** and **Previous day**, one button per theme, **Search**, and your name with *My account*, *Settings* and *Sign out* (when sign-in is on). Tap **Previous day**: the page opens for the business day before the picked one (a weekend or a holiday is rolled back by the server). Open the sheet again and tap a theme: the page changes theme at once.

![The more sheet: the As of date with Go and Previous day, one button per theme, Search, and the account with My account, Settings and Sign out](img/t28-bar/03-more-sheet.jpg)

*The more sheet: the business day, the themes, Search and the account.*

**From the command line:** the bar itself has none; the same entity on a past business day is `python3 tools/drishti.py view get <kind>/<id> --date YYYY-MM-DD`. **YAML:** none.

**You should see** the as-of line change to the earlier day, and the Live chip say **Paused**: a past day is not live ([Business dates](../guides/USER_GUIDE.md#business-dates-live-or-a-day-in-the-past)).

## Step 5 · Close a sheet, with a finger and with keys

**In the UI.** Open a sheet. Tap the scrim: it closes. Open it again and press `Esc` on a keyboard: it closes. In both cases the focus is back on the button you used. Open it again and press `Tab` repeatedly: the focus goes through the sheet's controls, then the button that opened it, and round again; it never leaves for the page behind.

**From the command line:** none. **YAML:** none; this step only reads.

**You should see** the button's state change: an open sheet's button is announced as *expanded*, a closed one's as *collapsed*. Widen the window past 640 pixels with a sheet open: the sheet closes and the desktop bar returns.

## Next steps

- [On a phone](../guides/USER_GUIDE.md#on-a-phone) in the user guide: the tiers of a page's panels, *More on this page*, *Show everything*.
- [The top bar](../guides/USER_GUIDE.md#the-top-bar) on a desktop.

## If something goes wrong

| You see | Because | Do |
|---|---|---|
| the desktop bar on a phone | the window is wider than 640 pixels, or *Show everything* is on | narrow the window; choose *Phone view* |
| *Previous day* does nothing | the date is at the earliest day the data has | pick a later day and try again |
| no *Sign out* in the more sheet | sign-in is off on this server | turn sign-in on ([Tutorial 1](01-first-15-minutes.md)) |
