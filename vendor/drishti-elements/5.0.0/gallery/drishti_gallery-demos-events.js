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
/* The gallery's Eventing section (drishti-events): every page runs from the file system on the mock server (the library's mock part,
   loaded by drishti-core's loadPart), shows its code, the status badge and a button that opens the inspector.
   Connection (a server's own JSON by hand), Ticker (2,000 instruments at up to 10,000 messages a second, conflated per frame), Chat
   (publish, subscribe, request and reply with a timeout and a cancel), Across tabs (MockTabs: two Events joined as two tabs; a real second
   tab where the browser allows), Offline (the queue kept on disk across a reload), Unreliable network (the mock's faults), Why (a message
   that never arrives, explained) and Inspector (docked). The sample data is made up. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  /* Every example builds against a mock server in the page: give connect your own address instead. */
  const ev = (id, title, about, summary, examples) => ({ id, title, about, summary, library: 'drishti-events-core', keys: [], events: [], types: [], examples });
  const one = (id, title, words, height, create) => ({ id, title, words, height, component: 'drishti-events-mock#MockServer', create });

  demos.push(ev('connection', 'Connection (a live feed)', 'drishti_connection.js',
    'A connection to a server over Server-Sent Events or a WebSocket, with reconnect and resume; a subscription can feed a grid directly. Drop the line and watch it come back.',
    [one('events-feed-grid', 'A feed into a grid', 'toGrid applies each batch as a transaction.', 520, function (host) {
      const E = Drishti.elements;
      const server = new E.events_mock.MockServer({ address: null });
      const events = E.events_link.connect(server, { backoff: { baseMs: 200, maxMs: 1000, jitter: false } });
      const add = (tag, text) => { const node = host.appendChild(document.createElement(tag)); node.textContent = text || ''; return node; };
      const state = add('p');
      events.on('$events.state', (m) => { state.textContent = 'State: ' + m.data.state; });
      const drop = add('button', 'Drop the line');
      drop.type = 'button';
      drop.addEventListener('click', () => { server.drop(); });
      const box = add('div');
      const rows = ['USDCAD', 'EURUSD', 'GBPUSD', 'USDJPY', 'AUDUSD'].map((id, i) => ({ ID: id, BID: 1 + i / 10, TICKS: 0 }));
      let stop = null;
      let pipe = null;
      let table = null;
      let gone = false;
      const ready = E.load(['drishti-grid-view', 'drishti-grid-live']).then(() => {
        if (gone) { return; }
        table = box.appendChild(document.createElement('drishti-grid'));
        table.setAttribute('density', 'compact');
        table.options = { columns: [{ field: 'ID', header: 'Pair' }, { field: 'BID', header: 'Bid', type: 'number', format: 'number4' }, { field: 'TICKS', header: 'Updates', type: 'number' }],
          rows: rows.map((r) => Object.assign({}, r)), getRowId: (r) => r.ID, title: 'Live rates' };
        pipe = events.subscribe('feed', null, { deliver: 'frame' }).toGrid(table.grid, { getRowId: (r) => r.ID });
        let n = 0;
        stop = server.every(500, () => {
          const r = rows[(n += 1) % rows.length];
          r.BID = Math.round((r.BID + (Math.random() - 0.5) / 50) * 1e4) / 1e4;
          r.TICKS += 1;
          server.publish('feed', { type: 'transaction', update: [Object.assign({}, r)] });
        });
      });
      return { ready, destroy: () => { gone = true; if (stop) { stop(); } if (pipe) { pipe.stop(); } events.destroy(); server.close(); host.textContent = ''; } };
    })]));

  demos.push(ev('events-ticker', 'Ticker', 'drishti_flow.js',
    'Thousands of messages a second, conflated by key and delivered once per animation frame, so the grid gets at most one batch a frame.',
    [one('events-ticker-conflated', 'Conflated, once a frame', 'conflate keeps the latest value per key; deliver: "frame" hands them over together.', 460, function (host) {
      const E = Drishti.elements;
      const server = new E.events_mock.MockServer({ address: null });
      const events = E.events_link.connect(server);
      const badge = host.appendChild(document.createElement('span'));
      const stopBadge = E.events_link.statusBadge(badge, events);
      let inspector = null;
      host.appendChild(E.inputs_core.button(document, { label: 'Open the inspector', action: 'inspect', onClick: () => {
        if (inspector && !inspector.closed) { inspector.close(); }
        events.inspect().then((i) => { inspector = i; });
      } }));
      const figures = host.appendChild(document.createElement('p'));
      figures.setAttribute('data-figures', '');
      const box = host.appendChild(document.createElement('div'));
      const rows = Array.from({ length: 500 }, (unused, i) => ({ ID: 'I' + (1000 + i), BID: 10 + (i % 97), N: 0 }));
      let stop = null;
      let timer = null;
      let pipe = null;
      let gone = false;
      let sent = 0;
      const ready = E.load(['drishti-grid-view', 'drishti-grid-live']).then(() => {
        if (gone) { return; }
        const table = box.appendChild(document.createElement('drishti-grid'));
        table.setAttribute('density', 'terminal');
        table.options = { columns: [{ field: 'ID', header: 'Instrument' }, { field: 'BID', header: 'Bid', type: 'number', format: 'number2' }, { field: 'N', header: 'Updates', type: 'number' }],
          rows: rows.map((r) => Object.assign({}, r)), getRowId: (r) => r.ID, title: 'Ticker' };
        pipe = events.subscribe('ticks.>', null, { conflate: true, deliver: 'frame' }).toGrid(table.grid, { getRowId: (r) => r.ID });
        stop = server.every(20, () => {
          for (let i = 0; i < 100; i += 1) {
            const r = rows[Math.floor(Math.random() * rows.length)];
            r.BID = Math.round((r.BID + Math.random() - 0.5) * 100) / 100;
            r.N += 1;
            sent += 1;
            server.publish('ticks.' + r.ID, { type: 'transaction', update: [Object.assign({}, r)] }, { key: r.ID, retain: false });
          }
        });
        timer = setInterval(() => { figures.textContent = 'Sent ' + sent.toLocaleString('en-US') + ' messages'; figures.setAttribute('data-sent', String(sent)); }, 500);
      });
      return { ready, destroy: () => {
        gone = true; clearInterval(timer); stopBadge();
        if (inspector && !inspector.closed) { inspector.close(); }
        if (stop) { stop(); } if (pipe) { pipe.stop(); } events.destroy(); server.close(); host.textContent = '';
      } };
    })]));

  demos.push(ev('events-chat', 'Chat', 'drishti_events-hub.js',
    'Publish and subscribe on a room, and a request the server answers, with a timeout and a way to cancel.',
    [one('events-chat-room', 'Say something and ask who is here', 'request returns the reply; an AbortController cancels it.', 360, function (host) {
      const E = Drishti.elements;
      const server = new E.events_mock.MockServer({ address: null });
      const events = E.events_link.connect(server);
      server.reply('chat.who', () => ({ here: ['Ann', 'Ben'] }));
      const add = (parent, tag, text) => { const node = parent.appendChild(document.createElement(tag)); node.textContent = text || ''; return node; };
      const room = add(host, 'ol');
      room.setAttribute('aria-label', 'Room');
      events.on('chat.lobby', (m) => { add(room, 'li', m.data.from + ': ' + m.data.text); });
      const input = add(host, 'input');
      input.setAttribute('aria-label', 'Message');
      input.value = 'Hello';
      const send = add(host, 'button', 'Send');
      send.type = 'button';
      send.addEventListener('click', () => { events.publish('chat.lobby', { from: 'You', text: input.value }); });
      const who = add(host, 'button', 'Who is here?');
      who.type = 'button';
      const answer = add(host, 'output');
      who.addEventListener('click', () => {
        events.request('chat.who', {}, { timeoutMs: 2000 }).then((r) => { answer.textContent = ' ' + r.data.here.join(', '); }, (e) => { answer.textContent = ' ' + (e.code || e.message); });
      });
      return { destroy: () => { events.destroy(); server.close(); host.textContent = ''; } };
    })]));

  demos.push(ev('events-tabs', 'Across tabs', 'drishti_tabs.js',
    'A selection made in one tab appears in the others through the tabs scope. Here two panes are joined as two tabs.',
    [one('events-two-tabs', 'A selection shared across tabs', 'share names the topics that travel to the other tabs.', 300, function (host) {
      const E = Drishti.elements;
      const EV = Object.assign({}, E.events_core, E.events_link);
      const tabs = new E.events_mock.MockTabs({ worker: false });
      const made = ['First tab', 'Second tab'].map((name) => {
        const events = EV.createEvents({ env: tabs.tab(), namespace: 'gallery-tabs', source: name });
        events.share('ui.selection.>', { to: 'tabs' });
        const pane = host.appendChild(document.createElement('section'));
        pane.setAttribute('aria-label', name);
        pane.appendChild(document.createElement('h3')).textContent = name;
        const chosen = document.createElement('output');
        ['Red', 'Green', 'Blue'].forEach((colour) => {
          pane.appendChild(E.inputs_core.button(document, { label: colour, onClick: () => { events.publish('ui.selection.colour', { ids: [colour] }); } }));
        });
        pane.appendChild(chosen);
        events.on('ui.selection.colour', (m) => { chosen.textContent = ' Chosen: ' + m.data.ids.join(', '); });
        return events;
      });
      return { destroy: () => { made.forEach((events) => events.destroy()); host.textContent = ''; } };
    })]));

  demos.push(ev('events-offline', 'Offline', 'drishti_outbox.js',
    'Switch the network off, make edits, watch them wait in a queue kept on disk, and see them leave in order when the connection opens.',
    [one('events-offline-queue', 'Edits that wait', 'queue: "persist" keeps a message until it is sent, also across a reload.', 340, function (host) {
      const E = Drishti.elements;
      const server = new E.events_mock.MockServer({ address: null });
      const events = E.events_link.connect(server, { namespace: 'gallery-offline', outbox: { persist: true }, backoff: { baseMs: 300, maxMs: 1500 } });
      const add = (parent, tag, text) => { const node = parent.appendChild(document.createElement(tag)); node.textContent = text || ''; return node; };
      const badge = add(host, 'span');
      const stopBadge = E.events_link.statusBadge(badge, events);
      const bar = add(host, 'p');
      const waiting = document.createElement('output');
      waiting.setAttribute('data-waiting', '');
      const took = add(host, 'ol');
      took.setAttribute('aria-label', 'What the server took');
      events.on('notes.>', (m) => { add(took, 'li', m.data.text); });
      let n = 0;
      const edit = () => { n += 1; events.publish('notes.edit', { text: 'edit ' + n }, { queue: 'persist' }).catch(() => undefined); /* silent: the badge shows what waits */ };
      [['Network off', 'off', () => { server.partition(1e12); }], ['Network on', 'on', () => { server.partition(0); events.reconnect(); }],
        ['Make five edits', 'edits', () => { for (let i = 0; i < 5; i += 1) { edit(); } }]].forEach((b) => {
        bar.appendChild(E.inputs_core.button(document, { label: b[0], action: b[1], onClick: b[2] }));
      });
      bar.appendChild(waiting);
      const tick = setInterval(() => { const m = events.metrics(); waiting.textContent = ((m.outbox && m.outbox.count) || 0) + ' waiting'; }, 250);
      return { destroy: () => { clearInterval(tick); stopBadge(); events.destroy(); server.close(); host.textContent = ''; } };
    })]));

  demos.push(ev('events-faults', 'Unreliable network', 'drishti_sequence.js',
    'The mock server can drop the line, lose, duplicate and reorder messages and restart. The client repairs what it can and says what it did.',
    [one('events-injected-faults', 'Faults on purpose', 'Lose a few messages: the client asks for a replay.', 420, function (host) {
      const E = Drishti.elements;
      const server = new E.events_mock.MockServer({ address: null });
      const events = E.events_link.connect(server, { backoff: { baseMs: 200, maxMs: 1000 } });
      const add = (parent, tag, text) => { const node = parent.appendChild(document.createElement(tag)); node.textContent = text || ''; return node; };
      const bar = add(host, 'p');
      const got = add(host, 'ol');
      got.setAttribute('aria-label', 'Arrived');
      const said = add(host, 'ol');
      said.setAttribute('aria-label', 'What the library said');
      const trim = (list) => { while (list.children.length > 8) { list.firstChild.remove(); } };
      let n = 0;
      const stop = server.every(500, () => { n += 1; server.publish('counter.value', { n }, { stream: 'counter' }); });
      events.subscribe('counter.>', (m) => { add(got, 'li', 'seq ' + m.seq + (m.replayed ? ' (replayed)' : '')); trim(got); });
      events.on('$events.gap', (m) => { add(said, 'li', 'gap ' + m.data.from + ' to ' + m.data.to); trim(said); });
      events.on('$events.state', (m) => { add(said, 'li', 'state: ' + m.data.state); trim(said); });
      [['Drop', () => server.drop()], ['Lose 3', () => server.lose(3)], ['Duplicate 3', () => server.duplicate(3)], ['Reorder 3', () => server.reorder(3)],
        ['Restart the server', () => { server.restart(); n = 0; }]].forEach((f) => {
        const button = add(bar, 'button', f[0]);
        button.type = 'button';
        button.addEventListener('click', f[1]);
      });
      return { destroy: () => { stop(); events.destroy(); server.close(); host.textContent = ''; } };
    })]));

  demos.push(ev('events-live-state', 'Live state', 'drishti_status.js',
    'What the status badge says about a live stream in exact words: a gap healed, a stream caught up, reduced detail for a slow client.',
    [one('events-badge-words', 'Heal, catch up, reduce', 'onNotice receives the sentence to show.', 300, function (host) {
      const E = Drishti.elements;
      const server = new E.events_mock.MockServer({ address: null });
      const events = E.events_link.connect(server, { backoff: { baseMs: 200, maxMs: 1000 } });
      const add = (parent, tag, text) => { const node = parent.appendChild(document.createElement(tag)); node.textContent = text || ''; return node; };
      const badge = add(host, 'span');
      const notice = add(host, 'p');
      notice.setAttribute('role', 'status');
      const stopBadge = E.events_link.statusBadge(badge, events, { onNotice: (n) => { notice.textContent = n ? n.text : ''; } });
      let k = 0;
      const stop = server.every(500, () => { k += 1; server.publish('counter.value', { n: k }, { stream: 'counter', key: 'value' }); });
      events.subscribe('counter.>', () => {});
      const bar = add(host, 'p');
      [['Lose 3', () => server.lose(3)], ['Restart the server', () => { server.restart(); k = 0; }], ['Slow client', () => server.fidelity('coalesced')], ['Full detail', () => server.fidelity('full')]].forEach((f) => {
        const button = add(bar, 'button', f[0]);
        button.type = 'button';
        button.addEventListener('click', f[1]);
      });
      return { destroy: () => { stop(); stopBadge(); events.destroy(); server.close(); host.textContent = ''; } };
    })]));

  demos.push(ev('events-why', 'Why', 'drishti_trace.js',
    'explain() walks a topic from listener to delivery and names the first step that failed, to see why a message did not arrive.',
    [one('events-explain-topic', 'Why did it not arrive?', 'Ask about a topic the page listens to, filters out, or does not listen to.', 300, function (host) {
      const E = Drishti.elements;
      const server = new E.events_mock.MockServer({ address: null });
      const events = E.events_link.connect(server);
      events.subscribe('weather.town.*', () => {}, { where: (m) => m.topic !== 'weather.town.Nice' });
      const out = document.createElement('output');
      ['weather.city.Paris', 'weather.town.Lyon', 'weather.town.Nice'].forEach((topic) => {
        host.appendChild(E.inputs_core.button(document, { label: 'Why ' + topic + '?', onClick: () => {
          server.publish(topic, { sky: 'sun' });
          setTimeout(() => { const r = events.explain({ topic }); out.textContent = topic + ': ' + (r.failed ? r.failed.label : 'delivered'); }, 50);
        } }));
      });
      host.appendChild(out);
      return { destroy: () => { events.destroy(); server.close(); host.textContent = ''; } };
    })]));
}(typeof window !== 'undefined' ? window : globalThis));
