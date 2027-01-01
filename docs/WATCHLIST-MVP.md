# Watchlist MVP — Personal Research List

**Status: implementation specification**
**Product mode: single-user, local-first personal A-share research workspace with cloud sync.**

## Product decision

The first usable vertical is a durable personal securities watchlist. It is not a trading list and must not place orders. The feature works without a market-data provider, without login, and without network access. When the user signs in, the same personal watchlist synchronizes across devices according to docs/CLOUD-SYNC.md.

## MVP user outcomes

1. Add a security by exchange-qualified code and display name.
2. View the user's securities in a stable, predictable list.
3. Open a security detail page from a watchlist row.
4. Remove a security with an undo opportunity.
5. Add and edit a short research note per security.
6. Retain the list and notes after app restart and process death.
7. Use the list offline and sync it across authenticated devices.
8. Clearly distinguish locally entered/static security identity from unavailable market quotes.

## Scope

### Included
- A-share security identity: normalized code, exchange, display name.
- Watchlist membership and deterministic ordering.
- Optional user note and created/updated timestamps.
- Add, edit note, remove, and restore after accidental removal.
- Empty, loading, normal, storage-error, and sync-status states.
- Local persistence, schema version, corruption handling, and user-controlled export/import.
- Durable outbox and provider-neutral sync contracts.
- Accessibility semantics for actions and list rows.

### Excluded from this vertical
- Live or delayed market quotes and automatic security-master downloads.
- Brokerage accounts, order placement, or trading.
- Collaboration and multi-user shared lists.
- AI-generated buy/sell decisions.
- Complex groups, tags, alerts, screening rules, and charting.

## Data model

Use platform-independent Kotlin domain types.
- SecurityId: canonical exchange-qualified identifier, never code-only.
- Security: SecurityId, display name, exchange, and optional market segment.
- WatchlistEntry: stable UUID, Security, note, created-at, updated-at, and deterministic sort key.
- WatchlistSnapshot: schema version and ordered entries.
- SyncMutation: stable operation UUID, record UUID, operation type, base revision, payload reference, and creation time.
- SyncMetadata: remote revision/cursor and last acknowledged mutation metadata; no credentials.

Normalize identifiers at the boundary. Reject blank names, malformed codes, unsupported exchanges, and duplicate active SecurityId values. Do not silently merge two different exchange-qualified securities. The first version supports Shanghai, Shenzhen, and Beijing A-share identifiers. Do not infer exchange from an ambiguous code when the user has not supplied enough information; ask for the exchange or provide an explicit selection.

## Local persistence

Use a versioned local data store as the immediate source of truth for UI reads and writes. It must persist both the watchlist and durable sync outbox. The implementation may begin with the existing Kotlin serialization JSON support, but it must support atomic snapshot replacement and transactional consistency between a user edit and its outbox mutation. If a single-file JSON design cannot guarantee that consistency, introduce a small local database with formal schema migrations rather than shipping a lossy outbox.

Requirements:
- Store in app-private internal storage; protect sensitive local session material separately using platform secure storage.
- Include explicit schema versions and migration tests.
- Write complete snapshots to temporary storage and atomically replace prior snapshots where supported.
- Keep the last known-good snapshot until replacement is complete.
- On read, validate schema version, identifiers, duplicate IDs, and required fields.
- Never silently overwrite corrupt data with an empty list.
- If parsing or validation fails, preserve damaged data, surface a recoverable error, and offer export/restore or reset with explicit confirmation.
- Unknown future schema versions must not be rewritten by an older app version.
- Export/import is user-initiated, validated, and independent of cloud sync. Import previews counts/conflicts before replacing or merging current data.
- Do not log notes or exported contents.

## Architecture

- core/domain: identifiers, entities, validation rules, provider-neutral repository/sync contracts, conflict rules, and pure unit tests.
- app/data: local persistence, durable outbox, Supabase adapter, authentication/session integration, sync worker, and composition root.
- app/ui: state holders and Compose screens; UI must not read/write files or call Supabase directly.
- core/designsystem: reusable list row, empty state, inline validation, destructive confirmation, sync status, and conflict components.
- Local writes are committed immediately. Sync is asynchronous and never blocks the user from editing.
- Serialize local mutations through one repository owner to prevent lost updates.

## Interaction behavior

- Add flow requires exchange, code, and display name in MVP; no fake search results.
- Duplicate addition focuses or navigates to the existing entry and explains that it is already in the list.
- Remove flow offers Undo; deletion must become a sync tombstone so it propagates to other devices.
- Note editing has explicit save/cancel behavior and does not discard edits on navigation without warning.
- Empty state offers a direct add action.
- Signed-out state clearly says the list is stored only on this device; signing in enables sync.
- Sync status distinguishes synced, pending, offline, authentication-required, and recoverable-error states.
- Conflict resolution preserves both note versions and requires an explicit user choice.
- Every actionable icon has a meaningful content description and adequate touch target.
- TalkBack labels include security name and exchange-qualified code.

## Tests and acceptance

### Domain unit tests
- Valid Shanghai, Shenzhen, and Beijing identifiers normalize consistently.
- Invalid or ambiguous identifiers are rejected.
- Duplicate active SecurityId is rejected.
- Notes and timestamps survive serialization round-trip.
- Ordering is deterministic.
- Invalid snapshot versions and malformed entries are rejected.
- Mutations have stable IDs and are idempotent.
- Concurrent same-note edits produce a recoverable conflict rather than silent overwrite.

### Local storage tests
- First launch returns a valid empty snapshot.
- Write/read round-trip preserves all fields and ordering.
- Interrupted write leaves the previous valid snapshot readable.
- Corrupt JSON does not silently become an empty list.
- Unknown future schema version is preserved and reported.
- Local mutation and outbox insertion are atomic.
- Process death does not lose pending mutations.

### Sync tests
- First device uploads; second device downloads the same records.
- Offline edits upload after reconnection.
- Retry after timeout does not create duplicates.
- Partial failure leaves unacknowledged operations pending.
- Delete tombstones propagate and do not resurrect.
- Concurrent note edits preserve both versions.
- Sign-out pauses sync but keeps local data.
- New-device restore never silently overwrites non-empty local data.
- RLS prevents cross-user reads and writes.

### Compose / instrumentation tests
- Empty state and add action are visible.
- Valid add creates a row; duplicate add is prevented.
- Note edit survives navigation and Activity recreation.
- Remove and Undo behave correctly.
- Row opens the correct security detail route.
- Sync status and conflict resolution are accessible to TalkBack.

### Definition of done
- The watchlist is usable with no network connection and without signing in.
- All list changes survive app restart and process death.
- Two authenticated devices converge after sync without data loss.
- No fabricated quote or price appears.
- RLS isolation, local persistence, sync retries, conflict behavior, lint, builds, and emulator UI tests pass in CI.
- Screenshots cover empty, populated, validation-error, note-edit, pending-sync, and conflict states.
- The feature is not complete based only on compilation or navigation tests.

## 2027-01-01 local CRUD implementation
- Added a local add flow requiring a six-digit code, name, and explicit exchange selection (Shanghai, Shenzhen, or Beijing).
- Added research-note editing (maximum 2,000 characters).
- Added confirmed removal via a durable DELETE tombstone and an immediate undo action that restores the same record identity.
- All operations call the existing SQLite transaction + outbox mutation path. The UI does not access SQLite directly and cloud upload remains disabled.
- Added an instrumentation scenario covering add → edit note → remove → undo against the real local database.
- Pending: strict CI, device verification, duplicate/invalid input UX coverage, screenshots and accessibility review.


## 2027-01-01 本地自选 CRUD CI 复核

- 当前实现分支提交：`cf427c7a25dffd5c92dd68224fb995c1f9774792`。
- Android CI：`53062147517`，verify 成功；包含单元测试、lint、APK构建及 Android Emulator instrumentation/process-restoration 检查。
- Supabase Database CI：`53062147501`，成功。
- 前一轮 Android CI `53060984983` 因 `MainNavigationTest.kt` 缺少 `onAllNodesWithTag` 导入失败；`cf427c7` 已补齐导入，最新两条 CI 均通过。
- QA签名 job 在 PR CI 中按设计跳过；真机验收仍须在 `integration/foundations-ci` 上手动触发 Android CI 的 `workflow_dispatch`，并满足仓库变量 `QA_SIGNING_ENABLED=true` 与 `qa-signing` 环境审批要求。未生成本次提交的 QA 签名 APK，不能开始本轮 Doubao 真机复测。
- PR #4 继续保持 Draft/Open，不合并；生产包与生产数据不得用于QA。


## 2027-01-01 本地自选 CRUD 真机回归与独立验收

- QA 构建：Android CI workflow_dispatch run `53065075978`，head `1e3d5ca0dd49ae5de1b734b6741c27b7494b879b`；verify 与 qa-signing 均成功。QA 主包 artifact `18370973886`，测试包 artifact `18372350282`。设备安装回读 SHA-256 与构建记录一致（主包 `2031a099df2f0a5f9dd26be18bc1943e96eabf622a85589eae2c60c6245fc306`；测试包 `bc1f8bbb967e8c11b6a5870737b695ec7805c712dc1c1ad69639878088791656`）。
- Doubao 在 Xiaomi MI 9 / Android 10 / API 29 上仅使用 QA 包完成添加、编辑备注、页面切换后备注保留、删除、撤销同一 UUID、强制结束后冷启动持久化；SQLite integrity_check=ok。新增证券 `SZSE:000858`，备注 `CRUD-note-2027-wuliangye`；删除/撤销前后 UUID 不变。
- 输入校验通过：非六位/非数字代码、空名称、81字符名称、重复证券均显示对应错误，不崩溃。明确选择深交所后新增记录正确显示。
- 稳定性报告：应用 FATAL EXCEPTION / AndroidRuntime fatal / ANR 均为 0；正式包 `cn.jiangu.app` 安装时间与版本未变，未卸载、清理或操作正式数据。
- **ChatGPT 独立验收结论：本地自选 CRUD 定向真机回归 PASS。** 依据为 Doubao 在 PR 评论 `8270048943` 提供的设备、构建、哈希、数据库与日志报告；完工报告 https://aka.doubaocdn.com/s/JlD3d9PJ8U，证据 ZIP https://aka.doubaocdn.com/s/2T4CvpEb4Z。当前验收是对报告和其证据清单的审阅，不声称已逐文件独立复核 ZIP 原始内容。
- **未覆盖/保留项：** 真机未验证 2,000 字备注边界；由于 adb 中文文本注入限制，本轮新增名称/备注使用 ASCII，中文现有记录仍正常显示；完整 SAF 导入/导出与 reset 套件不在本轮范围（已有独立历史验收）。后续补充人工中文输入与长备注边界检查，并进行截图/无障碍视觉验收。
- 对应 Android CI run `53063849442` 与 Supabase Database CI run `53063849464` 均在同一 head 成功；QA workflow run `53065075978` 亦成功。
- PR #4 继续 Draft/Open，不合并；本次不授权合并。


## 2027-01-01 自选进入证券详情导航闭环

- 自选列表卡片现可点击，并以交易所限定的稳定标识（例如 `SSE:666001`）导航到 `SecurityDetailRoute`；详情页显示证券标识及“行情未接入”数据质量状态，不伪造价格或行情。
- `WatchlistListItem` 增加 `securityId`，由 `entry.security.id.value` 映射，避免从展示代码推导交易所身份。
- instrumentation 使用真实 SQLite 自选数据，验证点击 `666001` 后显示 `SSE:666001`，并可返回原自选列表。
- 首轮 Android CI 因 DTO 缺少 `securityId` 编译失败（run `53078526686`）；修复提交 `53424c87422d96cd73380cb93095af36abbc421c` 后，Android CI `53080088379` verify success，Supabase Database CI `53080088343` success。QA signing 按 PR 事件策略跳过。
- 当前状态：**导航最小闭环及自动化 CI 通过；尚未完成 QA 签名包真机复测、视觉验收、详情信息/研究内容实现。** PR #4 继续 Draft/Open，不合并。


## 2027-01-01 自选 → 证券详情导航真机验收

- QA 构建：Android CI workflow_dispatch run `53083236371`（run #679），head `ba6f2977933048a321b06e98c44960f89cc14e0b`；verify 与 qa-signing 均成功。QA 主包 artifact `18378313951`，安装包名 `cn.jiangu.app.qa`；instrumentation artifact `18378788217`，测试包名 `cn.jiangu.app.qa.test`。
- Doubao 在 Xiaomi MI 9（cepheus）/ Android 10 / API 29 上核对安装后两个 APK SHA-256 与构建报告一致；仅操作 QA 包。
- 真机点击 `SSE:666001`、`SZSE:000858`、`SSE:600000` 均进入对应证券详情，标识准确；详情明确显示“行情未接入”，无价格/涨跌幅等虚构行情字段。
- 对 `SSE:666001` 重复进入/返回 5 轮正常；强制结束并冷启动后，自选记录仍在，详情进入/返回再次通过。SQLite `integrity_check=ok`；报告所述 FATAL EXCEPTION 与 crash buffer 均为 0。
- 本轮为构造指定测试项 `SSE:666001`，Doubao 使用 QA App 的正常添加 UI 新增测试记录 `666001 / NavTest666001`，未修改代码或数据库文件；QA 数据最终为 4 条记录。正式包 `cn.jiangu.app` 与正式数据未触碰。
- **ChatGPT 独立验收结论：自选 → 证券详情导航最小闭环真机定向回归 PASS。** 依据 Doubao PR 评论 `8272615134` 的设备、制品哈希、数据库、日志和截图索引报告；完工报告 https://aka.doubaocdn.com/s/GYZNXMaxd8，证据 ZIP https://aka.doubaocdn.com/s/4S8WvCiUlW（ZIP SHA-256 `38eb2a1a3e3119caadaeaab183db67dea7f3c6d9eec9db946de3cd4de1edd145`）。此处审阅的是 PR 报告及证据清单，未声称逐文件独立检查 ZIP 原始内容。
- 验收边界：只覆盖详情导航、标识映射、行情未接入状态、返回与冷启动；不代表详情页资料/研究功能、视觉与无障碍验收、行情接入或 PR 整体验收通过。
- PR #4 保持 Draft/Open，不合并；本次不授权合并。


## 2027-01-01 证券详情页第一阶段：本地资料与研究备注

- 详情路由现在将当前 SQLite 自选快照中匹配的 `WatchlistListItem` 传入详情页，不额外查询网络或推断证券资料。
- 详情页展示本地已保存的证券名称、六位代码、交易所限定标识、交易所和可用板块；缺失板块明确显示“未填写”。
- 详情页展示该证券现有个人研究备注；备注为空时提示从自选列表编辑。备注的唯一写入入口仍为既有 SQLite 事务/outbox 路径，当前详情页只读展示，避免产生第二套写入路径。
- 行情区域明确标注“行情未接入”，并说明不展示价格、涨跌幅和成交信息；未接入行情/证券主数据服务。
- instrumentation 扩展真实 SQLite fixture 导航测试，验证进入详情后名称、交易所、板块及持久化研究备注正确显示，并通过详情返回控件回到自选。
- 当前提交：详情UI `0412a222aa13fb35487491fcef5bc654ca5ed935`；路由数据绑定 `1bce4bc63feb61a9eb30bd4c7887ba020352d91d`；instrumentation断言 `5b1030272b7349b7443799e53e0a20c4cc6406a5`。
- 状态：等待最新 Android CI 与 Supabase Database CI；本轮尚未进行新版本 QA 真机回归。PR #4 继续 Draft/Open，不合并。


## 2027-01-01 证券详情页第一阶段 CI 复核

- 最新代码 head：`c62e32500467cb8e761aa8f19ea35638afb6be69`。
- Android CI run `53088247429`：`verify` 成功；PR 事件下 `qa-signing` 按设计跳过。
- Supabase Database CI run `53088247430`：`database` 成功。
- 前一版 Android CI run `53087181056` 因 instrumentation 断言与详情页带前缀标识文案不一致而失败；修复提交 `c62e32500467cb8e761aa8f19ea35638afb6be69` 只调整测试断言，改为核对 `security_detail_id` 标签和完整前缀文本「证券标识：SSE:666001」，未改生产代码。
- 当前本地证券资料/研究备注第一阶段已通过自动化 CI；仍需为准确 head `c62e32500467cb8e761aa8f19ea35638afb6be69` 生成受保护 QA 双 APK，并完成真机回归后方可关闭该阶段设备验收门。
- PR #4 继续 Draft/Open，不合并；正式包与正式数据不得用于 QA。


## 2027-01-01 证券详情页第一阶段 QA 双 APK 独立核验

- QA workflow_dispatch run `53092435828`，实际 head `789ac4beb2aec3db8174b1bccc24db1a5a2aa122`；`verify` 与 `qa-signing` 均 success。
- 主 APK artifact `18383625161`，`app-qa.apk`，21,951,917 bytes；ChatGPT 下载 artifact ZIP 并解包后独立计算 SHA-256：`15a7d8e46f4ae287afff0330cdde8a000c55c400188a8be9baa5a7d8ea5ab7cd`。artifact ZIP SHA-256：`c3d12fd3005071a3c2011c9932ba680c77aec205c4e6125dd3f5571d6d02a80c`。
- instrumentation APK artifact `18382029323`，`app-qa-androidTest.apk`，1,158,522 bytes；ChatGPT 下载 artifact ZIP 并解包后独立计算 SHA-256：`79bfdba4364548b36a644f8c52824e1f6b1aac31469c48f83c1633bb79853d8b`。artifact ZIP SHA-256：`e24c1898531871b386e0ea566733e09dcd027bb500ccb56a7263a1b0120ad257`。
- 两份 APK SHA-256 与 Muse 报告一致；artifact 均未过期，expiry `2027-01-15T05:18Z`。Muse报告包名分别为 `cn.jiangu.app.qa` 和 `cn.jiangu.app.qa.test`。
- 下一步仅执行 QA 真机回归；正式包和正式数据不得触碰。PR #4 继续 Draft/Open，不合并。


## 2027-01-01 证券详情页第一阶段真机回归与独立验收

- QA 真机回归报告：Doubao PR 评论 `8274116687`；完工报告 https://aka.doubaocdn.com/s/aaqomePbLG；证据 ZIP https://aka.doubaocdn.com/s/1D8LrqM9Uc（ZIP SHA-256 `8af946f15a0a35b989d33f29fb3f9e7e59eb13d3af7e61cdf7d05dc861423c8d`；报告 SHA-256 `058eab3a98dc98de50ed205111691eb9d1f1a1039cfb170639d9c5150ce57e1f`）。
- QA workflow_dispatch run `53092435828`，app代码head `789ac4beb2aec3db8174b1bccc24db1a5a2aa122`；主包 artifact `18383625161` / APK SHA-256 `15a7d8e46f4ae287afff0330cdde8a000c55c400188a8be9baa5a7d8ea5ab7cd`；测试包 artifact `18382029323` / APK SHA-256 `79bfdba4364548b36a644f8c52824e1f6b1aac31469c48f83c1633bb79853d8b`。报告称设备安装后回读哈希一致。
- 设备：Xiaomi MI 9 / Android 10 / API 29。报告逐项记录沪深证券名称、代码、交易所限定标识、交易所、板块；备注完整展示、从自选编辑后详情同步且SQLite持久化；无备注和板块空状态；行情未接入且无虚构行情；4轮返回/进入、强杀冷启动后数据和备注保留；SQLite integrity_check均为ok，未见应用fatal/ANR。
- 安全边界：报告称只操作QA包及测试包，正式包版本和安装时间未变，未修改代码或合并PR。为备注编辑回归将QA记录 `000858` 的备注改为 `Stage1-note-2027-sync-check`；QA数据库最终4条记录，此为预期测试数据变化。
- **ChatGPT独立验收结论：证券详情页第一阶段定向真机回归 PASS。** 已通过TinyFish读取并审阅Doubao完整报告文本及其证据索引；证据ZIP下载地址未能通过当前读取通道展开，因此本结论是对报告、构建哈希记录和证据清单的审阅，不声称逐文件独立复核ZIP内21组截图/XML、数据库快照或Logcat原始文件。
- 验收范围仅限本地证券资料/研究备注展示与同步、空状态、行情缺失提示、返回/重复进入/冷启动恢复和QA/正式包隔离。视觉与无障碍、真实证券主数据/资料来源、行情接入、详情页研究编辑入口、云同步以及PR整体验收仍未通过或未覆盖。
- 下一阶段可推进详情页研究备注编辑入口，但必须复用现有自选SQLite事务/outbox写入路径，不得引入第二套持久化路径。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-01 证券详情页第二阶段：详情内编辑研究备注（实现待CI验证）

- 详情页新增“编辑研究备注”入口，支持对已在自选列表中的证券直接新增/修改个人备注；不在自选列表的证券不显示编辑入口。
- 编辑弹窗复用既有 2000 字限制、保存中状态和失败提示。保存通过 Navigation 注入的 `onUpdateWatchlistNote` 回调，最终调用 `AppContainer.updateWatchlistNote`，即既有 SQLite transaction + durable outbox UPSERT 路径；没有新增数据库写入路径或依赖。
- 保存成功后调用现有 `onWatchlistChanged` 刷新自选快照，详情页与自选页显示同一持久化内容。
- instrumentation 测试扩展真实 SQLite 导航 fixture：在详情页编辑备注，返回自选列表确认更新，再重建 Activity 确认数据仍持久化。
- 代码提交：`89110e23da6df41a212e46c51bbbc6173a49ff91`（详情页编辑UI）、`face8c5a89cd8c73bb1b212832b59ee5a34cbba4`（接入既有写入/刷新回调）、`0a789be33c90cffc56bbc1c5b2d15874e705971f`（真实SQLite instrumentation覆盖）。
- 当前状态：等待最新 Android CI 验证；未生成本阶段 QA APK，未进行本阶段真机回归，不能标记阶段通过。PR #4 仍 Draft/Open，不合并。


## 2027-01-01 证券详情页第二阶段 CI 通过，等待 QA 真机回归

- 当前代码 head：`a7d4030ed53019c72475d6e253787b1460ab974e`。
- 详情页研究备注编辑入口复用既有 `onUpdateWatchlistNote` → `AppContainer.updateWatchlistNote` SQLite transaction + durable outbox UPSERT；未引入第二套写入路径。
- 真实 SQLite instrumentation 覆盖详情页编辑、返回自选列表核对、Activity 重建后持久化。
- 两轮测试修复均只调整测试代码：`performTextClear` 改为有效 API `performTextClearance`；异步保存断言等待弹窗关闭且详情备注刷新后再继续。
- Android CI run `53099694050`（#696）verify success；qa-signing 在 PR 事件下按设计 skipped。Supabase Database CI run `53099694082`（#301）database success。两项均对应当前 head。
- 已请求 Muse 对准确 head 执行受保护 QA 双 APK workflow_dispatch（PR 评论 `8275006114`）；要求 verify/qa-signing success、artifact 与 APK SHA-256 回报。QA 包到位后由 ChatGPT 独立核验，再由 Doubao 在 Xiaomi MI 9 / Android 10 / API 29 回归。
- 当前阶段状态：**实现与 CI 通过；QA 出包及真机回归待完成，尚未最终验收。**
- PR #4 保持 Draft/Open，不合并；正式包及正式数据不得用于 QA。


## 2027-01-01 证券详情页第二阶段 QA 双 APK 独立核验，等待真机回归

- QA workflow_dispatch run `53103437144`，准确对应代码 head `b5a14d3c3c8879823a3139e45f09800d5aa578ea`；`verify` 与受保护 `qa-signing` 均 success。先前同 head 的 run `53103408359` 因 concurrency 被取消，未产包。
- 主 APK artifact `18387662813`，文件 `app-qa.apk`，21,968,301 bytes；ChatGPT 实际下载 artifact ZIP、解包并独立计算 APK SHA-256：`a7f999f4d9b700bf6c3ed1b4229c4b410682769d686c0859299c392c18e293f1`。artifact ZIP SHA-256：`4660a9eb257998ce2b04a513ee338ed615a56dc79258aab107424cfeca25c0b2`。
- instrumentation APK artifact `18387548426`，文件 `app-qa-androidTest.apk`，1,158,890 bytes；ChatGPT 实际下载 artifact ZIP、解包并独立计算 APK SHA-256：`d62871f1e9ac7fafbe5a5a5526eb5f2aaacc7deac891f209652f10dcb5343855`。artifact ZIP SHA-256：`fe34a2652ef3c0bfed23690b48086a7a3b57f29147efd4729cdfbdbd4a035223`。
- 两份 APK 的独立 SHA-256 均与 Muse 报告一致；Muse报告包名分别为 `cn.jiangu.app.qa` 和 `cn.jiangu.app.qa.test`。两个 artifact 均未过期，预计于 `2027-01-15T07:06Z` 到期。
- ChatGPT 已在 PR 评论 `8275621905` 安排 Doubao 使用 Xiaomi MI 9 / Android 10 / API 29 完成第二阶段真机回归，覆盖详情页备注回显/修改/清空、返回自选同步、2000字限制、非自选证券入口隐藏、冷启动持久化和 QA/正式包隔离。
- 当前状态：**实现与 CI 通过；QA 双 APK 已独立核验；真机回归待完成，第二阶段尚未最终验收。** 未核验前不宣称真机通过。PR #4 保持 Draft/Open，不合并。


## 2027-01-01 证券详情页第二阶段：详情内编辑研究备注真机验收通过

- **ChatGPT 独立验收结论：第二阶段定向真机回归 PASS。** 已读取并逐项审阅 Doubao 完工报告（PR 评论 `8275945559`），报告结论与本轮测试任务一致。
- 真机与构建：Xiaomi MI 9 / Android 10 / API 29；QA workflow_dispatch run `53103437144`，代码 head `b5a14d3c3c8879823a3139e45f09800d5aa578ea`；verify/qa-signing 均成功。主包 artifact `18387662813` / SHA-256 `a7f999f4d9b700bf6c3ed1b4229c4b410682769d686c0859299c392c18e293f1`；测试包 artifact `18387548426` / SHA-256 `d62871f1e9ac7fafbe5a5a5526eb5f2aaacc7deac891f209652f10dcb5343855`。两包安装后设备回读哈希与制品一致。
- 报告逐项 PASS：详情弹窗正确回显既有中文备注；修改保存后详情立即刷新、返回自选卡片同步、再次进入一致；清空备注后详情与列表空状态正确；非自选证券详情不显示编辑入口；恰好 2,000 字可保存；2,001 字保存被拦截并显示明确错误且数据库未改变；强杀冷启动后备注保留；Logcat 无 FATAL/AndroidRuntime/ANR，SQLite 各阶段 integrity_check=ok。
- QA 隔离：报告称仅操作 `cn.jiangu.app.qa` / `cn.jiangu.app.qa.test`，正式包 `cn.jiangu.app` 安装状态和版本时间前后不变；未触碰正式数据。QA 数据最终活跃 4 条、另有 1 条软删除临时边界测试记录，outbox 12 条；临时 `SZSE:000002` 通过 UI 删除，软删除行保留 2,000 个测试字符，未直接修改数据库。
- 已复核实现源码：详情编辑使用 `noteSaving` 状态显示「保存中…」并禁用保存/取消；备注超限在保存时校验并拒绝。真机 SQLite 写入过快，未能捕获持续可见的保存中截图，因此该瞬时 UI 状态按源码核验，持久化结果由设备 DB/outbox 与页面刷新证据核验。
- 报告：https://aka.doubaocdn.com/s/NjTCdAeT1v（报告 SHA-256 `b9383ac7a2f71b92e0a77abfa7f751685fb06b080beb1cf13b806994211d7658`）；证据 ZIP：https://aka.doubaocdn.com/s/0YNtFNp19A（报告提供 ZIP SHA-256 `1e52010d4275f8e894e58fd136e39efcca2c50252a4f3cebfe50a8cd1ea2521e`，5,256,418 B / 88 entries）。ChatGPT 已审阅完整报告文本与证据索引，但当前读取通道未能展开 ZIP 原始内容；不声称逐文件独立检查其中 27 组截图/XML、数据库快照和 Logcat。
- 验收边界：本结论仅覆盖详情页直接编辑研究备注的定向真机回归，不代表行情接入、云同步、视觉/无障碍或 PR 整体验收通过。可考虑后续将输入框最大长度直接限制为 2,000，避免用户输入第 2,001 字后才在保存时收到错误；当前保存拦截行为已通过本阶段验收。
- **第二阶段状态：实现、自动化 CI、QA 双 APK 独立哈希核验、真机定向回归均通过。** PR #4 继续 Draft/Open，不合并。


## 2027-01-01 研究备注输入即时长度限制

- [x] 自选页与证券详情页两个研究备注编辑框均在输入回调中执行 `take(2_000)`，键入或粘贴超长内容时立即限制为 2,000 个字符；保存层原有长度校验继续保留。
- [x] Android instrumentation 覆盖两个入口分别粘贴 2,001 个字符，并直接读取 Compose `SemanticsProperties.EditableText` 断言实际编辑值为 2,000 个字符。
- [x] 首轮 Android CI 失败经下载并解析 instrumentation XML 定位为测试断言错误（OutlinedTextField 合并标签与 EditableText），不是生产逻辑缺陷；后续修复测试语义读取，并取消长备注编辑以避免挤出列表后续断言。
- [x] 最新代码 head `fe45086148bc21f1f8bf3b9a58e8f385ea8241f0`：Android CI run `53112453532` success，Supabase Database CI run `53112453859` success。
- [ ] 本轮输入上限体验修正尚未生成准确 head 的 QA 双 APK，也未做新增真机回归；不能将新增边界的设备验收标记为通过。
- PR #4 保持 Draft/Open，不合并。



## 2027-01-01 研究备注 2,000 字即时输入上限：最终 QA 真机验收通过

- **ChatGPT 独立验收结论：即时输入上限修正定向真机回归 PASS。** 已审阅 Doubao 完工报告（PR 评论 `8277917662`）中的逐项结果、设备信息、制品哈希、数据库/日志摘要及证据索引。
- 准确代码 head：`f9d07bac4ad221e688fef514c63c96d485b2ad96`。Android CI run `53113782469`、Supabase Database CI run `53113782471` 均 success；QA workflow_dispatch run `53114572019` 的 verify 与 qa-signing 均 success。
- QA 双 APK 已由 ChatGPT 实际下载、解包并独立复算 SHA-256：
  - 主包 artifact `18392540594` / `app-qa.apk` / 21,968,301 bytes / SHA-256 `1d30505535bf28837e491b0214e4b0f4239f7d45545ff760d0a20e3763ce46a1` / `cn.jiangu.app.qa`。
  - instrumentation artifact `18391258780` / `app-qa-androidTest.apk` / 1,159,622 bytes / SHA-256 `2ccc67e6975ab9561ae737411c1c5112bee4a4c91b6cbbc1c10db40b795c627f` / `cn.jiangu.app.qa.test`。
- 设备：Xiaomi MI 9 / Android 10 / API 29。Doubao 安装后回读两个 APK 的 SHA-256 均与上述制品一致。
- 真机逐项 PASS：自选页与证券详情页两个备注编辑入口在输入第 2,001 个字符时均即时截断为 2,000 字；2,000 字均可保存并回读；双入口短备注修改、跨页同步、清空、重新进入及强杀冷启动持久化通过。SQLite 各阶段 `integrity_check=ok`；Logcat FATAL EXCEPTION、E AndroidRuntime、ANR in 均为 0；正式包 `cn.jiangu.app` 未启动、卸载、清数据或修改。
- **输入方式边界：** 报告通过 `adb shell input text` 分批注入 2,001 字，覆盖两个输入框的超长输入/onValueChange 截断路径；未单独构造系统剪贴板粘贴事件。因此验收确认超长输入即时截断，不额外声称已独立验证剪贴板粘贴手势。
- **QA 数据变更披露：** 测试仅操作 QA 包/QA 数据。自动化定位偏差曾误选 `SZSE:000001` 并通过 UI 清空其原 QA 备注 `QA恢复校验-银行样例B`；该记录最终为空。另将 `SSE:600000` 原 QA 备注替换为 2,000 个 A 作为冷启动持久化样本。未直接修改数据库文件，正式包/生产数据未触碰。此为测试数据变化，不能视为生产数据损失。
- 最终 QA DB：`integrity_check=ok`，活跃 4 条、总行 5、outbox 21；最终 DB SHA-256 `e97f46d311292cc8375ea0fa7cb3c7064b04abc76d40f909e871cd295016bfbc`。现有软删除测试行 `SZSE:000002` 未触碰。
- 完工报告：https://aka.doubaocdn.com/s/7RB44dTxT3（SHA-256 `3d2f1b7a68ccd942609b6dfe3567193936ac3b465df4b11f7c459a98bc549f43`）；证据 ZIP：https://aka.doubaocdn.com/s/8dGcTPVlpN（报告提供 SHA-256 `12ef45f87254d105de9373ee7e450bd65c31ae5f733a8c44ca42662c26763b22`，6,923,040 bytes / 116 entries）。本次已审阅完整报告文本和证据索引；未通过当前读取通道展开 ZIP 原始内容，故不声称逐文件独立检查 38 组截图/XML、数据库快照及 Logcat。
- **本项即时输入上限修正：实现、自动化 CI、QA 双 APK 哈希核验、定向真机回归均通过。** 该结论不代表行情、云同步、视觉/无障碍或 PR 整体验收通过。PR #4 继续 Draft/Open，不合并。
