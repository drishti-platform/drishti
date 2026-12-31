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

# drishti-inputs-dates

Business-date and range pickers with holiday calendars; time and date-and-time pickers

Bundle `elements/drishti-inputs-dates/drishti_inputs_dates.js`, global `Drishti.elements.inputs_dates`, declarations `elements/drishti-inputs-dates/drishti-inputs-dates.d.ts`; layer 3, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 51,914 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-values`](drishti-values.md), [`drishti-inputs-core`](drishti-inputs-core.md) |
| Provides | `inputs.widget`: `DatePicker` |
| Custom elements | `<drishti-date>`, `<drishti-date-range>`, `<drishti-datetime>`, `<drishti-time>` |

## drishti_calendar.js

### `CALENDAR_RULES`

The bundled market calendars as rules (illustrative; a site's own calendars replace them through defineCalendar).

### `easterSunday(y)`

Easter Sunday of a year (the Gregorian computus).

| Parameter | Type | Meaning |
|---|---|---|
| `y` | `number` |  |

Returns `string`: ISO date.

### `ruleDate(r, y)`

The day a rule falls on in a year (null when it does not hold that year).

| Parameter | Type | Meaning |
|---|---|---|
| `r` | `HolidayRule` |  |
| `y` | `number` |  |

Returns `?string`: ISO date.

### class `HolidayCalendar`

A business calendar: its weekend, its holidays (from rules and from dates), and the business dates asked of it.

#### `new HolidayCalendar(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{name: string, rules: HolidayRule[], dates: Array&lt;(string\|{date: string, name: string})&gt;, weekend: number[]}` | weekend: the days that are never business days (default [0, 6], Sunday and Saturday); dates: holidays as given (the server's list) |

#### `HolidayCalendar.holidays(y)`

The holidays of a year in order, each with its name.

| Parameter | Type | Meaning |
|---|---|---|
| `y` | `number` |  |

Returns `Array&lt;{date: string, name: string}&gt;`.

#### `HolidayCalendar.holidayName(v)`

A holiday's name, or null when the day is not a holiday (weekends are not holidays).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | a date |

Returns `?string`.

#### `HolidayCalendar.isBusinessDay(v)`

Whether a day is a business day: not a weekend day and not a holiday.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

#### `HolidayCalendar.isWeekend(v)`

Whether a day is a weekend day of this calendar.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `boolean`.

#### `HolidayCalendar.addBusinessDays(v, n)`

The business date n business days away (n negative goes back; 0 rolls a holiday forward to the next business day).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `n` | `number` |  |

Returns `string`.

#### `HolidayCalendar.tMinus(v, n)`

T-n: the n-th business day before a date (T-1 is the previous close).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the day T (default today) |
| `[n=1]` | `number` |  |

Returns `string`.

#### `HolidayCalendar.onOrBefore(v)`

The business day on or before a date (a date that is not a business day rolls back).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `HolidayCalendar.onOrAfter(v)`

The business day on or after a date.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `HolidayCalendar.monthEnd(v)`

The last business day of the month a date is in (month-end).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `HolidayCalendar.monthStart(v)`

The first business day of the month a date is in.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `HolidayCalendar.quarterEnd(v)`

The last business day of the quarter a date is in.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `HolidayCalendar.yearEnd(v)`

The last business day of the year a date is in.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `HolidayCalendar.previousMonthEnd(v)`

The last month-end before a date (the latest month-end that has happened by it, the date itself when it is one).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `string`.

#### `HolidayCalendar.businessDaysBetween(from, to)`

Business days after from, up to and including to (negative when to is earlier).

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `*` |  |
| `to` | `*` |  |

Returns `number`.

### `defineCalendar(name, spec)`

Defines (or replaces) a named calendar: rules, the server's dates, a weekend.

| Parameter | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `spec` | `{rules: HolidayRule[], dates: Array&lt;(string\|{date: string, name: string})&gt;, weekend: number[]}` |  |

Returns `HolidayCalendar`.

### `calendar(name)`

A calendar by name ("US", "UK", "TARGET", "CA", a defined one, "weekends", or a union "US+UK": a day is a holiday in the union when it is one in any), or the calendar itself when one is given.

| Parameter | Type | Meaning |
|---|---|---|
| `[name='weekends']` | `(string\|HolidayCalendar)` |  |

Returns `HolidayCalendar`.

### `DATE_PRESETS` : `Array&lt;{id: string, label: string}&gt;`

The date-range presets, in the order a picker shows them.

### `resolvePreset(id, o)`

A preset as dates, from a business date and a calendar: {from, to, label}.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` | one of DATE_PRESETS |
| `[o]` | `{asOf: string, calendar: (string\|HolidayCalendar)}` | asOf: the business date (default today, rolled back to a business day) |

Returns `{from: string, to: string, label: string}`.

### `parseDateInput(text, o)`

Reads what a person typed as a business date: ISO (2026-11-06), "6 Nov 2026", "Nov 6 2026", T (the business date), T-3 or T+2 (business days), ME, QE, YE (this month's, quarter's, year's last business day), PME (the previous month-end). Null when it does not read.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |
| `[o]` | `{asOf: string, calendar: (string\|HolidayCalendar)}` |  |

Returns `?string`: ISO date.

### `monthGrid(y, m, weekStart)`

The days a month view shows: six weeks of seven days from the week the month starts in.

| Parameter | Type | Meaning |
|---|---|---|
| `y` | `number` |  |
| `m` | `number` | 1 to 12 |
| `[weekStart=1]` | `number` | 0 Sunday, 1 Monday |

Returns `Array&lt;Array&lt;{iso: string, day: number, inMonth: boolean, weekday: number}&gt;&gt;`.

### `shiftDate(v, n, unit)`

A date moved by whole days, months or years (a month that is shorter keeps its last day: 31 Jan + 1 month is 28 or 29 Feb).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `n` | `number` |  |
| `unit` | `('day'\|'month'\|'year')` |  |

Returns `string`.

## drishti_date-picker.js

### class `CalendarView`

One or more months of days as a grid (role grid), keyed by the business calendar: what the pickers draw in their popovers.

#### `new CalendarView(doc, o)`

| Parameter | Type | Meaning |
|---|---|---|
| `doc` | `Document` |  |
| `o` | `{calendar: Object, months: number, weekStart: number, businessOnly: boolean, min: string, max: string, focus: string, range: function(): {from: ?string, to: ?string, hover: ?string}, selected: function(string): boolean, onPick: function(string): void, onHover: function(string): void}` | months: how many months side by side (default 1); range: the range to shade (range picker) |

#### `CalendarView.refusal(d)`

Why a day may not be picked, or null when it may.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `string` |  |

Returns `?string`.

#### `CalendarView.render()`

Draws the months from the focused day's.

Returns `void`.

#### `CalendarView.move(n, unit)`

Moves the focused day (and the months shown) and focuses its button.

| Parameter | Type | Meaning |
|---|---|---|
| `n` | `number` |  |
| `unit` | `('day'\|'month'\|'year')` |  |

Returns `void`.

#### `CalendarView.focusDay()`

Puts the keyboard focus on the focused day's button.

Returns `void`.

### class `DatePicker`

A business-date picker: a field and a calendar. Events: change {value}, invalid {text, reason}, open, close.

#### `new DatePicker(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[options]` | `DatePickerOptions` |  |

#### `DatePicker.refusal(d)`

Why a date may not be picked, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `d` | `string` | ISO |

Returns `?string`.

#### `DatePicker.open()`

Opens the calendar on the value (or the business date).

Returns `void`.

#### `DatePicker.close()`

Closes the calendar.

Returns `void`.

#### `DatePicker.getValue()`

The date (ISO), or null.

Returns `?string`.

#### `DatePicker.setValue(v, emit)`

Sets the date (ISO, a Date or null); change is emitted when a person changed it (or when emit is true).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |
| `[emit]` | `boolean` |  |

Returns `void`.

#### `DatePicker.validate()`

Whether the field holds a date that may be picked (and one when it is required).

Returns `boolean`.

#### `DatePicker.focus()`

Puts the keyboard focus in the field.

Returns `void`.

## drishti_date-range.js

### class `DateRangePicker`

A date-range picker with presets. Events: change {from, to, preset}, invalid {reason}, open, close.

#### `new DateRangePicker(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[options]` | `DateRangeOptions` |  |

#### `DateRangePicker.presets()`

The presets this picker offers.

Returns `Array&lt;{id: string, label: string}&gt;`.

#### `DateRangePicker.presetRange(id)`

A preset's dates: a given range as it is, a named one from the business date and the calendar.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `{from: string, to: string}`.

#### `DateRangePicker.text()`

The range in words: "3–7 Nov 2026 · Month to date".

Returns `string`.

#### `DateRangePicker.refusal(from, to)`

Why a range may not be kept, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `from` | `?string` |  |
| `to` | `?string` |  |

Returns `?string`.

#### `DateRangePicker.open()`

Opens the panel: presets, two months, the two ends.

Returns `void`.

#### `DateRangePicker.apply()`

Keeps the panel's range (when it may be kept) and closes it.

Returns `boolean`: whether it was kept.

#### `DateRangePicker.close()`

Closes the panel without keeping it.

Returns `void`.

#### `DateRangePicker.getValue()`

The range ({from, to, preset}); a preset's dates as of the business date.

Returns `DateRange`.

#### `DateRangePicker.setValue(v, emit)`

Sets the range: {from, to}, or {preset} (its dates from the business date), or a preset's id.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `(DateRange\|string)` |  |
| `[emit]` | `boolean` | tell listeners (change) |

Returns `void`.

#### `DateRangePicker.setAsOf(asOf)`

Moves the business date: a preset's dates follow it.

| Parameter | Type | Meaning |
|---|---|---|
| `asOf` | `string` |  |

Returns `void`.

## drishti_time-picker.js

### `parseTime(text)`

Reads a typed time as "HH:MM", or null: 14:05, 14.05, 1405, 905, 9, 2pm, 2:30 pm, 12am, noon, midnight.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `?string`.

### `parseDateTime(text)`

Reads a date with a time as "YYYY-MM-DDTHH:MM", or null: 2026-12-31T17:00, 2026-12-31 17:00, 2026-12-31 5pm; a date alone is midnight.

| Parameter | Type | Meaning |
|---|---|---|
| `text` | `string` |  |

Returns `?string`.

### `timeSlots(step, min, max)`

The times of a day by a step in minutes, between min and max ("HH:MM").

| Parameter | Type | Meaning |
|---|---|---|
| `[step=15]` | `number` |  |
| `[min]` | `string` |  |
| `[max]` | `string` |  |

Returns `string[]`.

### class `TimePicker`

A time field with the day's times under it. Events: change {value}, invalid {text, reason}.

#### `new TimePicker(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[options]` | `TimePickerOptions` |  |

#### `TimePicker.open()`

Opens the day's times, the value's (or the nearest) active.

Returns `void`.

#### `TimePicker.close()`

Closes the list.

Returns `void`.

#### `TimePicker.getValue()`

The time ("HH:MM") or null.

Returns `?string`.

#### `TimePicker.setValue(v, emit)`

Sets the time; change is emitted when emit is true and it changed.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `?string` |  |
| `[emit]` | `boolean` |  |

Returns `void`.

#### `TimePicker.validate()`

Whether the field holds a time (and one when it is required).

Returns `boolean`.

#### `TimePicker.focus()`

Puts the keyboard focus in the field.

Returns `void`.

#### `TimePicker.destroy()`

Takes the picker out of its element.

Returns `void`.

### class `DateTimePicker`

A date and a time with its zone. Events: change {value}, invalid {reason}.

#### `new DateTimePicker(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[options]` | `DateTimePickerOptions` |  |

#### `DateTimePicker.getValue()`

The value ("YYYY-MM-DDTHH:MM") or null.

Returns `?string`.

#### `DateTimePicker.setValue(v, emit)`

Sets the value.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `?string` |  |
| `[emit]` | `boolean` |  |

Returns `void`.

#### `DateTimePicker.setTimeZone(zone)`

Names the time zone beside the time.

| Parameter | Type | Meaning |
|---|---|---|
| `zone` | `string` |  |

Returns `void`.

#### `DateTimePicker.validate()`

Whether both parts read (and a date when required).

Returns `boolean`.

#### `DateTimePicker.focus()`

Puts the keyboard focus on the date.

Returns `void`.

#### `DateTimePicker.destroy()`

Takes the picker out of its element.

Returns `void`.

## drishti_index.js

### `install(root)`

Starts drishti-inputs-dates in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-inputs-dates

### `IsoDate` : `string`

A calendar day as ISO text, yyyy-mm-dd ("2026-11-06"): what a date field holds and sends (a Sutra's `date` state takes it as it is).

### `HolidayRule` : `Object`

A holiday rule. One of: {fixed: 'MM-DD', roll}, {nth, weekday, month} (nth -1: the last), {before: 'MM-DD', weekday} (the weekday strictly before a day: Victoria Day), {easter: offset} (days from Easter Sunday: -2 Good Friday, 1 Easter Monday). roll for a fixed day on a weekend: 'nearest' (Saturday to Friday, Sunday to Monday), 'monday' (to the next Monday, or Tuesday when Monday is taken), 'none'. from and to bound the years the rule holds.

| Name | Type | Meaning |
|---|---|---|
| `name` | `string` |  |
| `[fixed]` | `string` |  |
| `[roll='none']` | `('nearest'\|'monday'\|'none')` |  |
| `[nth]` | `number` |  |
| `[weekday]` | `number` | 0 Sunday to 6 Saturday |
| `[month]` | `number` | 1 to 12 |
| `[before]` | `string` |  |
| `[easter]` | `number` |  |
| `[from]` | `number` | the first year |
| `[to]` | `number` | the last year |

### `DateChange` : `Object`

What a date field sends when its date changes.

| Name | Type | Meaning |
|---|---|---|
| `value` | `?import('./drishti_calendar.js').IsoDate` | the date chosen, or null when it was cleared |

### `DatePickerOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[value]` | `import('./drishti_calendar.js').IsoDate` | the date |
| `[calendar='weekends']` | `(string\|import('./drishti_calendar.js').HolidayCalendar)` | the business calendar: US, UK, TARGET, CA, US+UK, a defined one, or a HolidayCalendar |
| `[asOf]` | `string` | the business date T (default today rolled back to a business day) |
| `[businessOnly=true]` | `boolean` | only business days may be picked |
| `[min]` | `string` | the earliest date that may be picked or typed (ISO) |
| `[max]` | `string` | the latest date that may be picked or typed (ISO) |
| `[format='d MMM yyyy']` | `string` | how the field shows the date |
| `[weekStart=1]` | `number` | 0 Sunday, 1 Monday |
| `[shortcuts=true]` | `boolean` | the business date, T-1 and the previous month-end under the calendar |
| `[required=false]` | `boolean` | an empty field is not valid and is said to be required |
| `[label]` | `string` | the field's name for a reader |
| `[placeholder]` | `string` | the words shown while the field is empty |

### `DateRange` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[from]` | `?import('./drishti_calendar.js').IsoDate` |  |
| `[to]` | `?import('./drishti_calendar.js').IsoDate` |  |
| `[preset]` | `?string` | the preset's id when the range is one (it moves with the business date) |

### `DateRangeChange` : `?{from: import('./drishti_calendar.js').IsoDate, to: import('./drishti_calendar.js').IsoDate}`

What a date range field sends when its range changes: both ends, or null when it was cleared.

### `DateRangeOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[value]` | `(DateRange\|string)` | the range at the start, as {from, to} in ISO dates, or a preset's id |
| `[calendar='weekends']` | `(string\|import('./drishti_calendar.js').HolidayCalendar)` | the business calendar that marks non-working days: a name such as weekends or US, or a calendar object |
| `[asOf]` | `string` | the business date the presets count from |
| `[presets=true]` | `(boolean\|Array&lt;(string\|{id: string, label: string, from: string, to: string})&gt;)` | true: every preset; or the ids to offer; or ranges given whole (a server's own presets, already resolved: id, label, from, to), mixed with ids as wished |
| `[businessOnly=false]` | `boolean` | the ends must be business days |
| `[min]` | `string` | the earliest date that may be picked (ISO) |
| `[max]` | `string` | the latest date that may be picked (ISO) |
| `[maxDays]` | `number` | the longest range in calendar days |
| `[openEnded=false]` | `boolean` | one end may stay open (from a day on, or up to a day) |
| `[weekStart=1]` | `number` | the first column of the month grid: 0 Sunday, 1 Monday |
| `[label]` | `string` | the field's accessible name |

### `TimePickerOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[value]` | `string` | "HH:MM" |
| `[step=15]` | `number` | minutes between the times offered |
| `[min]` | `string` | the earliest time allowed, as HH:MM |
| `[max]` | `string` | the latest time allowed, as HH:MM |
| `[required=false]` | `boolean` | an empty field is not valid |
| `[label]` | `string` | the field's accessible name |
| `[placeholder]` | `string` | the words shown while the field is empty |

### `DateTimePickerOptions` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `[value]` | `string` | "YYYY-MM-DDTHH:MM" |
| `[timeZone]` | `string` | the zone the time is in, named beside it (America/New_York) |
| `[step=15]` | `number` | the time list's step in minutes |
| `[calendar]` | `(string\|import('./drishti_calendar.js').HolidayCalendar)` | the business calendar that marks non-working days |
| `[businessOnly=false]` | `boolean` | only business days of the calendar may be picked |
| `[min]` | `string` | "YYYY-MM-DDTHH:MM" |
| `[max]` | `string` | "YYYY-MM-DDTHH:MM" |
| `[required=false]` | `boolean` | an empty field is not valid |
| `[label]` | `string` | the field's accessible name, also named beside the time list |
