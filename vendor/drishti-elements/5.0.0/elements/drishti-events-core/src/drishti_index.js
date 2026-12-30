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
/* drishti-events-core: events in the page and across tabs. One model: every event is a message on a topic, in the scopes 'page' (drishti-core's shared bus) and 'tabs'
   (and 'server', which drishti-events-link connects); one object, Events, routes. Topics with wildcards ('prices.*', 'prices.>'), publish and subscribe, request and reply,
   streams as async iterators, typed topics and checked kinds, the library's own events as '$events.*' topics, the frame protocol, flow control into a grid, metrics and the
   trace, and one clock for every timer (testClock in tests). The server's side (connection, outbox, transports, the shared hub) is drishti-events-link. */
import { segment as coreSegment } from '../../drishti-kernel/src/drishti_index.js';

export { SCOPES, OWN_TOPICS, DEFAULT_LIMITS, Events, ScopedEvents, Topic, createEvents, covers } from './drishti_events-hub.js';
export { SUBSCRIPTION_STATES, Subscription } from './drishti_subscription.js';
export { EventError, TimeoutError, AbortError, MAX_ID_LENGTH, makeMessage, isMessage, checkTopic, checkPattern, matches, patternsOverlap, shape } from './drishti_envelope.js';
export { systemClock, testClock, seededRandom, Backoff, Heartbeat } from './drishti_timing.js';
export { PROTOCOL_VERSION, SUBPROTOCOL, CLIENT_FRAMES, SERVER_FRAMES, ERROR_CODES, CLOSE_CODES, encodeFrames, decodeFrames, checkFrame, hlcWall, hlcCounter, compareHlc, latencyFrom, messageOf, rawMessage } from './drishti_protocol.js';
export { OVERFLOW_RULES, HIDDEN_DELIVERY_MS, Conflater, GridSink } from './drishti_flow.js';
export { TABS_VERSION, TabsScope, Leader, wireOf, messageFromWire, broadcastChannelOf, locksOf } from './drishti_tabs.js';
export { BUCKETS, Histogram, Rate } from './drishti_metrics.js';
export { Recorder, explainWhy, safeMatch } from './drishti_trace.js';

/**
 * Encodes any text as one topic segment (drishti-core's segment): 'Bank of Canada' becomes one segment a topic can carry.
 * @param {string} text
 * @returns {string}
 */
export function segment(text) { return coreSegment(text); }
