# Immediate Engineering Queue

## P0 — reproducible build baseline
- [x] Commit Gradle wrapper scripts, JAR and properties.
- [x] Pin Gradle distribution checksum and validate wrapper in CI.
- [x] Run unit tests, Android lint and Debug build on CI for the starter baseline.
- [x] Confirm modular build and tests are green (GitHub Actions run #109).
- [x] Generate, structurally review, and commit the three module lockfiles and SHA-256 verification metadata on the dependency-governance branch.
- [x] Remove dependency metadata generation from normal CI and enable strict dependency verification and strict lock mode; confirmed by clean CI run #132 on commit d2909f6.
- [x] Add Release variant assembly to strict dependency-verification CI; GitHub Actions run #135 passed on commit bd190a7.
- [x] Add Compose instrumentation coverage for the five primary tabs; integrated CI run #142 passed and compiled the instrumentation APK under strict dependency locking and verification.
- [x] Add Android emulator execution of :app:connectedDebugAndroidTest to CI.
- [x] Diagnose CI run #145: default AVD userdata required 7.3 GB while only 5.6 GB was available; cap emulator data partition at 2048M.
- [x] Diagnose CI run #147: emulator 37.3.10 rejected -accel off without explicit TCG opt-in because the runner did not have accessible KVM.
- [x] Add a KVM permission setup step and an explicit ANDROID_I_WANT_MY_TCG=yes fallback when KVM is unavailable; increase boot timeout to 900 seconds.
- [x] Confirm CI run #155 boots the API 35 emulator, executes instrumentation, and uploads the report.
- [x] Extend navigation instrumentation for Android Back, tab destination restoration, and Activity recreation. CI #157 and #158 passed.
- [x] Expand domain quote-integrity tests with four edge cases. CI #168 passed the complete verification pipeline on the implementation baseline.
- [x] Validate schema-v4 account binding and offline outbox isolation; Android CI #195 passed on `c56e3dd`.
- [x] Validate account-scoped conflict read/resolve APIs and five conflict repository instrumentation tests; Android CI #196 passed on `fecb9a0`.
- [x] Validate the explicit conflict-review Compose screen and confirmation-flow instrumentation test. Android CI #203 passed all 27 instrumentation tests (0 failures, 0 errors, 0 skipped), including conflict review, navigation, database, and process-restoration checks.
- [x] Add app-layer Supabase wire DTO mapping and serialization contract tests (9 cases); Android CI #219 passed `:app:testDebugUnitTest`, lint/build/release assembly, and emulator instrumentation.
- [ ] Capture and inspect actual device screenshots across primary screens; process-restoration screenshots alone do not constitute visual acceptance.

## P1 — shared foundations
- [x] Extract :core:domain as a pure Kotlin module.
- [x] Extract :core:designsystem with theme, tokens and shared components.
- [x] Add typed Navigation Compose routes for the five primary tabs and security detail.
- [x] Preserve tab back stacks with save/restore state and single-top navigation.
- [x] Add CI architecture boundary validation for current source-import boundaries and exact direct Gradle project dependency allowlist.
- [x] Verify Android Back, tab destination restoration, Activity recreation, and true OS process-death/task restoration on API 35 emulator.
- [ ] Add Compose screenshot/previews and accessibility tests; visual acceptance still requires screenshot-based review.

## P2 — local data and cloud foundation
- [x] Define quote integrity contract and deterministic structural checks.
- [x] Define local-first, multi-device cloud-sync architecture in CLOUD-SYNC.md.
- [x] Promote cloud sync to the product baseline; offline and signed-out use remain supported.
- [x] Extend WATCHLIST-MVP.md with durable outbox, tombstones, conflict handling and two-device acceptance criteria.
- [x] Add initial Supabase watchlist SQL migration with per-user RLS policies and revision trigger.
- [x] Add 22 pgTAP assertions for cross-user isolation, idempotent mutation receipts, revision conflicts, tombstones and private cursor feed.
- [x] Add Supabase CLI project config and dedicated reproducible local database CI workflow; Supabase Database CI #24 passed fresh local stack startup, all three migrations, all 22 pgTAP assertions, and clean shutdown.
- [x] Finalize provider-neutral domain records, local persistence, account-scoped outbox and atomic durable pull-page application.
- [x] Add typed Supabase wire DTO/serializer adapter and contract tests (9 cases). Explicit snake_case mapping, strict unknown-field rejection, account ownership checks and pull-envelope consistency checks are covered; Android CI #219 passed. This is a wire adapter only: no network transport or cloud project connection exists yet.
- [x] Define provider-neutral email OTP/session contracts and fail-closed workspace-account guard; add pure Kotlin tests for matching, mismatched, restored and unbound workspace cases. This is domain policy only, not a live Auth implementation.
- [ ] Implement the Supabase Auth adapter, secure Android session persistence and deep-link/OTP verification against a selected stable SDK version.
- [ ] Implement WorkManager-based idempotent push/pull sync, server cursor, retries, tombstones and conflict recovery.
- [ ] Verify two-device convergence, offline edits, retry-after-timeout, sign-out and restore behavior.
- [ ] Add secrets scanning and confirm no service-role key/database password enters APK, repository or CI artifacts.
- [ ] Security master schema and import/update pipeline.
- [ ] Decide whether/when a personal market-data source is useful; no provider integration is required for the offline watchlist MVP.

## P3 — product verticals
- [x] Implement the local-first Watchlist MVP core in WATCHLIST-MVP.md: add/remove securities, notes, SQLite durability, tombstones and undo. Local CRUD passed focused QA-device regression; cloud sync, export/import expansion and recovery remain separate gates.
- [ ] Capture screenshot-based visual QA for empty, populated, validation-error and note-edit states; add accessibility semantics/tests. Pending-sync/conflict visuals remain blocked on authenticated sync UI.
- [x] Add the initial securities-detail navigation shell from watchlist rows; CI #677 passed. Full security information and research-note integration remain pending.
- [ ] Add screening rule builder with explanation.
- [ ] Add strategy DSL and deterministic backtest engine.
- [ ] Add market overview with explicit source/freshness/quality state; no fabricated quotes.

## P0 — cloud account isolation gate
- [x] Implement a persisted single-account binding for the device-local workspace (SQLite schema v4).
- [x] Keep first-time local data unclaimed until explicit adoption confirmation; claim workspace and existing outbox rows atomically.
- [x] Add account ownership to outbox rows; scope pending reads, acknowledgements and retry updates to the bound account.
- [x] Add account-scoped conflict snapshot reads and explicit KEEP_LOCAL / ACCEPT_REMOTE resolution with stale-local and latest-remote-revision guards; Android CI #196 passed.
- [ ] Complete fail-closed coverage for future push transport and auth/session lifecycle; pull, cursor, acknowledgement and conflict read/resolve paths validate the persisted binding.
- [x] Pass instrumentation coverage for v3 migration, first-link confirmation, sign-out/offline edits, cross-account rejection and local-data preservation (Android CI #195 passed on `c56e3dd`).
- [x] Pass the conflict read/compare/resolve instrumentation suite (Android CI #196 passed on `fecb9a0`).
- [x] Pass the conflict-resolution screen confirmation-flow instrumentation test (Android CI #203: 27/27 passed); the UI is not yet connected to an authenticated account/session.
- [x] Keep automatic upload/download and WorkManager scheduling disabled until auth/session and conflict lifecycle gates are complete.

## Current execution order
1. Accept Supabase Database CI #24 as the local database baseline: all three migrations replayed and all 22 pgTAP assertions passed.
2. Complete the Supabase wire DTO/serializer adapter and its 9 contract tests; Android CI #219 passed, including `:app:testDebugUnitTest`.
3. Complete the Supabase Auth adapter and secure Android session lifecycle on a stable SDK version. The provider-neutral OTP/session contracts and workspace account guard are now implemented; pure Kotlin tests are added, pending CI. A real Supabase project is still required for live authentication acceptance.
4. Wire the conflict screen to account-scoped repository state only after authentication/session lifecycle is implemented; never invent an account identity or expose conflicts across accounts.
5. Implement WorkManager push/pull, idempotent retries and explicit conflict recovery; validate two-device convergence, offline edits and process-death behavior.
6. Complete visual QA and accessibility for watchlist and conflict states.
7. Add security detail and research notes, then extend cloud sync to those stable domain contracts.
8. Consider personal market-data integration only after the offline research workflow is usable; do not block watchlist development on a provider.
9. Independently review direct dependency provenance and the checksum-only verification limitation (verify-signatures=false).


## 2027-01-01 — Watchlist local CRUD
- Implemented Compose flows for add security, edit research note, confirm removal and undo removal.
- AppContainer now exposes narrow operations backed by the existing transactional SQLite/outbox implementation; no direct SQL is performed by UI.
- Added instrumentation coverage for add → edit → remove → undo using the real database.
- Pending: CI result and focused QA-device test. Cloud sync remains disabled until Auth/session and account-isolation gates are complete.


## 2027-01-01 — 本地自选 CRUD 真机验收收口
- [x] QA 双 APK 对应 head `1e3d5ca0dd49ae5de1b734b6741c27b7494b879b`；Android CI `53063849442`、Supabase Database CI `53063849464`、受保护 QA workflow `53065075978` 均成功。
- [x] Doubao Xiaomi MI 9 / Android 10 真机定向验证添加、备注编辑与跨页面保留、删除、同 UUID 撤销、强杀冷启动持久化及重复/非法输入错误提示；报告结论 PASS（PR 评论 `8270048943`）。
- [x] 正式包隔离边界经报告核对，未触碰 `cn.jiangu.app` 及生产数据。
- [ ] 后续补充真机中文输入与 2,000 字备注边界检查；继续完成页面截图视觉验收与无障碍检查。
- [ ] 再进入证券详情页/研究工作流；云同步仍后置，未接入真实 Auth/网络传输，不启用后台同步。


## 2027-01-01 — 自选到证券详情导航最小闭环
- [x] 自选证券卡片支持点击，并通过稳定的交易所限定 `securityId` 进入详情路由。
- [x] 详情页明确展示证券标识与“行情未接入”，不展示虚构价格。
- [x] 真实 SQLite instrumentation 覆盖正确详情标识与返回列表。
- [x] 修复 DTO 映射后 Android CI #677（run `53080088379`）与 Supabase Database CI #284（run `53080088343`）均成功；对应 head `53424c87422d96cd73380cb93095af36abbc421c`。
- [ ] 生成该 head 的受保护 QA 双 APK，并安排 Doubao 真机回归；当前 PR CI 不生成 QA 签名包。
- [ ] 完成详情页真实资料/研究内容、页面截图视觉验收与无障碍检查；行情源尚未接入。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-01 — 自选 → 证券详情导航真机验收收口
- [x] 受保护 QA workflow run #679（`53083236371`）在冻结 head `ba6f2977933048a321b06e98c44960f89cc14e0b` 构建 QA 双 APK；verify 与 qa-signing 均成功。
- [x] Doubao Xiaomi MI 9 / Android 10 / API 29 真机回归 PASS：点击 `SSE:666001`、`SZSE:000858`、`SSE:600000` 均显示正确详情标识；无虚构行情；重复进入/返回及强杀冷启动后复测通过；SQLite 完整性正常，无应用 fatal。
- [x] QA/正式包隔离经报告核对，未触碰正式包及生产数据。报告与证据见 PR 评论 `8272615134`。
- [x] 自选 → 证券详情导航最小闭环真机验收通过；不等于详情资料/研究功能、视觉/无障碍验收或 PR 整体验收通过。
- [ ] 后续实现详情页真实证券基础资料与研究内容；不得伪造行情，行情源仍未接入。
- [ ] 完成主要页面截图视觉验收与无障碍检查；补验真机中文输入及 2,000 字备注边界。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-01 — 证券详情页第一阶段：本地资料与研究备注
- [x] 详情路由从当前本地自选快照按稳定 `securityId` 绑定证券资料。
- [x] 展示本地证券名称、代码、交易所、板块和个人研究备注；不匹配自选记录时提供明确空状态。
- [x] 行情区域明确缺失状态，不展示虚构价格、涨跌幅或成交数据。
- [x] 增加真实 SQLite instrumentation 断言，覆盖详情资料/备注展示及返回。
- [ ] 等待本轮 Android CI 与 Supabase Database CI；通过后再生成QA双APK并安排真机回归。
- [ ] 后续评估详情页研究备注编辑入口（复用现有事务/outbox路径）、资料更新时间/来源字段；不得将手工录入信息伪装成权威证券主数据。
- [ ] 视觉与无障碍验收、行情接入仍是独立未完成项。


## 2027-01-01 — 证券详情页第一阶段 CI 通过，等待真机验收
- [x] 最新 head `c62e32500467cb8e761aa8f19ea35638afb6be69` 的 Android CI run `53088247429` verify success。
- [x] 同一 head 的 Supabase Database CI run `53088247430` database success。
- [x] 修复详情标识测试断言与实际带前缀文案不一致的问题；修复只涉及 instrumentation 测试，不改变生产页面实现。
- [ ] 为准确 head `c62e32500467cb8e761aa8f19ea35638afb6be69` 生成受保护 QA 主 APK + instrumentation APK，核对 artifact、SHA-256、包名与构建 head。
- [ ] Doubao 在 Xiaomi MI 9 / Android 10 / API 29 上验证本地证券名称、代码、交易所、板块、个人研究备注、空状态、行情未接入提示、返回与冷启动；只操作 QA 包。
- [ ] 真机通过后由 ChatGPT独立审阅报告，记录验收边界，再推进详情研究交互。
- PR #4 继续 Draft/Open，不合并。


## 2027-01-01 — QA 双 APK 独立核验完成，等待真机回归
- [x] workflow_dispatch run `53092435828` 对准确 head `789ac4beb2aec3db8174b1bccc24db1a5a2aa122` 出包，verify/qa-signing success。
- [x] 主 APK artifact `18383625161` 下载解包后 SHA-256 独立核验通过：`15a7d8e46f4ae287afff0330cdde8a000c55c400188a8be9baa5a7d8ea5ab7cd`。
- [x] instrumentation APK artifact `18382029323` 下载解包后 SHA-256 独立核验通过：`79bfdba4364548b36a644f8c52824e1f6b1aac31469c48f83c1633bb79853d8b`。
- [ ] Doubao 在 Xiaomi MI 9 / Android 10 / API 29 使用以上确切 APK，回归详情资料、研究备注/空状态、行情未接入提示、返回/重复进入和强杀冷启动；只操作 QA 包。
- [ ] ChatGPT 独立审阅真机报告后关闭详情页第一阶段验收门。
- PR #4 继续 Draft/Open，不合并。


## 2027-01-01 — 证券详情页第一阶段真机验收收口
- [x] QA双APK对应 app代码head `789ac4beb2aec3db8174b1bccc24db1a5a2aa122`；QA run `53092435828` verify/qa-signing success，两个APK哈希经ChatGPT独立下载解包核验，Doubao安装后回读一致。
- [x] Doubao Xiaomi MI 9 / Android 10 / API 29 回归报告逐项PASS：证券本地资料、沪深交易所标识、板块空状态、备注展示/编辑后持久化、无备注空状态、行情未接入且无虚构行情、4轮导航、强杀冷启动恢复、SQLite完整性及正式包隔离。
- [x] ChatGPT独立审阅报告文本和证据索引，确认证券详情页第一阶段定向真机回归 PASS。报告/证据见PR评论 `8274116687`；完工报告 https://aka.doubaocdn.com/s/aaqomePbLG；证据ZIP https://aka.doubaocdn.com/s/1D8LrqM9Uc（SHA-256 `8af946f15a0a35b989d33f29fb3f9e7e59eb13d3af7e61cdf7d05dc861423c8d`）。证据ZIP未能通过当前读取通道展开，未声称逐文件独立复核。
- [ ] 下一阶段：评估并实现详情页研究备注编辑入口，复用现有SQLite事务/outbox操作；补充自动化测试、CI、QA双APK及真机回归。
- [ ] 主要页面视觉截图验收、无障碍检查仍未完成；真实行情和权威证券资料服务未接入。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-01 — 详情页研究备注编辑第二阶段
- [x] 详情页增加备注编辑入口、编辑弹窗、2000字校验、保存中/失败反馈。
- [x] 通过既有 `onUpdateWatchlistNote` → `AppContainer.updateWatchlistNote` 写入，复用SQLite事务和durable outbox，不创建第二套写入机制。
- [x] instrumentation 测试覆盖真实SQLite记录的详情页编辑、返回自选页同步显示和Activity重建后的持久化。
- [ ] 等待最新head `cdf04309f97076dbfe2c47ef8c0f8979c11bbce2` 的Android CI和Supabase Database CI通过；如失败由ChatGPT直接定位修复。
- [ ] CI通过后生成QA双APK、独立核验哈希，再安排Doubao真机回归；在真机回归通过前不关闭阶段门禁。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-01 — 详情页研究备注编辑第二阶段：CI 通过，等待 QA
- [x] 详情页备注编辑入口、2000字限制、保存中/失败反馈已实现，复用既有 SQLite transaction + durable outbox 写入路径。
- [x] 真实 SQLite instrumentation 覆盖详情编辑 → 自选页同步 → Activity 重建后持久化。
- [x] 修复 Compose 测试清空文本 API（`performTextClearance`）及异步保存测试竞态。
- [x] 当前 head `a7d4030ed53019c72475d6e253787b1460ab974e` 的 Android CI run `53099694050` verify success、Supabase Database CI run `53099694082` database success。
- [ ] Muse 对准确 head 执行受保护 QA 双 APK workflow_dispatch；核验两个 APK 的 artifact、SHA-256、包名和有效期。
- [ ] ChatGPT 独立核验制品后，Doubao 在 Xiaomi MI 9 / Android 10 / API 29 完成详情页备注新增/修改/取消/空备注/字数边界/保存失败反馈、返回列表同步、冷启动持久化及正式包隔离回归。
- [ ] ChatGPT 独立审阅真机报告并记录验收结论；在此之前不关闭阶段门禁。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-01 — 详情页研究备注编辑第二阶段：QA 双 APK 已核验，等待真机回归
- [x] 当前冻结 head `b5a14d3c3c8879823a3139e45f09800d5aa578ea` 的 Android CI run `53101570877` 与 Supabase Database CI run `53101570830` 均 success。
- [x] 受保护 QA workflow_dispatch run `53103437144` 对准确 head 出包，verify/qa-signing 均 success。
- [x] 主 APK artifact `18387662813` 下载解包后由 ChatGPT 独立核验 SHA-256：`a7f999f4d9b700bf6c3ed1b4229c4b410682769d686c0859299c392c18e293f1`。
- [x] instrumentation APK artifact `18387548426` 下载解包后由 ChatGPT 独立核验 SHA-256：`d62871f1e9ac7fafbe5a5a5526eb5f2aaacc7deac891f209652f10dcb5343855`。
- [ ] Doubao 按 PR 评论 `8275621905` 在 Xiaomi MI 9 / Android 10 / API 29 完成详情页备注编辑真机回归；只使用 QA 包，不触碰正式包及生产数据。
- [ ] ChatGPT 独立审阅 Doubao 报告和证据，之后再决定是否关闭第二阶段验收门。
- QA artifacts 预计于 2027-01-15 到期。PR #4 保持 Draft/Open，不合并。


## 2027-01-01 — 详情页研究备注编辑第二阶段真机验收收口
- [x] Doubao 在 Xiaomi MI 9 / Android 10 / API 29 使用准确 head `b5a14d3c3c8879823a3139e45f09800d5aa578ea` 的 QA 双 APK 完成第二阶段定向真机回归；报告见 PR 评论 `8275945559`。
- [x] 详情备注回显、修改保存、详情/自选同步、清空备注、非自选隐藏编辑入口、2,000 字保存、2,001 字保存拒绝、强杀冷启动持久化均通过。
- [x] SQLite 完整性检查各阶段均 ok；无应用 FATAL/AndroidRuntime/ANR；正式包与正式数据隔离通过报告核对。
- [x] ChatGPT 审阅报告全文、证据索引和对应实现源码，确认第二阶段真机定向验收 PASS。报告及 ZIP 哈希、审阅边界已记录于 `docs/WATCHLIST-MVP.md`。ZIP 原始内容未能通过当前读取通道展开，未声称逐文件独立检查。
- [ ] 后续可改善备注编辑体验：将输入框直接限制为 2,000 字，而非允许输入第 2,001 字后在保存时拒绝；不影响本阶段验收结论。
- [ ] 行情接入、云同步、视觉/无障碍验收仍是独立工作项；本阶段通过不代表 PR 整体验收。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-01 — 研究备注输入上限体验修正
- [x] 自选页与证券详情页备注编辑框均在输入时即时限制为 2,000 个字符，保存层校验仍保留。
- [x] 两处真实 Android instrumentation 均覆盖粘贴 2,001 字并断言 `EditableText` 实际值为 2,000 字。
- [x] 修正两轮 CI 测试问题：语义断言改为读取 `SemanticsProperties.EditableText`；长文本边界测试结束后取消编辑，避免影响后续列表可见性断言。生产代码未因 CI 失败而回退。
- [x] head `fe45086148bc21f1f8bf3b9a58e8f385ea8241f0` 的 Android CI `53112453532` 与 Supabase Database CI `53112453859` 均 success。
- [ ] 为最终文档 head 生成受保护 QA 双 APK，ChatGPT 独立核验制品哈希后安排 Doubao 在 Xiaomi MI 9 / Android 10 / API 29 对两个编辑入口的 2,000 字即时截断做定向真机回归；只使用 QA 包。
- PR #4 继续 Draft/Open，不合并。



## 2027-01-01 — 研究备注 2,000 字即时输入上限真机验收收口

- [x] 最终 head `f9d07bac4ad221e688fef514c63c96d485b2ad96` 的 Android CI `53113782469`、Supabase Database CI `53113782471` 均 success。
- [x] QA workflow_dispatch `53114572019` 对准确 head 出包，verify/qa-signing 均 success；主 APK artifact `18392540594` SHA-256 `1d30505535bf28837e491b0214e4b0f4239f7d45545ff760d0a20e3763ce46a1`，instrumentation APK artifact `18391258780` SHA-256 `2ccc67e6975ab9561ae737411c1c5112bee4a4c91b6bcbc1c10db40b795c627f`，均经 ChatGPT 下载解包独立复算。
- [x] Doubao 在 Xiaomi MI 9 / Android 10 / API 29 使用准确 QA 双 APK 完成定向回归：自选页与详情页两个入口输入 2,001 字均即时截断为 2,000 字；2,000 字保存回读、短备注修改、双向同步、清空、重新进入及强杀冷启动持久化通过。
- [x] SQLite 各阶段 integrity_check=ok；报告中的 FATAL EXCEPTION、E AndroidRuntime、ANR in 均为 0；正式包 `cn.jiangu.app` 未启动/卸载/清数据/修改。
- [x] ChatGPT 已审阅 Doubao 完工报告及证据索引，确认本项定向真机验收 PASS；报告见 PR 评论 `8277917662`。证据 ZIP 未能通过当前读取通道展开，未声称逐文件独立复核。
- [!] QA 数据披露：测试过程中因自动化定位偏差，通过 QA UI 清空了 `SZSE:000001` 原 QA 备注 `QA恢复校验-银行样例B`；另将 `SSE:600000` QA 备注替换为 2,000 个 A。仅为 QA 数据变化，未触碰正式包/生产数据，未直接修改数据库文件。
- [ ] 下一步转入主要页面截图视觉验收与无障碍检查；真实行情、云同步仍为独立未完成项。
- PR #4 继续 Draft/Open，不合并。



## 2027-01-01 — 视觉与无障碍验收启动

- [x] 复核最终备注输入上限验收后的 Android CI run `53119834516` 与 Supabase Database CI run `53119834546`，均对 head `b988d3922ce27c6f00600071e5a7221579048c79` success。
- [x] 源码审查五个一级页面、证券详情、导航与设计系统；发现 README 将已实现的 SQLite 持久化/备份描述为尚未启用，已修正。
- [x] 新增 `docs/UI-ACCESSIBILITY-AUDIT.md`，明确视觉截图、TalkBack、48dp触控目标、字体缩放、焦点顺序和 WCAG 对比度验收矩阵。
- [x] 更新 `docs/ARCHITECTURE.md`，明确当前 SQLite/outbox 已实现但云同步未启用，避免将 outbox 误解为已上线同步。
- [ ] Doubao 使用 QA 包采集五个一级页面、详情页及自选空/有数据状态截图；执行 TalkBack、默认/1.3x 字体缩放、触控目标与焦点顺序检查，并提供 UI hierarchy/bounds 证据。
- [ ] ChatGPT 独立审阅截图与设备报告；先形成具体视觉/无障碍问题清单，再决定是否改 UI。真机验收前不宣称视觉或无障碍通过。
- [ ] 行情真实数据服务、云同步仍为独立未完成项。
- PR #4 继续 Draft/Open，不合并。


## 2027-01-01 — 首轮视觉/无障碍真机审计与修复

- [x] Muse 对准确 head `e6f00d6329e7aa4a682e687d6c97ffa1c0402700` 出 QA 双 APK；Android CI #712 / `53121797887`、Supabase #314 / `53121797941`、QA #713 / `53123188581` 均成功。ChatGPT 独立下载解包复算主包/测试包 SHA-256，均与 Muse 报告一致。
- [x] Doubao 在 Xiaomi MI 9 / Android 10 / API 29 完成首轮视觉/无障碍审计，报告 PR 评论 `8279581073`。无阻断，4 项明显、4 项轻微；TalkBack/自选空状态/非自选详情/深色模式等有未覆盖项。正式包与生产数据未触碰，QA DB 逻辑 dump 前后无差异且 integrity_check=ok。
- [x] 完整报告与审计边界写入 `docs/UI-ACCESSIBILITY-AUDIT.md`。证据 ZIP 报告 SHA-256 已记录；当前通道未能展开 ZIP 原始内容，不宣称逐文件复核。
- [x] ChatGPT 已直接修复：自选备注折叠摘要/展开，卡片详情点击与备注语义分离；添加/备注/删除错误状态隔离并在弹窗关闭时清理；输入框错误状态/辅助文本和 live region；选中导航文字对比度；Material3 surface container roles 对齐蓝灰设计 Token。
- [x] 新增 instrumentation：长备注默认折叠且作为独立语义节点、展开后仍可单独读取、证券详情点击仍可用；添加证券校验错误取消后不残留在页面。
- [ ] 等待当前最新代码 head 的 Android CI 和 Supabase Database CI；若失败，ChatGPT 直接诊断修复。
- [ ] CI 通过后生成准确 head 的受保护 QA 双 APK，ChatGPT 独立核验哈希，再安排 Doubao 复测 V-01～V-06 及完整 TalkBack/错误播报；补测空状态需用 instrumentation fixture，不得清空既有 QA 数据。
- [ ] V-07 禁用按钮文字与 V-08 弹窗背景遮罩/大字体底部余量，结合复测结果再决定是否调整；不为追求形式一致而牺牲可读性。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-01 — 第二轮视觉/无障碍复测与第三轮修复

- [x] Doubao 使用准确 head `c3dc747804b8c5cac6031ed469c4d842e23f4bdf` 的 QA 双 APK 完成 Xiaomi MI 9 / Android 10 / API 29 定向复测；报告见 PR 评论 `8280961608`。
- [x] V-01 长备注折叠、展开/收起；V-02 长备注不再并入详情按钮朗读；V-03 添加错误取消后不残留；V-05 导航对比度；V-08 字体缩放无裁切均通过定向复测。
- [x] 复测确认 V-04 TalkBack 错误自动播报未生效；V-06 交易所选择器 outline 仍残留 Material3 紫灰；V-07 禁用筛选按钮文字对比度仍为 1.67:1。另发现备注节点不可聚焦、证券信息重复朗读。
- [x] ChatGPT 已直接提交第三轮修复：`d639a3a` 主动播报错误并提高禁用按钮文字对比度；`0967368` 备注节点可聚焦且详情动作使用单一语义标签；`554b7ff` outlineVariant 对齐蓝灰 Token；`7cc93fc` 增加对应 instrumentation 断言。
- [x] 将完整报告结论、设备边界、证据 ZIP SHA-256 和审阅限制写入 `docs/UI-ACCESSIBILITY-AUDIT.md`。
- [ ] 等待第三轮修复最终 head 的 Android CI 和 Supabase Database CI；失败由 ChatGPT 直接诊断修复。
- [ ] 双 CI 通过后，生成准确 head 的受保护 QA 双 APK；ChatGPT 独立下载解包核验哈希与测试报告。
- [ ] Doubao 第三轮复测：TalkBack 错误自动播报、备注线性焦点可达、卡片证券资料不重复朗读、outlineVariant 蓝灰色、禁用按钮对比度 ≥3:1；回归 V-01～V-08、48dp、字体缩放和 QA/正式包隔离。
- [ ] 自选空状态需通过独立 instrumentation fixture 验证，不得清空既有 QA 数据；非自选详情当前无可达入口，记录为 NOT TESTED；深色模式目前无 darkColorScheme，作为未实现能力记录。
- 视觉/无障碍整体验收仍未通过；PR #4 保持 Draft/Open，不合并。


### 第三轮 CI 编译修复追踪

- [x] Supabase Database CI run 53139539339（head faa74a7）通过。
- [x] Android CI run 53139539448 在 instrumentation 测试编译阶段失败：assertIsFocusable 在当前 Compose UI Test 依赖中不存在；生产代码已编译。
- [x] ChatGPT 直接提交 53a2585955e7b5359e3b05b4a7daf68ef63a04d4，移除不支持的断言 API，保留 .focusable() 生产实现和备注语义节点存在性断言。
- [ ] 等待修复后最新 head 的 Android CI / Supabase CI；成功后再执行 QA 双 APK 哈希核验与 Doubao 第三轮真机 TalkBack 回归。
- PR #4 保持 Draft/Open，不合并；视觉/无障碍整体验收仍未通过。


### 当前 head CI 已通过，等待准确 head QA 包

- [x] Android CI #735 / run `53146897483`（head `859b913983956e2c3e9569dce1162ce05054152c`）通过。
- [x] Supabase Database CI #334 / run `53146897453`（同一 head）通过。
- [x] ChatGPT 独立下载并解析 instrumentation artifact `18404153657`：113 tests，0 failures，0 errors，0 skipped；artifact ZIP SHA-256 `3af2a4e4f7d41acd812263227a00b6d082f4da7f8cfe2a22a3341a04f4a4e877`。
- [ ] Muse PR 评论 `8282242754` 提供的 QA 双 APK 对应旧 head `f112826...`，不适用于当前 head；已在 PR 评论 `8282826072` 请求准确 head `859b913...` 的受保护 QA 双 APK。
- [ ] 收到准确 head QA 包后，ChatGPT 独立下载、解包、复算主包/测试包 SHA-256，再交 Doubao 做第三轮真机 TalkBack 和视觉回归。
- PR #4 保持 Draft/Open，不合并；整体视觉/无障碍验收仍未通过。


## 2027-01-01 — 第三轮真机复测审阅与补充门禁
- [x] Doubao 在 Xiaomi MI 9 / Android 10 / API 29 对准确 head `d9e96875d1873620f96840552301679ceb6f6e7e` 完成第三轮视觉/无障碍报告；报告见 PR 评论 `8284230928`，报告链接 https://aka.doubaocdn.com/s/3UDVNqrO7x。
- [x] ChatGPT 已独立核对该 head 的 Android CI #736、Supabase #335、QA workflow #737 的 verify/qa-signing 状态；独立下载解包 QA 双 APK 并复算 SHA-256，与 Muse 报告一致；CI instrumentation 113 tests 全通过。
- [x] 报告级审阅：V-01、V-03～V-08 报告 PASS；QA 数据逻辑 dump 前后差异 0、integrity_check=ok，正式包未触碰；空状态、非自选详情、深色模式保持 NOT TESTED。
- [ ] **V-02 补充门禁：** Doubao 本轮主要使用 TalkBack 方向键导航，并明确未能注入/完成 TalkBack 左右滑动手势。方向键几何导航不能替代 TalkBack 触摸手势线性导航。需用真机 TalkBack 左右滑动，验证折叠备注可达、展开全文可读、展开/收起独立焦点、证券详情动作不重复朗读；提交步骤与 TTS/录屏证据。补测通过后 ChatGPT 再关闭 V-02 门禁。
- [ ] 后续可改进交易所输入框描边对比度：本轮颜色去紫灰通过，但报告测得 `#CBD5DC` 对底色 `#E8EEF2` 为 1.27:1；需评估是否应达到 3:1 非文本控件边界目标。
- [ ] 证据 ZIP 当前读取通道不能展开，ChatGPT 已审阅完整报告文本但未逐文件独立复核 ZIP 内原始截图/XML/TTS/DB 快照；保留此证据边界。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-02 — V-02 TalkBack 真实触摸手势补测收口

- [x] Doubao 对第三轮 QA APK（head `d9e96875d1873620f96840552301679ceb6f6e7e`）完成真实 TalkBack 触摸探索手势补测；PR 评论 `8285798990`。
- [x] V-02 四项均 PASS：折叠备注线性焦点可达；展开备注全文 TTS 完整；展开/收起控件独立焦点；证券详情动作不重复朗读。方向键证据不再作为本轮通过依据。
- [x] ChatGPT 审阅方法学说明、线性焦点顺序和 TTS 记录，关闭 V-02 补测阻断。
- [!] 记录非阻断缺陷 D1（展开/收起后无状态播报）和 D2（展开后焦点丢失并回到页面首项）；建议列入后续可访问性改进任务。
- [!] 证据 ZIP 当前读取通道无法展开，审阅边界已记录；依据 PR 评论内报告文本和 TTS 逐步记录作出结论。
- [ ] 自选空状态、非自选详情、深色模式仍未覆盖/未实现，不得标记为已完成。
- [ ] V-06 描边对比度 1.27:1 的后续评估仍保留。
- PR #4 继续 Draft/Open，不合并。


## 2027-01-02 — 视觉/无障碍第三轮门禁收口

- [x] V-02 TalkBack 真实触摸探索补测通过（Doubao 报告 PR 评论 `8285798990`；ChatGPT 审阅评论 `8292914335`）。
- [x] 最新文档 head `dd5c970e589935e74ba660a868ef1b7e6b3d3bb3` 的 Android CI #739 / run `53212198571` success。
- [x] 同 head Supabase Database CI #337 / run `53212198573` success。
- [x] Android instrumentation XML 独立解析：113 tests，0 failures，0 errors，0 skipped（artifact `18429724006`）。
- [x] 本轮第三轮视觉/无障碍验收门禁收口；不代表所有页面、深色模式、空状态和非自选详情均完成无障碍验收。
- [ ] 后续单独排期 D1（展开/收起状态播报）与 D2（展开后焦点保持/恢复）。
- [ ] V-06 选择器描边 1.27:1 对比度继续评估。
- PR #4 继续 Draft/Open，不合并。


## 2027-01-02 — 后续无障碍改进：D1/D2

- [x] 已实现长备注展开/收起的 stateDescription，并在状态变化时主动播报“研究备注已展开”/“研究备注已收起”。
- [x] 已在展开/收起状态变化后请求焦点回到展开/收起按钮，目标是避免长备注展开后 TalkBack 焦点跳回页面首项。
- [x] instrumentation 增加展开/收起状态语义断言。
- [ ] 等待最新 head Android CI / Supabase CI 成功，并检查 instrumentation 结果。
- [ ] 以准确 head 生成 qa-signing QA 主 APK 与测试 APK，独立核验 SHA-256。
- [ ] Doubao 在 Xiaomi MI 9 上以 TalkBack 真实左右滑动复测：状态变化播报是否清晰且不重复；展开后焦点是否仍停留在备注展开/收起控件附近；连续左右滑动不应重置到页面首项。
- [ ] 若 TalkBack 复测通过，更新本文件及 docs/UI-ACCESSIBILITY-AUDIT.md，保留证据限制与设备边界。


## 2027-01-02 — D1/D2 真机复测结果与 D2 展开路径修复

- [x] Doubao 对准确 head `e876d46d8081cacbe324a4f3af4a4720c0932470` 的 QA 主 APK 完成 MI9 / Android 10 / TalkBack 真实触摸探索复测（PR 评论 `8294982819`）。
- [x] D1 展开/收起状态播报 PASS，各 3 次，正确且无有声重复。
- [x] D2 收起路径 PASS；长备注摘要/全文焦点、详情动作独立朗读回归 PASS。
- [ ] D2 展开路径 FAIL，3/3：展开 2,000 字备注后按钮离开视口，TalkBack 焦点丢失并跳回页面首尾。此项是当前唯一 D1/D2 真机阻断。
- [x] ChatGPT 已直接修复：在备注切换按钮上添加 `BringIntoViewRequester`，状态变化后先滚动按钮进入可视区域，再请求焦点，最后播报状态；instrumentation 增加展开后按钮 `assertIsDisplayed` 等待断言。代码提交：`d2cab566`、`f9b20e4`；测试提交：`ce940255`。
- [ ] 新 head CI / Supabase CI / instrumentation 验证。
- [ ] CI 通过后 Muse 对准确 head 生成 qa-signing 双 APK，ChatGPT 独立核验哈希。
- [ ] Doubao 对准确 head 在 MI9 上重新验证 D1/D2，重点确认展开后焦点回到“收起备注”且左右滑动连续，不跳页首/页尾。
- PR #4 继续 Draft/Open，不合并。


## 2027-01-02 — D2 BringIntoView 修复后 CI/QA 验收

- [x] Muse 修复前一版 instrumentation teardown/异步刷新竞态，提交 `ec3d14898f4894bac1de747e07ba786eac09b340`（仅测试代码）。
- [x] Android CI #751 / run `53227168526` 与 Supabase Database CI #348 / run `53227168536` 均成功。
- [x] ChatGPT 独立解析 instrumentation artifact `18435894862`：113 tests，0 failures/errors/skipped。
- [x] Muse 对准确 head `ec3d148` 生成 QA 双 APK；workflow #752 / run `53228208507` 的 verify 与 qa-signing 均成功。
- [x] ChatGPT 独立复算 QA 主包 SHA-256：`d44cdc1a052ba52c95eb5330e4d9ff7408c7480c369d40120e8ec4ceeed56f84`；测试包 SHA-256：`2f233c3f417a99d2a56f1da74904f47f153eabb221b3e1deea96fec249e365d2`，与 Muse 报告一致。
- [ ] Doubao 使用该准确 head QA 主包在 MI9 / Android 10 / TalkBack 真实左右滑动复测 D2 展开后按钮可视性与焦点连续性；同步回归 D1 播报、D2 收起路径、长备注朗读及详情按钮独立焦点。不得用 DPAD 或 instrumentation 代替真实 TalkBack 触摸线性导航。
- [ ] 收到真机报告后 ChatGPT 独立审阅方法、焦点顺序、TTS 与数据/环境还原记录，再更新验收结论。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-02 — D1/D2 第二轮真机复测与后续修复

- [x] Doubao 对准确 head ec3d148 QA 主 APK 完成 MI9 TalkBack 真实触摸探索复测（PR 评论 8296096741）。D1 收起 PASS；D1 展开 FAIL 3/3（状态公告未播报，仅听到备注全文）；D2 收起 PASS；D2 展开仍 FAIL 3/3（按钮可见，但 TalkBack 焦点停留在备注正文）。后续左右滑动连续，不再跳首尾。
- [x] 回归项目通过：折叠摘要/展开全文可读、详情按钮独立焦点、详情导航返回；QA DB 逻辑 dump diff 0、integrity_check=ok、正式包未触碰。
- [x] ChatGPT 第二次修复：提交 072d3a91d3bb5a5819ea41a75e590383b156546d 将备注切换按钮移至备注正文之前，避免长文本增长改变按钮位置；状态公告延迟 700ms，减少被正文 TTS 抢占的可能。提交 782d1400274bf90c7788088f0130f883c3d0caec 移除测试中的手动滚动，改为断言展开后按钮无需测试干预仍可见。
- [ ] 等待当前最新 head CI 与 instrumentation 全绿；随后 QA 签名出准确 head 双 APK 并独立核验哈希。
- [ ] Doubao 在 MI9 用真实 TalkBack 左右滑动复测：D1 展开/收起播报均各一次；D2 展开后焦点停留在“收起备注”按钮、按钮可见；D2 收起后焦点回“展开备注”；连续左右滑动不跳首尾。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-02 — D1/D2 真机门禁最终收口（head 05c2f3b）

- [x] Android CI #756 / run `53234169844` success；Supabase Database CI #352 / run `53234169873` success。
- [x] Muse 对准确 head `05c2f3b202e785659f2ba35deea2fe13c7e1d11e` 触发受保护 QA workflow #757 / run `53235180696`；verify / qa-signing 均 success。
- [x] ChatGPT 独立下载解包并核验 QA 双 APK：主包 artifact `18441070585` SHA-256 `e903210924ac0abe6626b09be0daa119de5a46874cc433da38d62c8b9159c254`；测试包 artifact `18439674354` SHA-256 `7222af7b662c418287e7e82101cf7ef0cd729d9bec220d6aca552735a72d3b84`。大小、哈希与 Muse 报告一致；测试 fixture 未混入主包。
- [x] Doubao 使用准确 QA 主包在 Xiaomi MI 9 / Android 10 / API 29 / TalkBack 8.0.0.255370584 完成 V-05 真实触摸探索复测（PR 评论 `8297936543`）：D1 展开/收起播报均 PASS 3/3；D2 展开焦点落在「收起备注」按钮 PASS 3/3；D2 收起焦点回「展开备注」PASS 3/3；展开/收起后左右滑动连续，不跳页首尾；备注摘要/全文、详情按钮及详情返回回归 PASS。
- [x] 按 Doubao 报告，QA DB 测前/测后 SQL dump diff 0、integrity_check=ok、foreign_key_check 为空；正式包未触碰；TalkBack/设备设置恢复，adb unroot。
- [x] ChatGPT 已独立读取并审阅 Doubao 完整 Markdown 报告，包含逐次 TTS 原文/时间、焦点框截图索引、滑动焦点顺序、DB 校验和环境恢复记录。报告链接：https://aka.doubaocdn.com/s/1UEqPfCk43；证据 ZIP：https://aka.doubaocdn.com/s/Q8erAxyBfl（SHA-256 `7dd77ec4cc350714227f416172c7150b012b1d44b449170026dbd1bd6d800efd`）。ZIP 未能逐文件展开，未声称独立检查其中每个原始文件；本轮未录屏。
- [x] **D1/D2 真机阻断关闭。** 后续仅保留非本轮阻断项：自选空状态、非自选详情入口、深色模式未覆盖/未实现；V-06 描边对比度后续评估独立跟踪。
- PR #4 继续 Draft/Open，不合并；本次无源码改动，只有验收文档更新。


## 2027-01-02 — V-06 非文本控件边界对比度整改（待 CI/真机验收）

- [x] 确认交易所选择器使用 OutlinedButton，其主题边界来自 Material 3 outline；原主题将 outline 与 outlineVariant 同时设为 #CBD5DC，相对 #E8EEF2 仅 1.27:1。
- [x] 新增强交互边界 Token OutlineStrong = #6F8492，将 outline 指向强 Token；保留 outlineVariant = #CBD5DC 作为弱装饰线。
- [x] 静态计算强边界色对 #E8EEF2 为 3.33:1，对白色为 3.90:1。
- [ ] Android CI / Supabase Database CI / instrumentation 全绿。
- [ ] Muse 对准确 head 执行受保护 qa-signing 出包；ChatGPT 独立核验 QA 主 APK 与 instrumentation APK 哈希。
- [ ] Doubao 在 Xiaomi MI 9 / Android 10 / API 29 真机复测交易所选择器、OutlinedTextField 未聚焦/聚焦/错误态边界和整体视觉；提供采样色值、计算过程、截图及 TalkBack 回归结果。
- [ ] ChatGPT 独立审阅证据后关闭 V-06；空状态、非自选详情、深色模式仍未覆盖/未实现。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-02 — V-06 真机复测发现控件 Token 未生效及修复

- [x] Doubao 对准确 head `94f80da65796a56ce2c137364ec9a0db66abaca7` 的 QA 包完成 MI9 / Android 10 / API 29 复测（PR 评论 `8300185146`）。OutlinedTextField 未聚焦/聚焦/错误态边界 3.33:1 / 9.98:1 / 5.59:1 均通过；TalkBack 回归通过，整体描边未见过重。
- [ ] 交易所选择器 FAIL：实际 OutlinedButton 边框仍为 `#CBD5DC`，对 `#E8EEF2` 仅 1.27:1；默认、输入框聚焦、菜单展开、错误态均如此。主题 `outline=#6F8492` 未被该按钮默认边框实际采用。
- [x] ChatGPT 已直接修复：交易所选择器显式传入 `BorderStroke(1.dp, MaterialTheme.colorScheme.outline)`，避免依赖 Material3 默认边框 Token；提交 `a91c2ef470e5e3e1d81122db18f7bca09ce2eda8`。
- [ ] 对新 head 重新执行 Android CI、Supabase Database CI 和 instrumentation；成功后由 Muse 生成准确 head 受保护 QA 双 APK，ChatGPT 独立核验 SHA-256。
- [ ] Doubao 使用新 head 的 QA 主 APK，在 MI9 上复测交易所选择器默认/聚焦/菜单展开/错误态边框采样，确认至少 3:1 且整体描边不过重，并执行 TalkBack 回归。
- [ ] ChatGPT 审阅真机证据后再关闭 V-06。旧 head `94f80da` 的 QA 包不得用于新修复验收。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-02 — V-06 交易所选择器边界对比度真机验收收口

- [x] Doubao 使用准确 head `d295186b5cb554f056fb110d8f43e8c8efd67b4d` 的 QA 主 APK artifact `18449003490`（SHA-256 `bd53a69952ac15748d544890759d8c25a7a61052c83e72ad53c0ffc58c7e9473`），在 Xiaomi MI 9 / Android 10 / API 29 完成四态真机复测；报告见 PR 评论 `8301187389`，报告 Markdown：https://aka.doubaocdn.com/s/zW0t4P4O6M。
- [x] 默认、输入框聚焦、下拉菜单展开、错误态四种状态边框均为 `#6F8492`，相邻背景 `#E8EEF2`，厚度 3px≈1.09dp，对比度 3.33:1；旧色 `#CBD5DC` / `#CAC4D0` 不再出现在选择器边框带内。
- [x] 输入框未聚焦/聚焦/错误态对比度 3.33:1 / 9.98:1 / 5.59:1；整体描边不过重；TalkBack 回归 PASS。
- [x] QA 数据按报告核验：SQL dump 前后 69 行 diff 0，integrity_check=ok，foreign_key_check 空，关键表行数一致；正式包未触碰，设备辅助功能设置恢复。
- [x] ChatGPT 已完整读取报告 Markdown 并交叉核对 PR 评论、准确 head、APK SHA-256、四态采样和方法记录，关闭 V-06。
- [!] 证据边界：证据 ZIP 106 项（SHA-256 `5ebe512f5d83235d497af0b553984a5bf63c473961e843794efc70766bf22e9a`）无法在当前通道展开；未逐文件独立检查原始截图/日志/DB 文件。未录屏；TalkBack 本轮一次完整回归，未重复 V-05 的三连测试。完整报告与报告内的逐像素采样、TTS 时间记录和数据检查已审阅。
- [x] V-06 阻断关闭。后续未覆盖：自选空状态、非自选详情入口、深色模式，仍需单独排期。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-02 — V-07 自选空状态无障碍审计启动

- [x] ChatGPT 审阅 `WatchlistScreen` 状态分支：loading / loadError / empty / populated 分离；空态文案为「还没有添加自选证券」及说明，页面顶部有「添加证券」按钮。
- [x] 发现空状态标题缺少 heading 语义；已为共享 `EmptyState` 标题增加 Compose `heading()`，保留标题和说明的独立语义节点。
- [x] instrumentation 扩展：检查空状态标题 Heading 语义、说明可见、添加按钮具备点击动作；Activity recreation 后空状态原断言保留。
- [ ] Muse 对最新 head 执行 Android CI（instrumentation 全量）与 Supabase Database CI；完整报告失败和重跑。
- [ ] Muse 对准确 head 执行受保护 qa-signing 出包；ChatGPT 独立验包 SHA-256、测试 fixture 隔离。
- [ ] Doubao 在 Xiaomi MI 9 / Android 10 / API 29 用准确 QA APK 做 TalkBack 真机验证：标题导航、朗读顺序、添加证券 CTA、空态→有数据状态焦点恢复、取消/保存返回。
- [ ] 视觉与缩放检查：默认、1.3x（必要时 1.5x）字体；48dp 触控目标；无裁切/重叠/导航遮挡；截图与 UI bounds 证据。
- [ ] 保持 QA 数据：不得清空既有 QA 数据或触碰正式包；独立 instrumentation fixture 隔离空态前置条件，记录 DB dump diff / integrity / foreign keys。
- [ ] ChatGPT 审阅 CI、QA 制品和 Doubao 原始报告后再决定是否关闭 V-07。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-02 — V-07 CI 与 QA 制品独立核验通过，等待真机验收

- [x] Android CI #766 / run `53269543636` 在准确 head `6d5589f54fbf25915f5476b56d725347a141ef26` 成功；verify 全步骤通过，API 35 模拟器真实执行 instrumentation 并上传报告。
- [x] Supabase Database CI #359 / run `53269543618` 成功；临时 Supabase stack、migrations、pgTAP database/RLS tests 与关闭步骤均通过。
- [x] 受保护 QA workflow #767 / run `53271384380` 对同一准确 head 执行，verify 与 qa-signing 均成功；签名密钥清理步骤通过。
- [x] instrumentation artifacts #18455105746（CI）与 #18455461248（QA workflow）均独立解析：113 tests / 0 failures / 0 errors / 0 skipped；MainNavigationTest 全部通过，含空状态 Activity recreation 断言。
- [x] QA 主 APK artifact #18454934307，21,984,685 B，SHA-256 `e3af28a70271d2742795ccd06f8d9f29a6776d766e7633bc11bf1eeda38b5d06`；QA instrumentation APK artifact #18455017805，1,162,814 B，SHA-256 `318deca6a0e20420e78d925ff42586f5eeff58dd2b945e35917072d2a1b921a5`。ChatGPT 已独立下载、解包并复算 APK 哈希，均与 Muse 报告一致。
- [x] DEX 隔离：主 APK 14 个 DEX 均不含 `createNonEmptyWatchlistFixture`；该 fixture 仅在 instrumentation APK 的 `classes4.dex`。
- [x] GitHub artifact ZIP SHA-256 与 Actions API digest 一致。Artifacts 预计于 2027-01-16 到期。
- [ ] Doubao 在 Xiaomi MI 9 / Android 10 / API 29 对准确 QA 包完成 TalkBack 触摸探索、heading 导航、添加/取消/保存、空态→有数据焦点恢复、默认/1.3x 字体布局、48dp 触控目标、DB 安全与环境恢复验收；任务已下发 PR 评论 `8302845948`。
- [ ] ChatGPT 独立审阅 Doubao 完整报告及原始证据后，再决定是否关闭 V-07。
- 当前结论：源码/自动化 CI/QA 出包门禁 PASS；**真机无障碍验收仍 OPEN**。PR #4 继续 Draft/Open，不合并。
