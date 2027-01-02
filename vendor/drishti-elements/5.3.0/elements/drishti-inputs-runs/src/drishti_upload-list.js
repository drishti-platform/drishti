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
/* The file list of an upload (Elements 5.3; Rachana level 1.13, 2.21.4), drawn as a large drop area ("Drop files here", the
   look of a "Choose files" button, then the accepted endings, the size ceiling and the most files in one line), and under it one card per
   file with its name, size, state in words ("Uploading 62 %", "Ready", "Checks failed", "Refused"), its own progress bar, the server's
   check words and Cancel (while it goes up) or Remove. The element holds no address and sends no byte: a chosen file raises `send {id, file}`
   and the host sends it to the contract's door, reporting back with setProgress, setReply and setRefused. Only a reply the server accepted
   (a handle, every check ok) becomes a value; `files {files}` says the accepted replies (handle, name, bytes, mediaType, checks: nothing
   else of a reply is kept, so a hash never reaches the page). A file of an ending the field does not take, above the size ceiling or
   above the most files is a refused card at once and is never sent. `ready {ready}` says whether every card is Ready (a host keeps its
   Load button off until then). Text only (textContent). The element contract is docs/element-contracts/drishti-upload-list.md. */
import { tx, announce } from '../../drishti-kernel/src/drishti_index.js';
import { InputBase, uid, button, FileDrop, acceptedName } from '../../drishti-inputs-core/src/drishti_index.js';
import { plainText } from './drishti_runs-model.js';
import { replyFacts, refusedWords, maxFiles, endings, sizeText, limitBytes, zoneHint, stateWords } from './drishti_upload-model.js';

/**
 * The settings of an upload list (docs/element-contracts/drishti-upload-list.md).
 * @typedef {Object} UploadListOptions
 * @property {string[]} [accept] the name endings taken ('.jsonl'); none: any file
 * @property {number} [multiple=1] the most files; with 1 a new file replaces the old
 * @property {number} [maxBytes] the size ceiling said in the zone; a larger file is a refused card, never sent
 * @property {string} [label='Files'] the name of the group, shown above the zone
 * @property {string} [hint] the zone's line (default: the endings, the ceiling and the most files)
 * @property {boolean} [disabled=false] nothing can be chosen or removed
 */

/**
 * Chosen files on their way to the server. Events: send {id, file}, remove {id, handle}, files {files}, refused {name, reason}, ready {ready}.
 */
export class UploadList extends InputBase {
  /**
   * @param {HTMLElement} host
   * @param {UploadListOptions} options
   */
  constructor(host, options) {
    super(host, options, 'di-upload');
    const o = this.o;
    this.id = uid('upload');
    this.max = maxFiles(o.multiple);
    this.limit = limitBytes(o.maxBytes);
    this.ends = endings(o.accept);
    this.items = [];                                  // {id, file, name, bytes, state: 'sending'|'done'|'refused', percent, reply, words, checks}
    this.seq = 0;
    this.sent = '';                                   // the handles last said by `files`
    this.wasReady = false;
    host.setAttribute('role', 'group');
    const label = plainText(o.label);
    host.setAttribute('aria-label', label || tx('Files'));
    if (label) { host.appendChild(this.el('p', { cls: 'di-upload-label', text: label, attrs: { 'aria-hidden': 'true' } })); }
    const zone = this.el('div', { cls: 'di-upload-drop' });
    this.list = this.el('ul', { cls: 'di-upload-files', attrs: { 'aria-label': tx('Chosen files') } });
    host.append(zone, this.list);
    // the zone checks nothing itself (every refusal is a card here); the file dialog still offers only the accepted endings
    this.drop = new FileDrop(zone, { label: tx('Choose files or drop them here'), multiple: this.max > 1, disabled: !!o.disabled });
    if (this.ends.length) { this.drop.input.setAttribute('accept', this.ends.join(',')); }
    if (this.drop.folderBtn) { this.drop.folderBtn.hidden = true; }                   // an upload contract takes files, not folders
    this.drop.zone.classList.add('di-upload-zone');
    this.drop.title.textContent = '';
    this.drop.title.className = 'di-upload-title';
    this.chooser = this.el('span', { cls: 'di-btn di-upload-choose', text: tx('Choose files'), attrs: { 'aria-hidden': 'true' } });
    this.drop.note.textContent = o.hint || zoneHint(this.ends, this.limit, this.max);
    this.drop.zone.insertBefore(this.chooser, this.drop.note);
    this.over = false;
    this.title();
    const on = (n, fn) => { zone.addEventListener(n, fn); };
    on('dragenter', () => this.hover(true));
    on('dragover', () => this.hover(true));
    on('dragleave', (e) => { if (!e.relatedTarget || !this.drop.zone.contains(e.relatedTarget)) { this.hover(false); } });
    on('drop', () => this.hover(false));
    ['pick', 'refused'].forEach((n) => zone.addEventListener('drishti:' + n, (e) => e.stopPropagation()));
    this.drop.on('pick', (d) => this.add(d.files ? d.files.map((x) => x.file) : [d.file]));
  }

  /** @private the zone's words: empty, with files, or while files are held over it */
  title() {
    this.drop.title.textContent = this.over ? tx('Release to upload') : this.items.length ? tx('Drop more files here') : tx('Drop files here');
  }

  /** @private files held over the zone */
  hover(on) {
    if (this.o.disabled || this.over === on) { return; }
    this.over = on;
    this.drop.zone.classList.toggle('di-upload-over', on);
    this.title();
  }

  /** @private a file not taken: a refused card (never sent), said once and as an event */
  refuse(file, reason) {
    const it = { id: this.id + '-' + (++this.seq), file: null, name: String(file.name), bytes: file.size, state: 'refused', percent: 0, reply: null, words: reason, checks: [] };
    this.items.push(it);
    this.draw(it);
    this.emit('refused', { name: it.name, reason: reason });
    announce(it.name + ': ' + reason, { document: this.doc });
  }

  /**
   * Takes chosen files (a drop does this). With one file allowed the new one replaces the old; a file of another ending, above the size
   * ceiling or above the most files is a refused card.
   * @param {File[]} files
   * @returns {void}
   */
  add(files) {
    if (this.o.disabled) { return; }
    files.forEach((file) => {
      if (this.ends.length && !acceptedName(file.name, this.ends)) {
        this.refuse(file, tx('This file type is not accepted. Accepted: {list}.', { list: this.ends.join(', ') }));
        return;
      }
      if (this.limit && file.size > this.limit) { this.refuse(file, tx('This file is larger than {size}.', { size: sizeText(this.limit) })); return; }
      if (this.max === 1) { this.items.slice().forEach((it) => this.remove(it.id)); }
      else if (this.items.filter((it) => it.state !== 'refused').length >= this.max) {
        this.refuse(file, tx('Not taken: at most {max} files.', { max: this.max }));
        return;
      }
      const it = { id: this.id + '-' + (++this.seq), file: file, name: String(file.name), bytes: file.size, state: 'sending', percent: 0, reply: null, words: '', checks: [] };
      this.items.push(it);
      this.draw(it);
      this.emit('send', { id: it.id, file: file });
    });
    this.title();
    this.sayReady();
  }

  /** @private the line of an id */
  item(id) { return this.items.find((it) => it.id === id); }

  /** @private one file's card, new or drawn again in its place; the focus on its button is kept */
  draw(it) {
    const had = it.line && this.doc.activeElement === it.removeBtn;
    const kind = it.state === 'refused' && it.checks.some((c) => !c.ok) ? 'failed' : it.state;
    const li = this.el('li', { cls: 'di-upload-file', data: { state: kind }, attrs: { 'aria-label': it.name } });
    const top = this.el('div', { cls: 'di-upload-top' });
    top.appendChild(this.el('span', { cls: 'di-upload-name', text: it.name }));
    top.appendChild(this.el('span', { cls: 'di-upload-size', text: sizeText(it.bytes) }));
    it.said = this.el('span', { cls: 'di-upload-state', text: stateWords(kind, it.percent) });
    top.appendChild(it.said);
    const sending = it.state === 'sending';
    it.removeBtn = button(this.doc, { label: sending ? tx('Cancel') : tx('Remove'), cls: 'di-upload-remove', disabled: !!this.o.disabled,
      attrs: { 'aria-label': sending ? tx('Cancel the upload of {name}', { name: it.name }) : tx('Remove {name}', { name: it.name }) },
      onClick: () => this.remove(it.id, true) });
    top.appendChild(it.removeBtn);
    li.appendChild(top);
    it.bar = null;
    if (sending) {
      it.bar = this.el('div', { cls: 'di-upload-bar', attrs: { role: 'progressbar', 'aria-valuemin': '0', 'aria-valuemax': '100', 'aria-label': tx('Upload of {name}', { name: it.name }) } });
      it.fill = this.el('div', { cls: 'di-upload-fill', attrs: { 'aria-hidden': 'true' } });
      it.bar.appendChild(it.fill);
      li.appendChild(it.bar);
      this.fillBar(it);
    }
    if (it.checks.length) {
      li.appendChild(this.el('ul', { cls: 'di-upload-checks', attrs: { 'aria-label': tx('Checks of {name}', { name: it.name }) } }, it.checks.map((c) => this.el('li', { data: { ok: String(c.ok) } }, [
        this.el('span', { cls: 'di-upload-verdict', text: c.ok ? tx('Passed') : tx('Failed') }),
        this.el('span', { text: c.words || c.name }),
      ]))));
    }
    if (it.words) { li.appendChild(this.el('p', { cls: 'di-upload-words', text: it.words })); }
    if (it.line) { it.line.replaceWith(li); } else { this.list.appendChild(li); }
    it.line = li;
    if (had) { it.removeBtn.focus(); }
  }

  /** @private the bar of a file on its way */
  fillBar(it) {
    it.fill.style.setProperty('--di-pct', it.percent + '%');
    it.bar.setAttribute('aria-valuenow', String(it.percent));
    it.said.textContent = stateWords('sending', it.percent);
  }

  /**
   * The host's report of bytes sent; ignored for a line that is gone or finished.
   * @param {string} id
   * @param {number} loaded
   * @param {number} [total] the file's size when not given
   * @returns {void}
   */
  setProgress(id, loaded, total) {
    const it = this.item(id);
    if (!it || it.state !== 'sending' || !Number.isFinite(Number(loaded))) { return; }   // a report that is not a number is not drawn
    const all = total > 0 ? total : it.bytes;
    it.percent = all > 0 ? Math.max(0, Math.min(100, Math.round(loaded * 100 / all))) : 0;
    this.fillBar(it);
  }

  /**
   * The server's typed reply. A failed check or no handle refuses the file.
   * @param {string} id
   * @param {Object} reply {handle, name, bytes, mediaType, checks: [{name, ok, words}]}
   * @returns {boolean} true when the file became a value
   */
  setReply(id, reply) {
    const it = this.item(id);
    if (!it || it.state !== 'sending') { return false; }
    const facts = replyFacts(reply);
    const why = refusedWords(facts);
    if (why !== null) { this.setRefused(id, facts.checks.some((c) => !c.ok) ? '' : why, facts.checks); return false; }
    it.state = 'done';
    it.reply = facts;
    it.checks = facts.checks;
    this.draw(it);
    announce(tx('{name} ready', { name: it.name }), { document: this.doc });
    this.say();
    return true;
  }

  /**
   * The server (or the host) refused the file: its words (or its failed checks) are shown and it is never a value.
   * @param {string} id
   * @param {string} [words]
   * @param {Array<{name: string, ok: boolean, words: string}>} [checks]
   * @returns {void}
   */
  setRefused(id, words, checks) {
    const it = this.item(id);
    if (!it || it.state !== 'sending') { return; }
    it.state = 'refused';
    it.checks = replyFacts({ checks: checks }).checks;
    const failed = it.checks.filter((c) => !c.ok).map((c) => c.words || c.name).filter(Boolean).join('; ');
    it.words = String(words || (failed ? '' : tx('The file was refused')));
    this.draw(it);
    announce(it.name + ': ' + (it.words || failed), { document: this.doc });
    this.sayReady();
  }

  /**
   * Drops a card and raises remove {id, handle} (handle '' while it was still going up: the host stops the send; nothing for a file that
   * was never sent).
   * @param {string} id
   * @param {boolean} [refocus] the reader pressed Remove or Cancel: the focus moves to the next card's button, else to the zone
   * @returns {void}
   */
  remove(id, refocus) {
    const at = this.items.findIndex((it) => it.id === id);
    if (at < 0) { return; }
    const it = this.items[at];
    this.items.splice(at, 1);
    it.line.remove();
    this.emit('remove', { id: id, handle: it.reply ? it.reply.handle : '' });
    this.say();
    this.title();
    if (refocus) { const next = this.items[Math.min(at, this.items.length - 1)]; (next ? next.removeBtn : this.drop.zone).focus(); }
  }

  /** @private raises files {files} when the accepted set changed */
  say() {
    const files = this.getValue(), key = files.map((f) => f.handle).join('\n');
    if (key !== this.sent) { this.sent = key; this.emit('files', { files: files }); }
    this.sayReady();
  }

  /** @private raises ready {ready} when it changed */
  sayReady() {
    const r = this.ready;
    if (r !== this.wasReady) { this.wasReady = r; this.emit('ready', { ready: r }); }
  }

  /**
   * Whether a file is still going up (a form holds its submit meanwhile).
   * @returns {boolean}
   */
  get busy() { return this.items.some((it) => it.state === 'sending'); }

  /**
   * Whether there is a file and every card is Ready (a host's Load stays off until then).
   * @returns {boolean}
   */
  get ready() { return this.items.length > 0 && this.items.every((it) => it.state === 'done'); }

  /**
   * The accepted replies, in the order of the files.
   * @returns {Array<{handle: string, name: string, bytes: number, mediaType: string, checks: Array}>}
   */
  getValue() { return this.items.filter((it) => it.state === 'done').map((it) => Object.assign({}, it.reply, { checks: it.reply.checks.map((c) => Object.assign({}, c)) })); }

  /**
   * Only empty can be set (a handle is the server's to give): drops every card.
   * @returns {void}
   */
  clear() { this.items.slice().forEach((it) => this.remove(it.id)); }

  /**
   * Turns the zone and every button off or on.
   * @param {boolean} off
   * @returns {void}
   */
  setDisabled(off) { this.o.disabled = !!off; this.drop.setDisabled(!!off); this.items.forEach((it) => this.draw(it)); }

  /**
   * Focuses the drop zone.
   * @returns {void}
   */
  focus() { this.drop.zone.focus(); }

  /**
   * Takes the component out of its element.
   * @returns {void}
   */
  destroy() { this.drop.destroy(); super.destroy(); }
}

/**
 * The file list of an upload: a large drop area, then one card per file with its state in words, its progress, the server's
 * checks and Cancel or Remove. The host sends each file and reports back.
 * @element drishti-upload-list
 * @fires drishti:send {{ id: string, file: File }} A file was taken: the host sends it and reports with setProgress, setReply or setRefused.
 * @fires drishti:remove {{ id: string, handle: string }} The reader removed a card (handle '' while it was going up: the host stops the send).
 * @fires drishti:files {{ files: Array<{handle: string, name: string, bytes: number, mediaType: string, checks: Array}> }} The accepted files changed.
 * @fires drishti:refused {{ name: string, reason: string }} A file was not taken (its ending, its size or one too many): it stays as a refused card.
 * @fires drishti:ready {{ ready: boolean }} Whether there is a file and every card is Ready changed (a Load button follows it).
 * @prop disabled Turns the zone and every button off and on; reads true while they are off.
 * @prop value The accepted replies, in the order of the files (only empty can be set: a handle is the server's to give).
 */
