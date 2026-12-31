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
# Call your server and show its problems

```example api-problems
```

`createClient` from `drishti-app` calls your server with the person's token, retries safe requests and turns a problem answer into an error with words,
a code and a fix.

```js
const { createClient } = Drishti.elements.app;
const api = createClient({ retries: 2, retryDelay: 100 });
api.get('/api/v1/desks').catch((e) => show(e.message, e.code));
```
