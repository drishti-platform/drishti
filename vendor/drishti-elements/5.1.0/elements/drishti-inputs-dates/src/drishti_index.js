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
/* drishti-inputs-dates: business-date pickers keyed by holiday calendars (T-1, month-end, typed dates), a date-range picker with presets, and the time and
   date-and-time pickers. */
export { CALENDAR_RULES, easterSunday, ruleDate, HolidayCalendar, defineCalendar, calendar, DATE_PRESETS, resolvePreset, parseDateInput, monthGrid,
  shiftDate } from './drishti_calendar.js';
export { CalendarView, DatePicker } from './drishti_date-picker.js';
export { DateRangePicker } from './drishti_date-range.js';
export { parseTime, parseDateTime, timeSlots, TimePicker, DateTimePicker } from './drishti_time-picker.js';
import { registerInputElements, installInputElements } from '../../drishti-inputs-core/src/drishti_index.js';
import { DatePicker } from './drishti_date-picker.js';
import { DateRangePicker } from './drishti_date-range.js';
import { TimePicker, DateTimePicker } from './drishti_time-picker.js';

const OWN = registerInputElements({ 'drishti-date': DatePicker, 'drishti-date-range': DateRangePicker, 'drishti-time': TimePicker, 'drishti-datetime': DateTimePicker },
  { always: ['drishti-date'], form: ['drishti-date', 'drishti-date-range', 'drishti-time', 'drishti-datetime'] });

/**
 * Starts drishti-inputs-dates in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { installInputElements(root, OWN); }
