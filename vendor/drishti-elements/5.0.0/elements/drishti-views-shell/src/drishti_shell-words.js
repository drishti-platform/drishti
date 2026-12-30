/*
 * Drishti Elements
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY.
 *
 * This file is the proprietary property of Ashutosh Sinha.
 * Copying, use, modification or distribution of this file, via any medium,
 * is not permitted except with the express prior written permission of the
 * copyright holder.
 *
 * See the LICENSE file in the root of this repository.
 */
/* The words of the shell part (the page chrome), added to the painter's words when the part loads; a host's options.messages still wins. Nothing here names a
   product: the brand, the menus and their items are the host's shell model. */
import { LAZY_MESSAGES } from '../../drishti-views-core/src/drishti_index.js';

/** The words registered. */
export const SHELL_WORDS = Object.assign(LAZY_MESSAGES, {
  shSkip: 'Skip to content',
  shHome: '{product} home',
  shCommand: 'Command',
  shSuggestions: 'Suggestions',
  shFind: 'Search everything (Alt+K)',
  shDate: 'Business date',
  shDateLive: 'Live: the current business date ({calendar} calendar), streaming',
  shDatePast: 'A picked business date: a static snapshot',
  shDateNote: 'Not a business day on the {calendar} calendar',
  shKnown: 'Known at',
  shKnownTip: 'Known at: time travel',
  shKnownClear: 'Clear known at',
  shLiveOn: 'Live updates on — click to pause',
  shLiveOff: 'Live updates paused — click to resume',
  shMain: 'Main',
  shPublic: 'Primary',
  shServers: 'Work with server',
  shServerTip: 'Server: {name} ({url})',
  shAllServers: 'All servers…',
  shApprovals: 'Approvals waiting for you',
  shBell: 'Inbox and alerts',
  shBellTip: 'Inbox and alerts (Alt+I)',
  shPacks: 'Packs shown',
  shPacksTip: 'Packs shown: {names}',
  shPacksHead: 'Show these packs',
  shAll: 'all',
  shNone: 'none',
  shApply: 'Apply',
  shTheme: 'Choose theme',
  shAccount: '{name}: account menu',
  shSignOut: 'Sign out',
  shSignIn: 'Sign in',
  shSignInOff: 'Sign-in is off on this server',
  shSignInHelp: 'How to turn it on',
  shEnter: 'Open',
  shSections: 'Sections',
  shRail: 'Section',
  shKeys: 'Keys',
  shKeysTip: 'The keys of this screen',
  shRailKeys: 'Keys on this screen (?)',
  shCrumbs: 'Breadcrumb',
  shTools: 'Page tools',
  shDismiss: 'Close',
  shSure: 'Run {label}?',
  shYes: 'Yes',
  shNo: 'No',
  shPrinted: 'Business date {date}'
});
