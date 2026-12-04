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
/* The icon set of the pages part: the 89 names of Rachana's closed set (rachana.lang.json, "icons"), each a line drawing on a 24 by 24 grid, drawn as an
   aria-hidden SVG that takes the colour of the text beside it. The geometry follows the Feather icon set (MIT, see vendor/VENDOR.md and vendor/icons/LICENSE);
   a name outside the set draws nothing. */
const circle = (x, y, r) => 'M' + (x - r) + ' ' + y + 'a' + r + ' ' + r + ' 0 1 0 ' + 2 * r + ' 0a' + r + ' ' + r + ' 0 1 0 ' + -2 * r + ' 0';
const box = (x, y, w, h, r) => 'M' + (x + r) + ' ' + y + 'h' + (w - 2 * r) + 'a' + r + ' ' + r + ' 0 0 1 ' + r + ' ' + r + 'v' + (h - 2 * r) + 'a' + r + ' ' + r + ' 0 0 1 ' + -r + ' ' + r
  + 'h' + -(w - 2 * r) + 'a' + r + ' ' + r + ' 0 0 1 ' + -r + ' ' + -r + 'v' + -(h - 2 * r) + 'a' + r + ' ' + r + ' 0 0 1 ' + r + ' ' + -r + 'z';
const FILE = 'M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8zM14 2v6h6';
const RING = circle(12, 12, 10);

/** Every icon: its name to its path data. */
export const ICONS = Object.freeze({
  'activity': 'M22 12h-4l-3 9L9 3l-3 9H2',
  'alert-circle': RING + 'M12 8v4M12 16h.01',
  'alert-triangle': 'M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0zM12 9v4M12 17h.01',
  'archive': box(2, 3, 20, 5, 1) + 'M4 8v11a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8M10 12h4',
  'arrow-down': 'M12 5v14M19 12l-7 7-7-7',
  'arrow-left': 'M19 12H5M12 19l-7-7 7-7',
  'arrow-right': 'M5 12h14M12 5l7 7-7 7',
  'arrow-up': 'M12 19V5M5 12l7-7 7 7',
  'bell': 'M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9M13.7 21a2 2 0 0 1-3.4 0',
  'book': 'M4 19.5A2.5 2.5 0 0 1 6.5 17H20V3H6.5A2.5 2.5 0 0 0 4 5.5v14zM20 17v4H6.5A2.5 2.5 0 0 1 4 18.5',
  'bookmark': 'M19 21l-7-5-7 5V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2z',
  'briefcase': box(2, 7, 20, 14, 2) + 'M16 21V5a2 2 0 0 0-2-2h-4a2 2 0 0 0-2 2v16',
  'building': box(4, 2, 16, 20, 2) + 'M9 22v-4h6v4M8 6h.01M12 6h.01M16 6h.01M8 10h.01M12 10h.01M16 10h.01M8 14h.01M12 14h.01M16 14h.01',
  'calendar': box(3, 4, 18, 18, 2) + 'M16 2v4M8 2v4M3 10h18',
  'chart-bar': 'M12 20V10M18 20V4M6 20v-4',
  'chart-line': 'M3 3v18h18M7 15l4-5 4 3 5-7',
  'chart-pie': 'M21.2 15.9A10 10 0 1 1 8 2.8M22 12A10 10 0 0 0 12 2v10z',
  'check': 'M20 6 9 17l-5-5',
  'check-circle': RING + 'M8 12l3 3 5-6',
  'chevron-down': 'M6 9l6 6 6-6',
  'chevron-left': 'M15 18l-6-6 6-6',
  'chevron-right': 'M9 18l6-6-6-6',
  'chevron-up': 'M18 15l-6-6-6 6',
  'clock': RING + 'M12 6v6l4 2',
  'cloud': 'M18 10h-1.3A8 8 0 1 0 9 20h9a5 5 0 0 0 0-10z',
  'code': 'M16 18l6-6-6-6M8 6l-6 6 6 6',
  'copy': box(9, 9, 13, 13, 2) + 'M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1',
  'database': 'M3 5a9 3 0 0 0 18 0 9 3 0 0 0-18 0zM3 5v14a9 3 0 0 0 18 0V5M3 12a9 3 0 0 0 18 0',
  'download': 'M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M7 10l5 5 5-5M12 15V3',
  'edit': 'M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7M18.5 2.5a2.1 2.1 0 0 1 3 3L12 15l-4 1 1-4z',
  'external-link': 'M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6M15 3h6v6M10 14L21 3',
  'eye': 'M1 12s4-8 11-8 11 8 11 8-4 8-11 8S1 12 1 12z' + circle(12, 12, 3),
  'eye-off': 'M17.9 17.9A10.1 10.1 0 0 1 12 20c-7 0-11-8-11-8a18.5 18.5 0 0 1 5.1-5.9M9.9 4.2A9.1 9.1 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.2 3.2M14.1 14.1a3 3 0 1 1-4.2-4.2M1 1l22 22',
  'file': FILE,
  'file-text': FILE + 'M16 13H8M16 17H8M10 9H8',
  'filter': 'M22 3H2l8 9.5V19l4 2v-8.5z',
  'flag': 'M4 15s1-1 4-1 5 2 8 2 4-1 4-1V3s-1 1-4 1-5-2-8-2-4 1-4 1zM4 22v-7',
  'folder': 'M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z',
  'globe': RING + 'M2 12h20M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z',
  'grid': box(3, 3, 18, 18, 2) + 'M3 9h18M3 15h18M9 3v18M15 3v18',
  'help-circle': RING + 'M9.1 9a3 3 0 0 1 5.8 1c0 2-3 3-3 3M12 17h.01',
  'home': 'M3 9l9-7 9 7v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM9 22V12h6v10',
  'image': box(3, 3, 18, 18, 2) + circle(8.5, 8.5, 1.5) + 'M21 15l-5-5L5 21',
  'inbox': 'M22 12h-6l-2 3h-4l-2-3H2M5.5 5.1 2 12v6a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-6l-3.5-6.9A2 2 0 0 0 16.7 4H7.3a2 2 0 0 0-1.8 1.1z',
  'info': RING + 'M12 16v-4M12 8h.01',
  'key': 'M21 2l-2 2m-7.6 7.6a5.5 5.5 0 1 1-7.8 7.8 5.5 5.5 0 0 1 7.8-7.8zm0 0L15.5 7.5m0 0 3 3L22 7l-3-3m-3.5 3.5L19 4',
  'layers': 'M12 2 2 7l10 5 10-5zM2 17l10 5 10-5M2 12l10 5 10-5',
  'link': 'M10 13a5 5 0 0 0 7.5.5l3-3a5 5 0 0 0-7-7l-1.7 1.7M14 11a5 5 0 0 0-7.5-.5l-3 3a5 5 0 0 0 7 7l1.7-1.7',
  'list': 'M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01',
  'lock': box(3, 11, 18, 11, 2) + 'M7 11V7a5 5 0 0 1 10 0v4',
  'log-in': 'M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4M10 17l5-5-5-5M15 12H3',
  'log-out': 'M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4M16 17l5-5-5-5M21 12H9',
  'mail': box(2, 4, 20, 16, 2) + 'M22 7l-10 6L2 7',
  'map': 'M1 6v16l7-4 8 4 7-4V2l-7 4-8-4zM8 2v16M16 6v16',
  'menu': 'M3 12h18M3 6h18M3 18h18',
  'message': 'M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z',
  'minus': 'M5 12h14',
  'more-horizontal': circle(12, 12, 1) + circle(19, 12, 1) + circle(5, 12, 1),
  'more-vertical': circle(12, 12, 1) + circle(12, 5, 1) + circle(12, 19, 1),
  'pause': box(6, 4, 4, 16, 1) + box(14, 4, 4, 16, 1),
  'pencil': 'M17 3a2.8 2.8 0 0 1 4 4L7.5 20.5 2 22l1.5-5.5zM15 5l4 4',
  'pin': 'M12 17v5M9 10.8a2 2 0 0 1-1.1 1.8l-1.8.9A2 2 0 0 0 5 15.2V17h14v-1.8a2 2 0 0 0-1.1-1.8l-1.8-.9A2 2 0 0 1 15 10.8V6a3 3 0 0 0 1-2 1 1 0 0 0-1-1H9a1 1 0 0 0-1 1 3 3 0 0 0 1 2z',
  'play': 'M5 3l14 9-14 9z',
  'plus': 'M12 5v14M5 12h14',
  'power': 'M18.4 6.6a9 9 0 1 1-12.8 0M12 2v10',
  'printer': 'M6 9V2h12v7M6 18H4a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-2M6 14h12v8H6z',
  'redo': 'M21 7v6h-6M3 17a9 9 0 0 1 15-6.7L21 13',
  'refresh': 'M23 4v6h-6M1 20v-6h6M3.5 9a9 9 0 0 1 14.9-3.4L23 10M1 14l4.6 4.4A9 9 0 0 0 20.5 15',
  'save': 'M19 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11l5 5v11a2 2 0 0 1-2 2zM17 21v-8H7v8M7 3v5h8',
  'search': circle(11, 11, 8) + 'M21 21l-4.3-4.3',
  'send': 'M22 2 11 13M22 2l-7 20-4-9-9-4z',
  'server': box(2, 2, 20, 8, 2) + box(2, 14, 20, 8, 2) + 'M6 6h.01M6 18h.01',
  'settings': circle(12, 12, 3) + 'M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 0 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 0 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 0 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 0 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z',
  'share': 'M4 12v8a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8M16 6l-4-4-4 4M12 2v13',
  'shield': 'M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z',
  'star': 'M12 2l3.1 6.3 6.9 1-5 4.9 1.2 6.9L12 17.8 5.8 21.1 7 14.2 2 9.3l6.9-1z',
  'stop': box(5, 5, 14, 14, 2),
  'table': box(3, 3, 18, 18, 2) + 'M3 9h18M3 15h18M12 3v18',
  'tag': 'M20.6 13.4l-7.2 7.2a2 2 0 0 1-2.8 0L2 12V2h10l8.6 8.6a2 2 0 0 1 0 2.8zM7 7h.01',
  'terminal': 'M4 17l6-6-6-6M12 19h8',
  'trash': 'M3 6h18M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2M10 11v6M14 11v6',
  'undo': 'M3 7v6h6M21 17a9 9 0 0 0-15-6.7L3 13',
  'unlock': box(3, 11, 18, 11, 2) + 'M7 11V7a5 5 0 0 1 9.9-1',
  'upload': 'M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M17 8l-5-5-5 5M12 3v12',
  'user': 'M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2' + circle(12, 7, 4),
  'users': 'M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2M23 21v-2a4 4 0 0 0-3-3.9M16 3.1a4 4 0 0 1 0 7.8' + circle(9, 7, 4),
  'x': 'M18 6 6 18M6 6l12 12',
  'x-circle': RING + 'M15 9l-6 6M9 9l6 6',
  'zap': 'M13 2 3 14h9l-1 8 10-12h-9z'
});

/**
 * Draws an icon into an (aria-hidden) slot: an SVG 1em square in the text's colour; a name outside the set removes the slot.
 * @param {HTMLElement} slot
 * @param {string} name
 * @returns {boolean} whether the name is in the set
 */
export function icon(slot, name) {
  const d = Object.prototype.hasOwnProperty.call(ICONS, name) ? ICONS[name] : null;
  if (!d) { slot.remove(); return false; }
  const NS = 'http://www.w3.org/2000/svg', svg = slot.ownerDocument.createElementNS(NS, 'svg'), p = slot.ownerDocument.createElementNS(NS, 'path');
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('width', '16');
  svg.setAttribute('height', '16');
  svg.setAttribute('fill', 'none');
  svg.setAttribute('stroke', 'currentColor');
  svg.setAttribute('stroke-width', '2');
  svg.setAttribute('stroke-linecap', 'round');
  svg.setAttribute('stroke-linejoin', 'round');
  svg.setAttribute('focusable', 'false');
  svg.setAttribute('aria-hidden', 'true');
  p.setAttribute('d', d);
  svg.appendChild(p);
  slot.appendChild(svg);
  slot.setAttribute('data-icon', name);
  return true;
}
