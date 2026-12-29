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
/* drishti-inputs-more 5.0.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
export interface AccordionSection {
  id: string;
  label: string;
  content?: (string | Node | (() => (string | Node)));
  detail?: string;
  disabled?: boolean;
}
export interface AccordionOptions {
  sections: AccordionSection[];
  value?: string[];
  single?: boolean;
  collapsible?: boolean;
  level?: number;
  label?: string;
}
export interface MaskedInputOptions {
  mask: string;
  label?: string;
  value?: string;
  valueAs?: ('text' | 'raw');
  upper?: boolean;
  placeholder?: string;
  help?: string;
  required?: boolean;
  disabled?: boolean;
  readOnly?: boolean;
}
export interface NumberInputOptions {
  label?: string;
  value?: number | null;
  min?: number;
  max?: number;
  step?: number;
  bigStep?: number;
  decimals?: number;
  grouping?: boolean;
  prefix?: string;
  suffix?: string;
  locale?: string;
  placeholder?: string;
  help?: string;
  required?: boolean;
  disabled?: boolean;
  readOnly?: boolean;
  buttons?: boolean;
}
export interface SliderOptions {
  label?: string;
  min?: number;
  max?: number;
  step?: number;
  bigStep?: number;
  range?: boolean;
  value?: (number | number[]);
  decimals?: number;
  prefix?: string;
  suffix?: string;
  format?: ((a0: number) => string);
  ticks?: ((number | { value: number; label: string }))[];
  showValue?: boolean;
  help?: string;
  disabled?: boolean;
  readOnly?: boolean;
}
export interface TagsInputOptions {
  label?: string;
  value?: string[];
  suggestions?: ((string | { value: string; label: string; detail: string }))[];
  only?: boolean;
  max?: number;
  unique?: boolean;
  check?: ((a0: string) => string | null);
  pattern?: string;
  separators?: string[];
  placeholder?: string;
  help?: string;
  required?: boolean;
  disabled?: boolean;
  readOnly?: boolean;
}
export interface WizardStep {
  id: string;
  label: string;
  content?: (string | Node | (() => (string | Node)));
  check?: (() => (string | boolean | null | Promise<(string | boolean | null)>));
  optional?: boolean;
  disabled?: boolean;
}
export interface WizardOptions {
  steps: WizardStep[];
  value?: string;
  linear?: boolean;
  label?: string;
  level?: number;
  words?: { back?: string; next?: string; finish?: string; cancel?: string };
  cancel?: boolean;
}
/** How many decimals a number is written with (0.25 has 2, 1e-7 has 7, 10 has 0). */
export declare function decimalsOf(n: number): number;
/** A number within its bounds and on its step (counted from min, or from 0 with no min), rounded to the step's decimals. */
export declare function fitNumber(v: number, o?: { min?: number; max?: number; step?: number }): number;
/** A number moved by a count of steps, then kept within its bounds and on its step. */
export declare function stepNumber(v: number | null, count: number, o?: { min?: number; max?: number; step?: number }): number;
/** A value's place on a track from 0 to 1 (a value outside the bounds is at an end). */
export declare function ratioOf(v: number, min: number, max: number): number;
/** The value at a place on a track from 0 to 1, on its step. */
export declare function valueAt(ratio: number, o: { min: number; max: number; step?: number }): number;
/** The characters a mask accepts: 9 a digit, A a letter, * a letter or a digit; \ makes the next character a fixed mark. */
export declare const MASK_SLOTS: Record<string, RegExp>;
/** A mask read once: each place a slot (with its test) or a fixed mark. */
export declare function parseMask(mask: string): { slot: boolean; test?: RegExp; ch: string }[];
/** Lays a mask over typed text: the characters that fit the slots are kept in order (fixed marks typed by the person are skipped, others that fit no slot are dropped), the fixed marks are put back up to the last character kept. */
export declare function applyMask(mask: string, typed: string, o?: { upper?: boolean }): { text: string; raw: string; complete: boolean; slots: number };
/** Where the caret goes in the masked text so that it stands after the same count of kept characters as before. */
export declare function caretAfter(mask: string, count: number): number;
/** How many of a text's characters before a place are kept by the mask (what the caret stands after). */
export declare function keptBefore(mask: string, text: string, at: number): number;
/** The text a mask shows before anything is typed: each slot as a place-holder character. */
export declare function maskPlaceholder(mask: string, blank?: string): string;
/** Tags read from typed or pasted text: split at commas, semicolons and new lines (or the given separators), trimmed, empty ones dropped. */
export declare function splitTags(text: string, separators?: string[]): string[];
/** Tags added to a list by the rules: a duplicate (in any case) is refused, past max is refused, a tag a check refuses is refused. */
export declare function addTags(list: string[], adding: string[], o?: { max?: number; unique?: boolean; check?: ((a0: string) => (string | boolean | null)); caseSensitive?: boolean }): { tags: string[]; added: string[]; refused: { tag: string; why: string }[] };
/** The steps of a wizard and where a person may go: the steps before the current one and the next are open; with linear false, any step is (but Finish still asks every step that is not optional to be done). */
export declare class WizardModel {
  constructor(steps: { id: string; optional?: boolean; disabled?: boolean }[], o?: { linear?: boolean; value?: string });
  /** The current step's id. */
  current(): string | null;
  /** The index of a step, or -1. */
  indexOf(id: string): number;
  /** Whether a person may go to a step now: not disabled, and (linear) at or before the current one, or after it with every step between done (the current step's own check is the caller's, before the move). */
  canGo(id: string): boolean;
  /** Goes to a step when allowed (the current step is marked done when the move is forward). */
  go(id: string): boolean;
  /** The id of the next step that is not disabled, or null on the last. */
  nextId(): string | null;
  /** The id of the previous step that is not disabled, or null on the first. */
  previousId(): string | null;
  /** Whether the current step is the last that is not disabled. */
  isLast(): boolean;
  /** The steps that must be done before Finish and are not (the current one counts as done when it is checked at Finish). */
  missing(currentDone?: boolean): string[];
  /** Each step's state for drawing: current, done, open (may be gone to) or locked. */
  states(): ({ id: string; state: ('current' | 'done' | 'open' | 'locked'); optional: boolean; disabled: boolean })[];
  [member: string]: any;
}
/** A number input with a stepper. Events: change {value}, invalid {text, reason}. */
export declare class NumberInput {
  constructor(host: HTMLElement, options: NumberInputOptions);
  /** Moves the value a count of steps (as Up, Down, Page Up and Page Down do), with a change event. */
  step(count: number): void;
  /** The value, or null when the field is empty. */
  getValue(): number | null;
  /** Sets the value (kept within the bounds and on the step), without an event. */
  setValue(v: (number | string) | null): void;
  /** The value as a surrounding form submits it: the plain number, or null when empty. */
  formValue(): string | null;
  /** Why the value is not valid, for a surrounding form, or null when it is. */
  validity(): { flags: Record<string, boolean>; message: string; anchor: HTMLElement } | null;
  /** Turns the input off for use, or back on. */
  setDisabled(off: boolean): void;
  /** Makes the input read-only (shown and focusable, not changed), or editable again. */
  setReadOnly(on: boolean): void;
  /** Moves the focus to the field. */
  focus(): void;
  [member: string]: any;
}
/** A slider of one value or of a range. Events: input {value} while it moves, change {value} when it rests (a key, or the pointer let go). */
export declare class Slider {
  constructor(host: HTMLElement, options: SliderOptions);
  /** The value: a number, or [low, high] for a range. */
  getValue(): (number | number[]);
  /** Sets the value (kept within the bounds and on the step; a range's ends put in order), without an event. */
  setValue(v: (number | string | ((number | string))[])): void;
  /** The value as a surrounding form submits it: the number, or "low,high" for a range. */
  formValue(): string;
  /** Turns the slider off for use, or back on. */
  setDisabled(off: boolean): void;
  /** Makes the slider read-only (shown and focusable, not moved), or movable again. */
  setReadOnly(on: boolean): void;
  /** Moves the focus to the (first) thumb. */
  focus(): void;
  [member: string]: any;
}
/** A text input with a mask. Events: input {value, raw, complete} as it is typed, change {value, raw, complete} when it is left, invalid {text, reason}. */
export declare class MaskedInput {
  constructor(host: HTMLElement, options: MaskedInputOptions);
  /** The value: the masked text, or the characters alone (valueAs 'raw'); empty when nothing is typed. */
  getValue(): string;
  /** The characters typed, without the fixed marks. */
  getRaw(): string;
  /** Whether every slot of the mask is filled. */
  isComplete(): boolean;
  /** Sets the value (the characters alone or the masked text), without an event. */
  setValue(v: string | null): void;
  /** The value as a surrounding form submits it, or null when empty. */
  formValue(): string | null;
  /** Why the value is not valid, for a surrounding form, or null when it is. */
  validity(): { flags: Record<string, boolean>; message: string; anchor: HTMLElement } | null;
  /** Turns the field off for use, or back on. */
  setDisabled(off: boolean): void;
  /** Makes the field read-only, or editable again. */
  setReadOnly(on: boolean): void;
  /** Moves the focus to the field. */
  focus(): void;
  [member: string]: any;
}
/** A tags input. Events: change {value, added, removed}, invalid {text, reason}. */
export declare class TagsInput {
  constructor(host: HTMLElement, options: TagsInputOptions);
  /** Adds the tags in a text (split at the separators), by the rules; what is refused is said in words. With a change event when any was added. */
  add(text: string): string[];
  /** Removes the tag at an index. */
  remove(i: number, emit?: boolean): void;
  /** The tags. */
  getValue(): string[];
  /** Sets the tags (duplicates dropped, the rules not asked), without an event. */
  setValue(v: (string[] | string)): void;
  /** The value as a surrounding form submits it: one entry per tag under the element's name, or null when there is none. */
  formValue(): FormData | null;
  /** Why the value is not valid, for a surrounding form, or null when it is. */
  validity(): { flags: Record<string, boolean>; message: string; anchor: HTMLElement } | null;
  /** Turns the input off for use, or back on. */
  setDisabled(off: boolean): void;
  /** Makes the tags read-only (shown, none added or removed), or editable again. */
  setReadOnly(on: boolean): void;
  /** Moves the focus to the text field. */
  focus(): void;
  [member: string]: any;
}
/** An accordion. Events: change {value, id, open}. */
export declare class Accordion {
  constructor(host: HTMLElement, options: AccordionOptions);
  /** Opens or closes a section (single: opening one closes the other). */
  toggle(id: string, tell?: boolean): void;
  /** Opens or closes a section. */
  setOpen(id: string, open: boolean, tell?: boolean): void;
  /** The ids of the open sections, in their order. */
  getValue(): string[];
  /** Opens exactly these sections (single: the first of them), without an event. */
  setValue(v: (string[] | string)): void;
  /** A section's panel element (for a page that fills it itself). */
  panel(id: string): HTMLElement | null;
  /** Moves the focus to the first heading that is not disabled. */
  focus(): void;
  [member: string]: any;
}
/** A wizard. Events: step {value, previous}, refused {value, reason}, finish {value}, cancel {value}. */
export declare class Wizard {
  constructor(host: HTMLElement, options: WizardOptions);
  /** Goes to the next step once the current step's check passes. */
  next(): Promise<boolean>;
  /** Goes back a step (no check is asked). */
  back(): boolean;
  /** Goes to a step: back to any step before, forward (linear) only past done steps, once the current step's check passes. */
  goTo(id: string): Promise<boolean>;
  /** Finishes: the current step's check, then every step that is not optional must be done; the event finish. */
  finish(): Promise<boolean>;
  /** The current step's id. */
  getValue(): string | null;
  /** Goes to a step without its check and without an event (a page restoring where a person was): every step before it counts as done. */
  setValue(id: string): void;
  /** A step's panel element (made if it was not), for a page that fills it itself. */
  panel(id: string): HTMLElement | null;
  /** Moves the focus to the current step's heading. */
  focus(): void;
  [member: string]: any;
}
/** Starts drishti-inputs-more in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements. */
export declare function install(root: Window): void;
