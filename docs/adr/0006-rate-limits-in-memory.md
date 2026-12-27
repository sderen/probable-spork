# 6. Rate limits are kept in memory

**Status:** accepted

**Decision.** Token buckets (Bucket4j) in a bounded Caffeine cache: 10 requests per minute per IP on `/api/auth/**`, and 120 per minute per user elsewhere. Too many gives `429` with `Retry-After`.

**Alternatives.** Redis would share limits between instances. It adds a server to run and a new way to fail, for one instance.

**Consequences.** With N instances the real limit is up to N times higher. Bucket4j supports Redis when that matters. Behind a proxy, set `server.forward-headers-strategy=native`, or every caller seems to have the proxy's IP.
