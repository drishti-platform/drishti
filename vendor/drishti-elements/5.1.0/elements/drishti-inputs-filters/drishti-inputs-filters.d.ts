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
/* drishti-inputs-filters 5.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** A field the bar may filter. */
export interface FilterField {
  id: string;
  label?: string;
  type?: ('set' | 'number' | 'text' | 'date' | 'list');
  options?: ((string | { value: string; label: string }))[];
  members?: ((a0: string) => (Promise<any[]> | any[]));
}
/** What the bar holds and emits: the filter model (a column id to its filter) and the quick search text. */
export interface FilterBarValue {
  model: Record<string, import('../drishti-values/drishti-values').ColumnFilter>;
  quickFilter: string;
}
export interface FilterBarOptions {
  fields: FilterField[];
  model?: Record<string, import('../drishti-values/drishti-values').ColumnFilter>;
  bus?: import('../drishti-kernel/drishti-kernel').EventBus;
  coordinator?: Record<string, any>;
  channel?: string;
  quick?: boolean;
  asOf?: string;
  calendar?: string;
  label?: string;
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
/** A slider, stepper or range whose value is asked of the server once it rests. Events: input {value}, change {value}, result {value, result}, error {error}. */
export declare class WhatIf {
  constructor(host: HTMLElement, options: WhatIfOptions);
  /** Sets the value (kept within min and max, on the step; a range's ends put in order); with ask, the server is asked once it rests. */
  set(v: (number | number[]), ask?: boolean): void;
  /** Asks the server about the value now (an answer to an older value that arrives later is dropped). */
  ask(): Promise<void>;
  /** The value (a number, or [low, high] for a range). */
  getValue(): (number | number[]);
  /** Sets the value without asking the server or an event. */
  setValue(v: (number | number[])): void;
  /** Moves the focus to the control (the first thumb of the slider, or the stepper's field). */
  focus(): void;
  /** Stops a pending call and takes the control out. */
  destroy(): void;
  [member: string]: any;
}
/** The operators by field type, with their words. */
export declare const QUERY_OPS: any;
/** A query as text ("desk = Rates AND var > 100"; a value with a space is quoted; in takes a list: desk in (Rates, FX)). */
export declare function queryText(conds: QueryCondition[]): string;
/** The conditions of a query text; throws in words at the first thing it cannot read. */
export declare function parseQuery(text: string, fields?: QueryField[]): QueryCondition[];
/** The chips and the add row. Events: change {value, text}. */
export declare class QueryBuilder {
  constructor(host: HTMLElement, options: QueryBuilderOptions);
  /** Takes condition i out. */
  remove(i: number): void;
  /** The conditions. */
  getValue(): QueryCondition[];
  /** The query as text. */
  getText(): string;
  /** Sets the conditions (a list, or a query text), without an event. */
  setValue(v: (QueryCondition[] | string)): void;
  [member: string]: any;
}
/** The filter bar's model: fields, the filter model, the chips' words and every edit. */
export declare class FilterModelBar {
  constructor(o: { fields: FilterField[]; model: Record<string, any>; quickFilter: string });
  /** A field by id. */
  field(id: string): FilterField | null;
  /** The chips: each filtered field and its words. */
  chips(): { id: string; label: string; text: string }[];
  /** Sets one field's filter (null takes it away). */
  set(id: string, filter: Record<string, any> | null): void;
  /** Keeps a set's members (none: the filter goes). */
  setMembers(id: string, values: any[]): void;
  /** A number or text condition; a value that does not read takes nothing and says why. */
  setCondition(id: string, op: string, text: string, textTo?: string): string | null;
  /** A date range: a preset (it moves with the business date) or two ends as typed. */
  setDates(id: string, r: { preset: string; from: string; to: string; asOf: string; calendar: string }): string | null;
  /** Takes every filter away (and the quick filter). */
  clear(): void;
  /** What the bar emits: the model (a copy), the quick filter. */
  payload(): { model: Record<string, any>; quickFilter: string };
  [member: string]: any;
}
/** The filter bar. Events: change {model, quickFilter}; the same payload on the bus under the channel. */
export declare class FilterBar {
  constructor(host: HTMLElement, options: FilterBarOptions);
  /** Draws the chips. */
  render(): void;
  /** Opens a field's editor under an anchor. */
  edit(id: string, anchor?: Element): Promise<void>;
  /** The filter model and the quick filter. */
  getValue(): { model: Record<string, any>; quickFilter: string };
  /** Sets the filters (and tells the bus). */
  setValue(v: { model: Record<string, any>; quickFilter: string }): void;
  [member: string]: any;
}
/** Starts drishti-inputs-filters in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements. */
export declare function install(root: Window): void;
