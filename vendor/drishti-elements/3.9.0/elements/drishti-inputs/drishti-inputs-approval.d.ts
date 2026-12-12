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
/* drishti-inputs 3.9.0, its part 'approval' (drishti_inputs-approval.js): TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** One earlier decision on the request. */
export interface ApprovalEntry {
  who: string;
  at?: (number | string);
  state: ('approved' | 'void' | 'rejected');
  reason?: string;
}
/** A request put to someone to decide. */
export interface ApprovalRequest {
  subject: string;
  payload: any;
  schema?: FieldSchema;
  hash: string;
  risky?: string[];
  context?: any;
  deadline?: (number | string);
  approvals?: ApprovalEntry[];
  mayApproveOwnEdit?: boolean;
}
/** The options of the approval panel. */
export interface ApprovalOptions {
  request: ApprovalRequest;
  decide: ((a0: { decision: string; hash: string; reason: string; amended: (Record<string, any> | undefined) }) => (Promise<any> | any));
  check?: ((a0: any) => Promise<{ hash: string; problems: ({ path: string; message: string }[] | undefined) }>);
  actions?: { id: string; label: string; tone: string; needsReason: boolean }[];
  reason?: ('required' | 'optional' | 'none');
  keys?: (boolean | { register: ((a0: Record<string, any>) => (() => void)) });
  now?: (() => number);
  staleCode?: string;
}
export interface ButtonOptions {
  label?: string;
  action?: string;
  variant?: string;
  pressed?: boolean;
  toggle?: boolean;
  role?: string;
  selected?: boolean;
  current?: boolean;
  title?: string;
  disabled?: boolean;
  cls?: string;
  data?: Record<string, string>;
  attrs?: Record<string, string>;
  onClick?: ((a0: Event) => void);
}
export interface ButtonGroupOptions {
  label?: string;
  buttons: ButtonOptions[];
  mode?: string;
  value?: string;
  cls?: string;
}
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
/** A lint problem. */
export interface LintProblem {
  line: number;
  from?: number;
  to?: number;
  severity?: ('error' | 'warning' | 'info');
  message: string;
}
export interface CodeEditorOptions {
  value?: string;
  mode?: ('rachana' | 'yaml' | 'json' | 'python' | 'javascript' | 'html' | 'text');
  readOnly?: boolean;
  lineNumbers?: boolean;
  height?: (number | 'auto');
  minHeight?: number;
  maxHeight?: number;
  catalogue?: CatalogueEntry[];
  complete?: ((a0: { word: string; line: string; ch: number; mode: string }) => (Promise<any[]> | any[]));
  lint?: ((a0: string) => (Promise<LintProblem[]> | LintProblem[]));
  jsonSchema?: Record<string, any>;
  lintDelay?: number;
  label?: string;
  indentUnit?: number;
  keys?: Record<string, (() => any)>;
  CodeMirror?: Record<string, any>;
  completeAfter?: ((a0: string) => boolean);
  lineWrapping?: boolean;
  tabLeaves?: boolean;
  singleLine?: boolean;
}
/** An entry of the function catalogue (the server's: GET /api/v1/functions, or a page's own). */
export interface CatalogueEntry {
  name: string;
  signature?: string;
  description?: string;
  kind?: string;
  insert?: string;
}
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
export interface ComboboxOptions {
  source: (any[] | ((a0: string, a1: AbortSignal) => Promise<any[]>));
  value?: { value: any; label: string };
  debounceMs?: number;
  minChars?: number;
  cacheSize?: number;
  allowFree?: boolean;
  label?: string;
  placeholder?: string;
  renderOption?: ((a0: Record<string, any>, a1: HTMLElement) => void);
  input?: HTMLInputElement;
  suggest?: boolean;
}
export interface DatePickerOptions {
  value?: string;
  calendar?: (string | Record<string, any>);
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
  from: string | null;
  to: string | null;
  preset: string | null;
}
export interface DateRangeOptions {
  value?: DateRange;
  calendar?: (string | Record<string, any>);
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
export interface PickerItem {
  id: string;
  label: string;
  detail?: string;
  icon?: string;
  note?: string;
  checked?: boolean;
  disabled?: boolean;
  why?: string;
  children?: PickerItem[];
  open?: boolean;
}
export interface PickerGroup {
  id: string;
  label: string;
  items: PickerItem[];
  collapsed?: boolean;
  columns?: boolean;
}
export interface FileDropOptions {
  label?: string;
  hint?: string;
  accept?: string[];
  disabled?: boolean;
  multiple?: boolean;
}
/** A field the bar may filter. */
export interface FilterField {
  id: string;
  label?: string;
  type?: ('set' | 'number' | 'text' | 'date' | 'list');
  options?: any[];
  members?: ((a0: string) => (Promise<any[]> | any[]));
}
export interface FilterBarOptions {
  fields: FilterField[];
  model?: Record<string, any>;
  bus?: Record<string, any>;
  coordinator?: Record<string, any>;
  channel?: string;
  quick?: boolean;
  asOf?: string;
  calendar?: string;
  label?: string;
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
  submits?: any;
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
  actions?: any;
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
export interface MultiSelectOptions {
  options: ((string | number | { value: any; label: string; detail: string; group: string; disabled: boolean }))[];
  value?: any[];
  maxChips?: number;
  max?: number;
  selectAll?: boolean;
  label?: string;
  placeholder?: string;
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
export interface NavItem {
  id: string;
  label: string;
  detail?: string;
  group?: string;
  children?: NavItem[];
  disabled?: boolean;
}
export interface NavListOptions {
  items: NavItem[];
  value?: string;
  search?: boolean;
  placeholder?: string;
  empty?: string;
  label?: string;
  expanded?: boolean;
}
export interface QueryField {
  id: string;
  label?: string;
  type?: ('text' | 'number' | 'enum' | 'date');
  values?: string[];
}
export interface QueryCondition {
  field: string;
  op: string;
  value: (string | number | string[]);
}
export interface QueryBuilderOptions {
  fields: QueryField[];
  value?: QueryCondition[];
  label?: string;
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
  options?: Record<string, any>;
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
export interface SelectOptions {
  options?: ((string | number | { value: any; label: string; detail: string; group: string; disabled: boolean }))[];
  value?: any;
  label?: string;
  placeholder?: string;
  search?: (boolean | string);
  searchMin?: number;
  name?: string;
  disabled?: boolean;
  renderOption?: ((a0: Record<string, any>, a1: HTMLElement) => void);
  native?: boolean;
}
export interface SplitPaneDef {
  id?: string;
  content?: (HTMLElement | string);
  size?: number;
  min?: number;
  max?: number;
  label?: string;
}
export interface SplitPaneOptions {
  direction?: ('horizontal' | 'vertical');
  panes: SplitPaneDef[];
  persistKey?: string;
  step?: number;
  label?: string;
}
export interface SwitchOptions {
  label?: string;
  help?: string;
  value?: boolean;
  disabled?: boolean;
}
export interface TabDef {
  id: string;
  label: string;
  content?: (HTMLElement | string | (() => (HTMLElement | string)));
  badge?: (string | number);
  disabled?: boolean;
  closable?: boolean;
}
export interface TabsOptions {
  tabs: TabDef[];
  value?: string;
  orientation?: ('horizontal' | 'vertical');
  manual?: boolean;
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
  calendar?: (string | Record<string, any>);
  businessOnly?: boolean;
  min?: string;
  max?: string;
  required?: boolean;
  label?: string;
}
export interface TreePickerOptions {
  nodes: TreeNode[];
  loadChildren?: ((a0: Record<string, any>) => Promise<any[]>);
  search?: ((a0: string) => Promise<{ node: Record<string, any>; path: Record<string, any>[] }[]>);
  multiple?: boolean;
  value?: string[];
  inline?: boolean;
  label?: string;
  placeholder?: string;
}
export interface TreeNode {
  id: string;
  label: string;
  detail?: string;
  children?: TreeNode[];
  hasChildren?: boolean;
  disabled?: boolean;
}
/** A visible row of the tree. */
export interface TreeRow {
  node: TreeNode;
  depth: number;
  branch: boolean;
  expanded: boolean;
  state: ('checked' | 'mixed' | 'unchecked');
  status: string | null;
  match: boolean;
}
export interface WhatIfOptions {
  mode?: ('slider' | 'stepper' | 'range');
  label?: string;
  min?: number;
  max?: number;
  step?: number;
  value?: (number | number[]);
  format?: ((a0: number) => string);
  call?: ((a0: (number | number[])) => Promise<any>);
  describe?: ((a0: any) => string);
  debounce?: number;
}
/** The states an earlier approval may be in. */
export declare const APPROVAL_STATES: readonly string[];
/** Each risky path with its value, or "not in the request" when the payload has nothing there. */
export declare function riskyFields(payload: any, paths: string[]): { path: string; present: boolean; value: any }[];
/** The payload as rows of a tree (every object and array a row with its children after it), each marked when its path is risky. */
export declare function payloadRows(payload: any, risky?: string[]): { path: string; key: string; depth: number; value: any; branch: boolean; risky: boolean; size: number }[];
/** The approvals as the panel lists them: a void one says "void: <reason>", an amended request voids every earlier one on screen only. */
export declare function approvalRows(list: ApprovalEntry[], amended?: boolean): { who: string; at: any; state: string; text: string; void: boolean }[];
/** The letter that triggers each action (the first letter of its label when unique among the actions and not one of the panel's own keys). */
export declare function actionKeys(actions: { id: string; label: string }[], taken?: string[]): Record<string, string>;
/** What an amendment changed: the leaf changes and the two JSON texts (for a diff). */
export declare function amendment(before: any, after: any): { rows: { path: string; old: any; value: any }[]; before: string; after: string };
/** A time as milliseconds, or null. */
export declare function deadlineMs(v: any): number | null;
/** The part's name. */
export declare const APPROVAL_PART: string;
