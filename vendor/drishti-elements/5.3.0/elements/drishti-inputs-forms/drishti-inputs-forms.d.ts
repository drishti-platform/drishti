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
/* drishti-inputs-forms 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface LocalColumn {
  name: string;
  type?: string;
  required?: boolean;
  label?: string;
}
export interface ColumnMapOptions {
  targets: { name: string; type: string; required: boolean; label: string; description: string }[];
  columns: ((string | { name: string; type: string }))[];
  value?: Record<string, string>;
  autoMatch?: boolean;
  unique?: boolean;
  disabled?: boolean;
  label?: string;
  emptyLabel?: string;
}
/** What a custom widget is given. */
export interface WidgetContext {
  form: Record<string, any>;
  field: Record<string, any>;
  path: string;
  label: string;
  value: any;
  id: string;
  readOnly: boolean;
  required: boolean;
  describedBy: string;
  set: ((a0: any) => void);
  touch: (() => void);
}
/** A custom widget: draws a field's control. Returns its element and, as it can, setValue(v), focus(), input (the focusable element) and destroy(). */
export type WidgetFactory = ((a0: WidgetContext) => { el: HTMLElement; setValue: ((a0: any) => void); focus: (() => void); input: HTMLElement; destroy: (() => void) });
export interface FourEyes {
  submit: ((a0: { values: Record<string, any>; changes: any[]; comment: string; approver: any }) => Promise<{ id: string; status: string }>);
  approvers?: (any[] | ((a0: string, a1: AbortSignal) => Promise<any[]>));
  requireComment?: boolean;
}
export interface FormOptions {
  schema: FieldSchema;
  value?: Record<string, any>;
  onSubmit?: ((a0: Record<string, any>) => (Promise<any> | any));
  check?: ((a0: Record<string, any>) => Promise<Record<string, string>>);
  fourEyes?: FourEyes;
  submitLabel?: string;
  doneText?: string;
  readOnly?: boolean;
  layout?: ('stacked' | 'columns' | 'inline');
  locale?: string;
  live?: boolean;
  embedded?: boolean;
  pathAttr?: string;
  actions?: boolean;
  steps?: { id: string; title: string; description: string }[];
  widgets?: Record<string, WidgetFactory>;
  label?: string;
  submitHook?: string;
  resetButton?: boolean;
  cancelLabel?: string;
  onCancel?: ((a0: Record<string, any>) => any);
  submits?: { id: string; label: string; tone?: string; primary?: boolean }[];
}
export interface PreviewItem {
  id: string;
  text: string;
  detail?: string;
  blocks?: string[];
  tone?: ('info' | 'good' | 'warn' | 'bad');
}
export interface GuardedActionOptions {
  title: string;
  intro?: string;
  preview?: (PreviewItem[] | Node);
  form?: FieldSchema;
  value?: Record<string, any>;
  reason?: ('required' | 'optional' | 'none');
  reasonLabel?: string;
  typedConfirm?: string;
  expiresAt?: (number | string);
  hash?: string;
  actions?: { id: string; label: string; tone?: string; needsReason?: boolean }[];
  cancelLabel?: string;
  fourEyes?: FourEyes;
  host?: HTMLElement;
  now?: (() => number);
  run?: ((a0: Record<string, any>) => (Promise<any> | any));
}
/** The answer: ok with what was chosen, or not ok with why. */
export interface GuardedAnswer {
  ok: boolean;
  why?: string;
  action?: string;
  values?: Record<string, any>;
  reason?: string;
  hash?: string;
  result?: any;
}
export interface UpgradeDateOptions {
  calendar?: (string | Record<string, any>);
  businessOnly?: boolean;
  asOf?: string;
  shortcuts?: boolean;
  label?: string;
  placeholder?: string;
}
export interface UpgradeChecksOptions {
  label?: string;
  offClass?: string;
  maxChips?: number;
  placeholder?: string;
}
/** The options of a formula field (widget: 'formula'): a one-line code editor in the field. */
export interface FormulaFieldOptions {
  mode?: ('rachana' | 'yaml' | 'json' | 'python' | 'javascript' | 'html' | 'text');
  complete?: ((a0: { word: string; line: string; ch: number; mode: string }) => (Promise<any[]> | any[]));
}
/** The options of a textarea field (widget: 'textarea', or format: 'textarea'). */
export interface TextareaFieldOptions {
  rows?: number;
}
/** A field of a form schema. */
export interface FieldSchema {
  type: ('string' | 'number' | 'integer' | 'money' | 'boolean' | 'date' | 'time' | 'datetime' | 'daterange' | 'array' | 'object' | 'columnmap');
  title?: string;
  description?: string;
  default?: any;
  enum?: any[];
  enumLabels?: string[];
  minimum?: number;
  maximum?: number;
  multipleOf?: number;
  minLength?: number;
  maxLength?: number;
  pattern?: string;
  patternMessage?: string;
  format?: string;
  after?: string;
  before?: string;
  when?: Record<string, any>;
  items?: FieldSchema;
  minItems?: number;
  maxItems?: number;
  uniqueItems?: boolean;
  properties?: Record<string, FieldSchema>;
  required?: string[];
  order?: string[];
  widget?: string;
  options?: (import('../drishti-inputs-core/drishti-inputs-core').ComboboxOptions | import('../drishti-inputs-core/drishti-inputs-core').TreePickerOptions | import('../drishti-inputs-core/drishti-inputs-core').MultiSelectOptions | import('../drishti-inputs-dates/drishti-inputs-dates').DatePickerOptions | import('../drishti-inputs-dates/drishti-inputs-dates').TimePickerOptions | import('../drishti-inputs-dates/drishti-inputs-dates').DateTimePickerOptions | import('../drishti-inputs-dates/drishti-inputs-dates').DateRangeOptions | import('../drishti-inputs-code/drishti-inputs-code').CodeEditorOptions | ColumnMapOptions | FormulaFieldOptions | TextareaFieldOptions);
  readOnly?: boolean;
  placeholder?: string;
  currency?: string;
  timeZone?: string;
  stepMinutes?: number;
  name?: string;
  nameValue?: any;
  hook?: (string | Record<string, string>);
  step?: string;
  dependsOn?: string;
  parents?: Record<string, string[]>;
  optionHook?: string;
  allowEmpty?: boolean;
  emptyLabel?: string;
  lazy?: boolean;
  noLabel?: boolean;
  addLabel?: string;
  itemHook?: (string | Record<string, string>);
  addHook?: (string | Record<string, string>);
  parseMessage?: string;
}
/** A column mapping. Events: change {value, problems}. */
export declare class ColumnMap {
  constructor(host: HTMLElement, options: ColumnMapOptions);
  /** Puts every local column on the caller's column of its name, leaving the rest as they are. */
  matchByName(): void;
  /** The mapping: {local column: caller's column}, without the unmapped. */
  getValue(): Record<string, string>;
  /** Sets the mapping (no event). */
  setValue(v: Record<string, string>): void;
  /** The problems of the mapping now, in words. */
  problems(): { name: string; message: string }[];
  /** Replaces the caller's columns (a mapped column that is gone stays in the mapping and is reported). */
  setColumns(columns: ((string | { name: string; type: string }))[]): void;
  [member: string]: any;
}
/** The starting mapping: each local column on the caller's column of the same name; failing that of the same name in any case or without spaces, underscores or hyphens (when exactly one column is such). Local columns with no match are left out. */
export declare function identityMap(targets: LocalColumn[], columns: ((string | { name: string; type: string }))[]): Record<string, string>;
/** Every problem of a mapping, in words: a required local column not mapped, a column that is not the caller's, a type that does not fit and (with unique) a column used twice. */
export declare function mapProblems(spec: { targets: LocalColumn[]; columns: any[]; unique: boolean }, value: Record<string, string>): { name: string; message: string }[];
/** Whether the type of a caller's column fits what a local column expects. Unknown on either side fits; a string accepts anything; a number accepts an integer; a date-time accepts a date; nothing else crosses. */
export declare function typesFit(want: string, have: string): boolean;
/** A key in words: tradeDate and TRADE_DATE read "Trade date". */
export declare function words(key: string): string;
/** A path's parts: "legs[1].notional" is ['legs', 1, 'notional']. */
export declare function pathParts(path: string): ((string | number))[];
/** The value at a path. */
export declare function getPath(obj: Record<string, any>, path: string): any;
/** A copy of obj with the value at a path set (objects and arrays on the way are copied, never changed). */
export declare function setPath(obj: Record<string, any>, path: string, value: any): Record<string, any>;
/** Whether a condition holds for a field at a path: {field, equals | notEquals | in | notIn | gt | gte | lt | lte | truthy | falsy | empty}, {all: [...]}, {any: [...]}, {not: {...}}. field is a sibling's key, or "/path" from the root. */
export declare function conditionHolds(cond: Record<string, any>, values: Record<string, any>, path: string): boolean;
/** What is wrong with the `when` conditions of a schema, read once with the schema: a condition that is not an object, a test that is none of equals, notEquals, in, notIn, gt, gte, lt, lte, truthy, falsy or empty (or all, any, not around others), a missing or non-text `field`, a `field` that is not a field of the form (a name is a sibling of the field; "/a.b" is from the root), `all` and `any` that are not lists. Each problem names the field and says why: a field with such a condition is shown (never silently hidden) and the form lists it. */
export declare function conditionProblems(schema: FieldSchema): { path: string; field: string; message: string }[];
/** The fields of an object schema in order, each with its key, path, label and whether it is required. */
export declare function fieldsOf(schema: FieldSchema, base?: string): { key: string; path: string; field: FieldSchema; label: string; required: boolean }[];
/** A schema's starting value: every default, objects filled in, arrays at their minItems. */
export declare function defaults(schema: FieldSchema): any;
/** One field's problem in words, or null (its own rules; not the fields inside it). */
export declare function fieldProblem(field: FieldSchema, v: any, c: { label: string; required: boolean; values: Record<string, any>; path: string; labelOf: ((a0: string) => string) }): string | null;
/** Validates a value against a schema: every shown field's problem, by path. */
export declare function validate(schema: FieldSchema, values: Record<string, any>): { ok: boolean; errors: Record<string, string> };
/** The value without the fields that are hidden (what a form submits). */
export declare function visibleValue(schema: FieldSchema, values: Record<string, any>): Record<string, any>;
/** What changed between two values, leaf by leaf (a four-eyes proposal's diff); a restricted value on either side is left out. */
export declare function changes(before: any, after: any, base?: string): { path: string; old: any; value: any }[];
/** Reads typed text as a field's value: numbers with grouping, a true minus, k, m and bn, percentages; integers; booleans; dates (ISO). Returns {value} or {error} in words. */
export declare function parseField(field: FieldSchema, text: string, label?: string): { value: any; error: string | null };
/** A money field's currency: its fixed code, or what the field it names holds. */
export declare function currencyOf(field: FieldSchema, values: Record<string, any>, path: string): string;
/** The values an enum list offers now: those whose parents include a value chosen in the field it depends on (all when none is chosen). */
export declare function offeredValues(field: FieldSchema, values: Record<string, any>, path: string): any[];
/** A form from a schema. Events: change {path, value, values}, invalid {errors}, submitted {values, result, action}, proposed {proposal, result}, reset, cancel {values}, step {index, id}. */
export declare class Form {
  constructor(host: HTMLElement, options: FormOptions);
  /** Draws the form again (after an array changed shape); the focus goes back to the field that had it. */
  render(): void;
  /** The current step (its index), or 0. */
  step(): number;
  /** Goes to a step (Back always; forward only through Next, which checks the step's fields). */
  goTo(i: number): void;
  /** Checks the current step's fields and, when they hold, goes on. */
  next(): boolean;
  /** Shows and hides fields by their conditions, and shows each touched field's problem. */
  refresh(): void;
  /** Puts the focus on a field. */
  focusField(path: string): void;
  /** Validates every shown field (and shows every problem). */
  validate(): { ok: boolean; errors: Record<string, string> };
  /** Submits: validates, asks the server's checks, then hands the value to onSubmit, or files a proposal when the form has four eyes. */
  submit(action?: string): Promise<boolean>;
  /** The proposal's decision came back: approved keeps the value as the new start; rejected puts the start back. Either way the form is editable again. */
  resolveProposal(decision: ('approved' | 'rejected'), note?: string): void;
  /** One field's value set from outside (a page's own control, a server's answer); the field is drawn again. */
  setField(path: string, value: any): void;
  /** A list field's values replaced (a server's answer that arrives later: the measures of the model just chosen); the form drawn again, the focus kept. A value no longer offered stays until a person changes it (its check says so). */
  setOptions(path: string, list: any[], labels?: string[]): void;
  /** A field's value. */
  getField(path: string): any;
  /** The value: the shown fields only. */
  getValue(): Record<string, any>;
  /** Replaces the value (and the start Reset goes back to). */
  setValue(v: Record<string, any>): void;
  /** Puts the start value back. */
  reset(): void;
  /** Problems from elsewhere (a server's answer), by path. */
  setErrors(errors: Record<string, string>): void;
  /** Notes by path that do not stop a submit (a warning: "above the desk limit"), shown where a problem would be when there is none. */
  setNotes(notes: Record<string, string>): void;
  /** Problems from elsewhere shown at once, without marking every field tried (a live check as people type). */
  showErrors(errors: Record<string, string>): void;
  [member: string]: any;
}
/** A guarded action's dialog. Events (host element, drishti:<kebab>): expired {hash}, answered {answer}, cancelled {}. */
export declare class GuardedAction {
  constructor(options: GuardedActionOptions);
  /** Chooses an action as the person would: checks the fields, the reason and the typed word, then asks the host's hook. */
  choose(a: { id: string; needsReason?: boolean }, main?: boolean): Promise<GuardedAnswer>;
  /** The person walks away. */
  cancel(): Promise<GuardedAnswer>;
  /** Takes the dialog away without an answer. */
  destroy(): void;
  /** The dialog's answer, once. */
  answer(): Promise<GuardedAnswer>;
  [member: string]: any;
}
/** Opens a guarded action and answers when the person has chosen or walked away. */
export declare function guardedAction(options: GuardedActionOptions): Promise<GuardedAnswer>;
/** The attribute that marks a form host. */
export declare const FORM_HOST_SELECTOR: string;
/** The Form of a host the server drew (made at the first call; later calls answer the same Form). */
export declare function formOf(host: HTMLElement, extra?: Record<string, any>): Form | null;
/** Every form host under a root made a Form (drishti_app.js does it for each page, with upgradeFields). A form refused (an attribute name starting with "on" in its options or schema) is reported on the console and left undrawn; the other forms are still drawn. */
export declare function upgradeForms(root: (Document | HTMLElement)): Form[];
/** Defines a widget every form may name in a field's widget (a form's own widgets option wins over it). */
export declare function defineWidget(name: string, factory: WidgetFactory): void;
/** A field's widget when the schema names none. */
export declare function defaultWidget(fs: Record<string, any>): string;
/** Puts a field's hook on its control: a name gives data-<name>, an object its attributes. */
export declare function applyHook(el: Element, hook: (string | Record<string, string>)): void;
/** The data attribute a hook name gives ("lookup-go" and "data-lookup-go" are data-lookup-go), lower-cased as the browser does (capitals, _ . and : are taken, as in 5.0.0); null when refused. pathAttr, optionHook and submitHook (code-only options) name their attribute only through it. A name that starts with "on" (any case) reads as an event handler: it is refused with an error, never turned into a data attribute. */
export declare function dataAttrOf(name: any): string | null;
/** Upgrades an `<input type="date">` to the business-date picker in place (once; a second call answers the same picker). The input becomes a hidden input with its name, id and value; the picker is drawn just after it. */
export declare function upgradeDateInput(input: HTMLInputElement, options?: UpgradeDateOptions): import('../drishti-inputs-dates/drishti-inputs-dates').DatePicker | null;
/** Upgrades an `<input type="time">` to the time picker in place ("HH:MM"), as upgradeDateInput does a date. */
export declare function upgradeTimeInput(input: HTMLInputElement, options?: { label: string; stepMinutes: number }): import('../drishti-inputs-dates/drishti-inputs-dates').TimePicker | null;
/** Upgrades an `<input type="datetime-local">` to the date-and-time picker in place ("YYYY-MM-DDTHH:MM"; data-time-zone names the zone). */
export declare function upgradeDateTimeInput(input: HTMLInputElement, options?: { label: string; timeZone: string }): import('../drishti-inputs-dates/drishti-inputs-dates').DateTimePicker | null;
/** Upgrades a group of checkbox labels to the multi-select in place (once). The group stays in the page, hidden, with its checkboxes: the form submits them as before. Each option is a checkbox: its value, and as its label the checkbox's data-text or its label's text. */
export declare function upgradeCheckboxes(group: HTMLElement, options?: UpgradeChecksOptions): { picker: import('../drishti-inputs-core/drishti-inputs-core').MultiSelect; host: HTMLElement; sync: (() => void) } | null;
/** Upgrades every `<input type="date">`, `"time"` and `"datetime-local"` under a root (not those marked data-native) and every group marked `[data-multiselect]` with more than `small` checkboxes (fewer stay a compact row of checkboxes). */
export declare function upgradeFields(root: (Document | Element), options?: { small: number; offClass: string; dates: UpgradeDateOptions }): { dates: import('../drishti-inputs-dates/drishti-inputs-dates').DatePicker[]; checks: Record<string, any>[]; forms: Record<string, any>[] };
/** Starts drishti-inputs-forms in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements. */
export declare function install(root: Window): void;
