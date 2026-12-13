<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  This file is the confidential and proprietary property of Ashutosh Sinha.
  Unauthorised copying, use, modification, distribution or disclosure of this
  file, via any medium, is strictly prohibited except with the express prior
  written permission of the copyright holder.

  See the LICENSE file in the root of this repository for the full terms.
-->
# Tutorial 4 · Share and collaborate

Send a colleague exactly what you are looking at, date included, and talk about it where the numbers are. In this tutorial you share a currency pair's view as of a past day with a second person, who sees it with **her own** access, write in the view's discussion and mention her, and watch her answer arrive in your inbox.

## Time to complete

About 25 minutes.

## Before you start

- [Tutorial 1, Part A](01-first-15-minutes.md#part-a--install-start-and-look-around) done, with sign-in **on**: sharing needs two people.
- Two browsers or two sessions: one for you (the development administrator), one for Vera, a colleague you create in Step 1. (A second private window is the easy way; each sign-in replaces the session of the same window.)
- The demo lakes built (Part A), so the shared view can be pinned to a past date: use the day before the lakes' last date, as printed by `lake demo`.

## What you will learn

- how to make a second user, and why her view can differ from yours;
- the **Share** dialog: a note, a date, the controls and filters you had set;
- the bell, the inbox and what the recipient opens;
- **Discussion**: threads on a view or a panel, `@mentions`, quoting a number as `{...}`;
- what masking does to a shared number.

## Step 1 · Make a colleague

Open **Admin**, then **Users**, and press **New user**: user name `vera`, display name `Vera Lim`, the role `viewer`, an email address, a password of at least ten characters with letters and digits, and tick *must change password* only if you
want that to be part of your test. (Roles and packs per user are explained in [ADMIN_GUIDE.md](../guides/ADMIN_GUIDE.md).)

![Admin, Users: Vera with the role viewer](img/t08/00-users.jpg)

You should see Vera in the list with the role `viewer`. The bundled `viewer` role cannot see the fields the site masks (`drishti.security.redact`, a list of field names in the server's settings): that matters in Step 4. To follow Step 4 with stock data, an administrator adds `MID` to that list and restarts the server before you begin.

**From the command line** there is no user command: users are an administrator's page (a personal API token cannot create one), and the list is one call from a signed-in
session, `GET /api/v1/admin/users`; each entry carries `username`, `displayName`, `email`, `roles`, `enabled`, `mustChangePassword` and `locked`.

## Step 2 · Pin a view to a date, then share it

Sign in as yourself, pick the day before the latest date in the date box and open `FX FX-EURUSD`. Whatever controls and filters a panel offers in its header, what you choose is in the page's address, so a link reproduces it. Press `Alt+S` (or **Share** in the title line).

![The share dialog: To, a note and Send](img/t08/02-share-dialog.jpg)

![Sent to 1 person](img/t08/03-share-sent.jpg)

Type `ver` in **To** and press Enter to pick `Vera Lim` (you can also pick a role: everyone who holds it), write a note, and press `Ctrl+Enter` or **Send**. You should see the dialog name what is shared (*the whole view* as of the date, with your controls and
filters), a **Copy link** button, and an option to start a discussion on the view alongside.

You should see `Sent to 1 person.` Nothing is emailed by default: the share goes to Vera's inbox and bell.

## Step 3 · The recipient opens it

Sign in as `vera` in the other window.

![The bell with a count](img/t08/04-bell.jpg)

![The inbox: one share from the administrator](img/t08/05-inbox.jpg)

![The shared view as Vera sees it, with the banner and the pinned date](img/t08/06-shared-view.jpg)

![The same share on a phone: one column](img/t08/07-shared-phone.jpg)

You should see a count on the bell. Click it (or press `Alt+I`).

You should see one row: *Shared by Drishti dev admin*, the time, the title of the view and your note. Filter the inbox by *Shares*, *Mentions*, *Replies* or *Alerts*, or mark all as read. Open the row.

You should see a banner at the top: *Shared by Drishti dev admin*, your note, and a **Reply** box. Below it the banner says *You are seeing <date> as known at ... as it was shared*, with **Go live** to
leave the pinned date. The view is drawn **for Vera**: whatever her roles do not allow is masked (`•••`) even though you saw it: with `MID` on the site's list, her *Mid* reads `•••` where yours shows the rate. A note that quotes a masked number in `{...}` reads `•••` for her too, and the
picture of a shared panel is rendered with the rights of the sender *and* the recipient, whichever is less.

On a phone the same share is one column: the banner, the date notice and the title above the first panel.

## Step 4 · Discuss it, and mention her

Back as yourself, on the same view, press `Alt+N` (or **Discussion**). In the drawer type `@ver` and press Enter to pick Vera, then ` is this the rate we agreed? the page says {` and type `mid` to pick the field to quote (*Mid*, `MID`), Enter, and finish the sentence.

![Writing a comment: a mention and a quoted field](img/t08/08-discussion-write.jpg)

![The comment posted as the first message of a thread](img/t08/09-discussion-posted.jpg)

You should see a suggestion list for the mention and another for the `{` quote (fields of the view). A `{...}` in a comment is filled **when the reader opens it**, with the reader's own view of the value: you see the rate, Vera sees `•••`
because the field is masked for her, and a field she may see shows its value. Press `Ctrl+Enter` to post.

You should see your comment as the first message of a thread on *The whole view* (a thread can also belong to one panel: use the speech-bubble icon in a panel's header), with **Reply**, **Following** and
**Mute** under it. A thread can be edited by its author, resolved, and followed or muted by anyone in it.

## Step 5 · Vera answers

As Vera, open the inbox.

![Vera's inbox: a mention](img/t08/10-mention-inbox.jpg)

![Vera's reply under the comment](img/t08/11-reply.jpg)

You should see a new row, *Drishti dev admin mentioned you*, with the text. Open the view, press `Alt+N` and answer.

You should see Vera's reply under your comment, any value she quotes shown as *she* may see it. Back in your own window the bell now shows a reply; the thread is followed by both of you, and the **Viewed by** list in the title line says who has looked at the view.

## Tidy up

Vera's account and the shared view stay until you remove them. **In the UI:** as the administrator open **Admin → Users**, press **Delete** on the row of `vera` and confirm; her preferences, inbox, tokens and Build designs go with the account (the shares she sent stay as the record).
**From the command line:**

```bash
curl -s -X DELETE -H "Authorization: Bearer $DRISHTI_TOKEN" http://localhost:18480/api/v1/admin/users/vera
```

You should see no answer body (HTTP 204) and `vera` gone from Admin → Users. There is no YAML for this step: accounts are rows of the identity store, not files.

## Next steps

- [Tutorial 2 · Look up anything](02-look-up-anything.md): the views you share.
- [USER_GUIDE.md](../guides/USER_GUIDE.md): sharing, the inbox and discussion, as reference.

## If something goes wrong

| You see | Do this |
|---|---|
| `Sent to 0 people` or the person is not offered | the user does not exist, is disabled, or may not open that kind of entity |
| the recipient sees `•••` | her roles mask that field: by design |
| `Share denied` | the share was to somebody else, or its link has expired |
| the bell stays at 0 | the bell counts unread items every few seconds: reload the page |
