# Market Data Source Evaluation

**Status: evaluation only — no provider is approved for production integration yet.**

This document records the source-access and usage-boundary review for the personal, local-first JIANGU Android research app. An API being technically reachable does not establish permission to use, cache, export, redistribute, or expose its data.

## Executive decision

1. Do not scrape quote pages or reverse-engineer undocumented endpoints as a production data strategy.
2. Tushare is the leading candidate for a later, narrowly scoped personal-use historical daily-data adapter, subject to the user's own account, current endpoint permissions, and continued compliance with the provider's current terms.
3. Do not assume Tushare's free points provide real-time data. Its points/permissions page describes the 120-point tier as non-adjusted daily bars, with stated request limits; real-time products are separately permissioned/priced.
4. AKShare's MIT repository license applies to the code, not automatically to the rights attached to upstream datasets. Its project documentation describes data interfaces/data as for academic research and not commercial use. Do not treat it as an approved in-app production feed.
5. BaoStock remains research-only until its applicable data-use terms, redistribution restrictions, service guarantees and endpoint stability are established from authoritative provider documentation.
6. Exchange Level-1 feeds and professional services such as Choice require explicit provider authorization/permissions and must not be presumed free or open for unrestricted app use.

## Provider review

| Provider | Technical fit | Access / usage observations | Decision |
|---|---|---|---|
| Tushare | HTTPS REST API; feasible from native Kotlin | Access is points- and endpoint-permission-based. The published 120-point tier is described as non-adjusted daily bars, with 50 requests/minute and 8,000/day. Real-time products are separately listed. The service agreement describes a personal, non-commercial, non-transferable, time-limited license for personal viewing; account/token sharing is prohibited. | Candidate for personal historical daily data only, after account/endpoint verification. Not a real-time source by default. |
| AKShare | Primarily Python; an HTTP service wrapper adds operational complexity for Android | Repository code is MIT-licensed, but project documentation separately restricts the data/interfaces to academic research and says not for commercial use. Code license does not grant upstream data rights. | Do not select as the production app data feed on current evidence. |
| BaoStock | Python API; securities and historical market data interfaces are documented | The reviewed public documentation does not sufficiently establish the full data-use license, redistribution rights, service guarantees or long-term availability. | Research only; no integration until terms are confirmed. |
| SSE Level-1 | Official exchange market-data service | Official service information describes authorization/application requirements. | Requires explicit authorization; not a casual public scrape source. |
| Eastmoney Choice / Quant API | Professional data and quantitative API offering | Product and API access are permissioned commercial services; pricing and contractual scope need provider confirmation. | Potential future licensed option, not assumed free. |

## Tushare constraints to preserve

- The 120-point tier must be treated as **non-adjusted daily bars only**, not real-time quotes.
- Published limits for that tier: 50 requests per minute and 8,000 per day. Re-check current limits before implementation because provider terms can change.
- Other datasets and real-time products may require higher points or separate permissions and fees.
- The service agreement describes personal viewing under a non-commercial, non-transferable license. Do not share credentials, expose a shared data service, redistribute provider data, or enable third-party access under this assumption.
- The user's account, token, selected endpoints and intended use must be checked against the current provider terms before any integration is enabled.
- Never hardcode a token, commit it to Git, include it in logs, analytics, crash reports or CI. If approved, store credentials locally using Android Keystore-backed encryption and provide a clear disconnect/delete path.
- Do not export raw provider data or make it available to other users unless a separate license explicitly permits that use.

## Engineering gates before any provider adapter

1. **Rights gate:** identify the exact provider account tier, endpoint permissions, current agreement, commercial/non-commercial boundary, caching policy, retention period and redistribution/export rights.
2. **Availability gate:** verify endpoint uptime, authentication, rate limits, pagination, throttling behavior and error semantics with the user's own authorized credentials.
3. **Data contract gate:** map every field, unit, adjustment mode, exchange calendar, trading status, timestamp meaning and timezone. No field may be guessed.
4. **Quality gate:** test missing/empty responses, malformed values, out-of-order timestamps, stale data, delayed data, suspended securities, corporate actions and partial trading sessions.
5. **Security gate:** local-only credential storage, redaction, no secrets in source control or CI, and explicit user-controlled credential removal.
6. **Product gate:** UI must visibly show provider, data timestamp, delay/freshness and quality state. Missing or stale data must never be represented as a live quote.

Only after these gates pass should a source-specific adapter be implemented behind a provider-neutral domain contract. Do not introduce a network module or provider dependency merely to create an empty abstraction.

## Official references reviewed

- [Tushare API documentation](https://tushare.pro/document/1?doc_id=405)
- [Tushare data service agreement](https://tushare.pro/document/1?doc_id=409)
- [Tushare points and permissions](https://tushare.pro/document/1?doc_id=290)
- [AKShare repository](https://github.com/akfamily/akshare)
- [AKShare introduction / usage notes](https://github.com/akfamily/akshare/blob/main/docs/introduction.md)
- [AKShare special notes](https://github.com/akfamily/akshare/blob/main/docs/special.md)
- [SSE Level-1 service](https://www.sseinfo.com/services/assortment/level1/)
- [Eastmoney Choice data services](https://choice.eastmoney.com/product/datacenter)
- [Eastmoney Quant API](https://quantapi.eastmoney.com/Cmd/ShowPromotionpage?from=web)
- [BaoStock Python API documentation](https://baostock.com/mainContent?file=pythonAPI.md)

**Review reminder:** provider terms, endpoints, prices and permissions can change. Re-check official documents at the time of implementation; this evaluation is not a legal opinion or a substitute for the provider's current contract.
