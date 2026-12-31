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
# Confirm a change before it is applied

```example guard-reason
```

`guardedAction` shows what will happen, asks for a reason (and, if you wish, a typed word) and hands you one answer. Your server applies the change and
must check it again: the dialog is a courtesy to the reader, not a security control.

```js
const answer = await Drishti.elements.inputs_forms.guardedAction({
  title: 'Switch off 2 engines',
  preview: [{ id: 'cva', text: 'Switch off the CVA engine', blocks: ['the nightly CVA run'] }],
  reason: 'required',
  actions: [{ id: 'apply', label: 'Apply' }],
  run: (a) => api.post('/switches', { reason: a.reason, hash: a.hash }),
});
if (!answer.ok) { /* answer.why: 'cancelled' or 'expired' */ }
```
