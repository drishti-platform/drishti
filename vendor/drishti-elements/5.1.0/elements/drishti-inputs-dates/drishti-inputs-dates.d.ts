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
/* drishti-inputs-dates 5.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** A calendar day as ISO text, yyyy-mm-dd ("2026-11-06"): what a date field holds and sends (a Sutra's `date` state takes it as it is). */
export type IsoDate = string;
/** A holiday rule. One of: {fixed: 'MM-DD', roll}, {nth, weekday, month} (nth -1: the last), {before: 'MM-DD', weekday} (the weekday strictly before a day: Victoria Day), {easter: offset} (days from Easter Sunday: -2 Good Friday, 1 Easter Monday). roll for a fixed day on a weekend: 'nearest' (Saturday to Friday, Sunday to Monday), 'monday' (to the next Monday, or Tuesday when Monday is taken), 'none'. from and to bound the years the rule holds. */
export interface HolidayRule {
  name: string;
  fixed?: string;
  roll?: ('nearest' | 'monday' | 'none');
  nth?: number;
  weekday?: number;
  month?: number;
  before?: string;
  easter?: number;
  from?: number;
  to?: number;
}
/** What a date field sends when its date changes. */
export interface DateChange {
  value: IsoDate | null;
}
export interface DatePickerOptions {
  value?: IsoDate;
  calendar?: (string | HolidayCalendar);
  asOf?: string;
  businessOnly?: boolean;
  min?: string;
  max?: string;
  format?: string;
  weekStart?: number;
  shortcuts?: boolean;
  required?: boolean;
  label?: string;
  placeholder?: string;
}
export interface DateRange {
  from?: IsoDate | null;
  to?: IsoDate | null;
  preset?: string | null;
}
/** What a date range field sends when its range changes: both ends, or null when it was cleared. */
export type DateRangeChange = { from: IsoDate; to: IsoDate } | null;
export interface DateRangeOptions {
  value?: (DateRange | string);
  calendar?: (string | HolidayCalendar);
  asOf?: string;
  presets?: (boolean | ((string | { id: string; label: string; from: string; to: string }))[]);
  businessOnly?: boolean;
  min?: string;
  max?: string;
  maxDays?: number;
  openEnded?: boolean;
  weekStart?: number;
  label?: string;
}
export interface TimePickerOptions {
  value?: string;
  step?: number;
  min?: string;
  max?: string;
  required?: boolean;
  label?: string;
  placeholder?: string;
}
export interface DateTimePickerOptions {
  value?: string;
  timeZone?: string;
  step?: number;
  calendar?: (string | HolidayCalendar);
  businessOnly?: boolean;
  min?: string;
  max?: string;
  required?: boolean;
  label?: string;
}
/** The bundled market calendars as rules (illustrative; a site's own calendars replace them through defineCalendar). */
export declare const CALENDAR_RULES: any;
/** Easter Sunday of a year (the Gregorian computus). */
export declare function easterSunday(y: number): string;
/** The day a rule falls on in a year (null when it does not hold that year). */
export declare function ruleDate(r: HolidayRule, y: number): string | null;
/** A business calendar: its weekend, its holidays (from rules and from dates), and the business dates asked of it. */
export declare class HolidayCalendar {
  constructor(o?: { name: string; rules: HolidayRule[]; dates: ((string | { date: string; name: string }))[]; weekend: number[] });
  /** The holidays of a year in order, each with its name. */
  holidays(y: number): { date: string; name: string }[];
  /** A holiday's name, or null when the day is not a holiday (weekends are not holidays). */
  holidayName(v: any): string | null;
  /** Whether a day is a business day: not a weekend day and not a holiday. */
  isBusinessDay(v: any): boolean;
  /** Whether a day is a weekend day of this calendar. */
  isWeekend(v: any): boolean;
  /** The business date n business days away (n negative goes back; 0 rolls a holiday forward to the next business day). */
  addBusinessDays(v: any, n: number): string;
  /** T-n: the n-th business day before a date (T-1 is the previous close). */
  tMinus(v: any, n?: number): string;
  /** The business day on or before a date (a date that is not a business day rolls back). */
  onOrBefore(v: any): string;
  /** The business day on or after a date. */
  onOrAfter(v: any): string;
  /** The last business day of the month a date is in (month-end). */
  monthEnd(v: any): string;
  /** The first business day of the month a date is in. */
  monthStart(v: any): string;
  /** The last business day of the quarter a date is in. */
  quarterEnd(v: any): string;
  /** The last business day of the year a date is in. */
  yearEnd(v: any): string;
  /** The last month-end before a date (the latest month-end that has happened by it, the date itself when it is one). */
  previousMonthEnd(v: any): string;
  /** Business days after from, up to and including to (negative when to is earlier). */
  businessDaysBetween(from: any, to: any): number;
  [member: string]: any;
}
/** Defines (or replaces) a named calendar: rules, the server's dates, a weekend. */
export declare function defineCalendar(name: string, spec: { rules: HolidayRule[]; dates: ((string | { date: string; name: string }))[]; weekend: number[] }): HolidayCalendar;
/** A calendar by name ("US", "UK", "TARGET", "CA", a defined one, "weekends", or a union "US+UK": a day is a holiday in the union when it is one in any), or the calendar itself when one is given. */
export declare function calendar(name?: (string | HolidayCalendar)): HolidayCalendar;
/** The date-range presets, in the order a picker shows them. */
export declare const DATE_PRESETS: { id: string; label: string }[];
/** A preset as dates, from a business date and a calendar: {from, to, label}. */
export declare function resolvePreset(id: string, o?: { asOf: string; calendar: (string | HolidayCalendar) }): { from: string; to: string; label: string };
/** Reads what a person typed as a business date: ISO (2026-11-06), "6 Nov 2026", "Nov 6 2026", T (the business date), T-3 or T+2 (business days), ME, QE, YE (this month's, quarter's, year's last business day), PME (the previous month-end). Null when it does not read. */
export declare function parseDateInput(text: string, o?: { asOf: string; calendar: (string | HolidayCalendar) }): string | null;
/** The days a month view shows: six weeks of seven days from the week the month starts in. */
export declare function monthGrid(y: number, m: number, weekStart?: number): { iso: string; day: number; inMonth: boolean; weekday: number }[][];
/** A date moved by whole days, months or years (a month that is shorter keeps its last day: 31 Jan + 1 month is 28 or 29 Feb). */
export declare function shiftDate(v: any, n: number, unit: ('day' | 'month' | 'year')): string;
/** One or more months of days as a grid (role grid), keyed by the business calendar: what the pickers draw in their popovers. */
export declare class CalendarView {
  constructor(doc: Document, o: { calendar: Record<string, any>; months: number; weekStart: number; businessOnly: boolean; min: string; max: string; focus: string; range: (() => { from: string | null; to: string | null; hover: string | null }); selected: ((a0: string) => boolean); onPick: ((a0: string) => void); onHover: ((a0: string) => void) });
  /** Why a day may not be picked, or null when it may. */
  refusal(d: string): string | null;
  /** Draws the months from the focused day's. */
  render(): void;
  /** Moves the focused day (and the months shown) and focuses its button. */
  move(n: number, unit: ('day' | 'month' | 'year')): void;
  /** Puts the keyboard focus on the focused day's button. */
  focusDay(): void;
  [member: string]: any;
}
/** A business-date picker: a field and a calendar. Events: change {value}, invalid {text, reason}, open, close. */
export declare class DatePicker {
  constructor(host: HTMLElement, options?: DatePickerOptions);
  /** Why a date may not be picked, or null. */
  refusal(d: string): string | null;
  /** Opens the calendar on the value (or the business date). */
  open(): void;
  /** Closes the calendar. */
  close(): void;
  /** The date (ISO), or null. */
  getValue(): string | null;
  /** Sets the date (ISO, a Date or null); change is emitted when a person changed it (or when emit is true). */
  setValue(v: any, emit?: boolean): void;
  /** Whether the field holds a date that may be picked (and one when it is required). */
  validate(): boolean;
  /** Puts the keyboard focus in the field. */
  focus(): void;
  [member: string]: any;
}
/** A date-range picker with presets. Events: change {from, to, preset}, invalid {reason}, open, close. */
export declare class DateRangePicker {
  constructor(host: HTMLElement, options?: DateRangeOptions);
  /** The presets this picker offers. */
  presets(): { id: string; label: string }[];
  /** A preset's dates: a given range as it is, a named one from the business date and the calendar. */
  presetRange(id: string): { from: string; to: string };
  /** The range in words: "3–7 Nov 2026 · Month to date". */
  text(): string;
  /** Why a range may not be kept, or null. */
  refusal(from: string | null, to: string | null): string | null;
  /** Opens the panel: presets, two months, the two ends. */
  open(): void;
  /** Keeps the panel's range (when it may be kept) and closes it. */
  apply(): boolean;
  /** Closes the panel without keeping it. */
  close(): void;
  /** The range ({from, to, preset}); a preset's dates as of the business date. */
  getValue(): DateRange;
  /** Sets the range: {from, to}, or {preset} (its dates from the business date), or a preset's id. */
  setValue(v: (DateRange | string), emit?: boolean): void;
  /** Moves the business date: a preset's dates follow it. */
  setAsOf(asOf: string): void;
  [member: string]: any;
}
/** Reads a typed time as "HH:MM", or null: 14:05, 14.05, 1405, 905, 9, 2pm, 2:30 pm, 12am, noon, midnight. */
export declare function parseTime(text: string): string | null;
/** Reads a date with a time as "YYYY-MM-DDTHH:MM", or null: 2026-12-31T17:00, 2026-12-31 17:00, 2026-12-31 5pm; a date alone is midnight. */
export declare function parseDateTime(text: string): string | null;
/** The times of a day by a step in minutes, between min and max ("HH:MM"). */
export declare function timeSlots(step?: number, min?: string, max?: string): string[];
/** A time field with the day's times under it. Events: change {value}, invalid {text, reason}. */
export declare class TimePicker {
  constructor(host: HTMLElement, options?: TimePickerOptions);
  /** Opens the day's times, the value's (or the nearest) active. */
  open(): void;
  /** Closes the list. */
  close(): void;
  /** The time ("HH:MM") or null. */
  getValue(): string | null;
  /** Sets the time; change is emitted when emit is true and it changed. */
  setValue(v: string | null, emit?: boolean): void;
  /** Whether the field holds a time (and one when it is required). */
  validate(): boolean;
  /** Puts the keyboard focus in the field. */
  focus(): void;
  /** Takes the picker out of its element. */
  destroy(): void;
  [member: string]: any;
}
/** A date and a time with its zone. Events: change {value}, invalid {reason}. */
export declare class DateTimePicker {
  constructor(host: HTMLElement, options?: DateTimePickerOptions);
  /** The value ("YYYY-MM-DDTHH:MM") or null. */
  getValue(): string | null;
  /** Sets the value. */
  setValue(v: string | null, emit?: boolean): void;
  /** Names the time zone beside the time. */
  setTimeZone(zone: string): void;
  /** Whether both parts read (and a date when required). */
  validate(): boolean;
  /** Puts the keyboard focus on the date. */
  focus(): void;
  /** Takes the picker out of its element. */
  destroy(): void;
  [member: string]: any;
}
/** Starts drishti-inputs-dates in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements. */
export declare function install(root: Window): void;
