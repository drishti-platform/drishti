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
/* drishti-inputs-approval 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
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
  schema?: import('../drishti-inputs-forms/drishti-inputs-forms').FieldSchema;
  hash: string;
  risky?: string[];
  context?: { label: string; text: string; tone?: string }[];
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
