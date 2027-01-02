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
# Security policy (CSP)

Elements runs under a strict Content-Security-Policy. No inline script, no inline style and no `unsafe-eval` are needed.

```
default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data: blob:; worker-src 'self'
```

`worker-src 'self'` is needed only for work done in workers (the grid's data worker, a large graph's layout, the maths worker). Without it the same work runs on the page.

## Trusted Types

A page may add:

```
require-trusted-types-for 'script'; trusted-types drishti-elements
```

Every place a library turns text into markup goes through the one policy named `drishti-elements`. To use your own sanitizer, call `useHtmlSanitizer(fn)` from `drishti-kernel`.

## Text you did not write

Show untrusted text (messages, model answers, notes) with `drishti-inert`, or in a painted view's markdown and thread panels. Scripts, handlers, images and links in it do nothing.

A ViewModel from a server you do not control can draw text, shapes, links and actions, but it cannot run code, and its data addresses must be on an allowed origin ([VIEWS.md](../VIEWS.md)).

To report a security problem, see [SECURITY.md](../../SECURITY.md). Official releases are checked with `SHA256SUMS.txt`; signing is for builds of your own.
