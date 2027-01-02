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
# Security

## Reporting a problem

Report a suspected vulnerability privately through GitHub's private vulnerability reporting: on the repository's **Security** tab, choose
**Report a vulnerability**. Please do not open a public issue for it. Include the version of Drishti
Elements, the library, the browser, what an attacker can do and the smallest page or input that shows it.

## What happens next

1. The report is acknowledged within five working days.
2. It is reproduced and its severity assessed; you are told the result and the expected fix release.
3. A fix is released as a new version (a released version is never changed): a patch release of the current major, and of the previous major while
   it is supported ([docs/POLICY.md](docs/POLICY.md#upgrade-promise)).
4. An advisory is published with the release: what was affected, which versions, how to upgrade, and any way to avoid it in the meantime. The
   CHANGELOG entry links to it. The reporter is credited if they wish.

Please give time for the fix to be released before writing about the problem in public.

## Vendored engines

Third-party code is copied into `vendor/`, never fetched at run time or build time. [vendor/VENDOR.md](vendor/VENDOR.md) lists each engine with its
version, licence, source and, where it was changed, the changes. Their security updates reach an application like this:

- the upstream projects' releases and advisories are checked before every release of Elements and when a problem is reported;
- a fix is taken by vendoring the fixed upstream version (changes are applied again and described in the engine's `PATCHED.md`), in a patch release;
- where an upstream line is no longer maintained, the fix is made in the vendored copy and described the same way, until the engine is replaced.

Each release also carries `drishti-elements.cdx.json`, a software bill of materials (CycloneDX) of every library and vendored component with its
version, licence and hashes, so a scanner can match them against published advisories.

Verify a downloaded release zip with `SHA256SUMS.txt`, published beside it, before using it; you can sign your own builds with `cli.py sign`
([docs/topics/installing.md](docs/topics/installing.md#checking-a-download-and-signing-your-own-builds)).

Do not swap a file under `vendor/` in place: the release lists every file's SHA-384, and the libraries are tested with the versions listed.

## What Elements does in the page

No network request to anywhere but the application's own server, no `eval`, a strict Content-Security-Policy and Trusted Types are supported:
see [docs/topics/installing.md](docs/topics/installing.md#content-security-policy).

## The gallery's Playground

The Playground page of the gallery runs the reader's own HTML and JavaScript against the real libraries, to show what an element does. It
is a documentation tool and nothing else: it is never offered as an application surface or as a target of generated pages (generated code
runs in `drishti-sandbox`, which contains code nobody on the page wrote), and no product page mounts its frame (a static test holds this).

- Every run draws in a new frame `gallery/drishti_playground-frame.html` with `sandbox="allow-scripts"` and no same origin, served or opened
  from the file system: no cookie, no storage, no access to the gallery page.
- The frame carries the policy below in its own `<meta http-equiv="Content-Security-Policy">` (all of it but `frame-ancestors`, which a
  meta cannot carry), so a host that forgets the header, or a reader who opens the gallery from the file system, still gets the wall.
- **A host that serves the gallery should still send the frame's policy** with `drishti_playground-frame.html` (only the header carries
  `frame-ancestors`):
  `Content-Security-Policy: default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval'; style-src 'unsafe-inline'; img-src data:; font-src data:; frame-ancestors 'self'`.
  The gallery's own pages keep the strict policy of [installing](docs/topics/installing.md#content-security-policy); only this frame
  allows inline code, because the code it runs is what the reader typed.
