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
/* drishti-events-link: events with a server. The connection (WebSocket for ws: and wss: addresses, Server-Sent Events otherwise), reconnect with backoff and heartbeat,
   the outbox that holds publishes until the server has them, the sequence, the transports, the status words and badge, the shared hub (a SharedWorker, else the leader tab)
   and connect(), which gives an Events its server. The events themselves are drishti-events-core's. */
import { EventError, createEvents as create } from '../../drishti-events-core/src/drishti_index.js';
import { Connection, eventsEndpoint } from './drishti_connection.js';
import { shareConnection } from './drishti_shared-hub.js';

export { CONNECTION_STATES, SECRET_PARAMS, Connection, checkAddress, base64url } from './drishti_connection.js';
export { SEQUENCE_LIMITS, Sequencer } from './drishti_sequence.js';
export { parseSse, readSse } from './drishti_transport-sse.js';
export { OUTBOX_DEFAULTS, Outbox, memoryStore, indexedDbStore } from './drishti_outbox.js';
export { HUB_TIMING, HubHost, HubClient, serveSharedWorker, workerAddress } from './drishti_shared-hub.js';
export { ANNOUNCE_EVERY_MS, NOTE_SHOWN_MS, timeWords, healedWords, caughtUpWords, fidelityNotice, badgeView, statusBadge } from './drishti_status.js';

/** @private the mock servers of this page by address (connect('mock:') finds one) */
const MOCKS = new Map();

/**
 * Registers (or, with null, forgets) the mock server answering an address such as 'mock:' (the mock part calls this).
 * @param {string} address
 * @param {?Object} server a MockServer, or null
 * @param {Object} [only] with null: forget the address only while it still names this server
 * @returns {void}
 */
export function registerMock(address, server, only) {
  if (server) { MOCKS.set(address, server); return; }
  if (!only || MOCKS.get(address) === only) { MOCKS.delete(address); }
}

/**
 * An Events connected to a server (WebSocket for ws: and wss: addresses, Server-Sent Events otherwise), or, with no address and no
 * configured events endpoint, the page and its tabs only. With share: true (and a namespace) the application's tabs share one connection:
 * a SharedWorker holds it, else the leader tab, else each tab connects for itself. Nothing has to be awaited: subscriptions are sent when the connection opens,
 * publishes wait for it, and every reconnect restores both.
 * @param {(string|function(): string|Object)} [url] the server's address, a function asked at every connect, or a provider with
 *   transport(context) (the mock server); default the endpoint configure({ endpoints: { events } }) names
 * @param {(import('./drishti_events-hub.js').EventsOptions|import('./drishti_connection.js').ConnectOptions)} [options]
 * @returns {import('./drishti_events-hub.js').Events}
 */
export function connect(url, options) {
  let address = url, o = options;
  if (url && typeof url === 'object' && typeof url.transport !== 'function' && options === undefined) { o = url; address = undefined; }
  if (address === undefined || address === null || address === '') { address = eventsEndpoint() || null; }
  if (typeof address === 'string' && address.slice(0, 5) === 'mock:') {
    const server = MOCKS.get(address);
    if (!server) { throw new EventError('mock.missing', 'no mock server answers ' + address + ': load drishti_events-mock.js and make one (new MockServer())'); }
    o = Object.assign({ hubKey: address }, o);
    address = server;
  }
  const events = create(o);
  if (address) {
    try {
      if (!(o && o.share && shareConnection(events, address, o))) { new Connection(events, address, o); }
    } catch (e) { events.destroy(); throw e; }
  }
  return events;
}
