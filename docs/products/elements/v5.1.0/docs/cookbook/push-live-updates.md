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
# Push live updates

The events libraries carry messages by topic. You can build against a mock server inside the page, then give `connect` the address of your own.

```example events-mock-ticker
```

```js
const events = Drishti.elements.events_link.connect('wss://example.org/events');
events.subscribe('orders.>', (message) => grid.applyTransaction({ add: [message.data] }));
```

Draw at a human rate: see [Performance](../topics/performance.md). When something does not arrive, open the [events inspector](../EVENTS.md).
