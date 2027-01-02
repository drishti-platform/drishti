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
/* drishti-inputs-forms 5.3.0, its part 'rows' (drishti_inputs-forms-rows.js): TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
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
/** The form schema of a rows field: one property `rows`, an array of objects. Fields a row does not take are left out (the compiler refuses them: RCH-2336); `required: true` on the field is min 1. */
export declare function rowsSchema(o: Record<string, any>, item: string, list: string): Record<string, any>;
/** The server's problems as the form's paths: `<name>[3].amount` is `rows[3].amount`, `<name>` is `rows`; other fields' problems are left out. */
export declare function rowsProblems(problems: Record<string, string>, name?: string): Record<string, string>;
/** Whether two lists of records hold the same values (an unset value and an absent key are the same). */
export declare function sameRows(a: Record<string, any>[], b: Record<string, any>[]): boolean;
/** A list of records edited in place. Events: change {rows}. */
export declare class Rows {
  constructor(host: HTMLElement, options: Record<string, any>);
  /** The records, in the reader's order. */
  getValue(): Record<string, any>[];
  /** Replaces the records (a draft, a server's value); the same records again draw nothing, so the reader's place is kept. */
  setRows(rows: Record<string, any>[]): void;
  /** Same as setRows (the element's value property). */
  setValue(rows: Record<string, any>[]): void;
  /** The server's problems by the field's path (`lines[3].amount`, or `lines` for the list), shown at the cells. */
  setProblems(problems: Record<string, string>): void;
  /** Checks every cell and the count, showing each problem. */
  validate(): { ok: boolean; errors: Record<string, string> };
  /** Focuses the first cell or button. */
  focus(): void;
  /** Takes the component out of its element. */
  destroy(): void;
  [member: string]: any;
}
/** The form widget `rows` (level 1.13, 2.21.7): a field that names `widget: 'rows'` (no `items`; its `options` are the Rows options) draws the rows inside the form; defined when this part loads (loadPart('drishti-inputs-forms', 'rows')), so a page loads the part first. */
export declare function rowsWidget(c: Record<string, any>): { el: HTMLElement; setValue: ((a0: any[]) => void); focus: (() => void); destroy: (() => void) };
