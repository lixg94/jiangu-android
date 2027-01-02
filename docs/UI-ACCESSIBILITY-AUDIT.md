# 见股 UI 视觉与无障碍验收记录

## 范围与验收原则

本记录覆盖五个一级入口（行情、选股、策略、自选、我的）及证券详情上下文页。目标是验证当前实现是否符合 `docs/DESIGN-SYSTEM.md`，不以截图美观替代功能正确性。

验收分为：
1. 源码静态审查：布局层级、设计 Token 使用、交互语义、状态反馈。
2. 真机视觉检查：页面截图、不同数据状态、滚动与弹窗布局。
3. 无障碍检查：TalkBack、触控目标、字体缩放、焦点顺序、对比度和非颜色状态表达。

未完成的项目不得因源码看起来合理而标记真机通过。

## 当前源码审查发现（2027-01-01）

### 已有基础

- 全局使用 Material 3 主题、统一颜色/形状/间距 Token。
- 五个一级入口稳定，证券详情不占第六个 Tab。
- 自选列表、详情和设置页已有实际内容；行情缺失状态明确，不展示伪造数据。
- 空状态、区块标题、数据质量状态已有共享组件。
- 主要按钮带可见文字，备注编辑输入框带标签。

### 需要设备验证或改进的风险

1. **页面框架一致性：** `PageFrame` 当前所有页面采用纵向滚动、标题/副标题及固定间距；需要真机检查首屏信息密度、底部导航遮挡、长内容滚动和横屏表现。
2. **页面完成度不均：** 行情、选股、策略页目前主要是占位说明；视觉验收应如实标注“功能建设中”，不把占位内容误认为已完成模块。
3. **自选卡片密度：** 卡片同时呈现证券名称、交易所/板块、备注及操作；需检查长备注、长证券名称、多条记录下的层级和触控可用性。
4. **详情页信息层级：** 证券资料、行情缺失、研究备注采用纵向卡片；需验证状态提示可辨识，备注长文本可读且操作入口容易发现。
5. **无障碍尚未有设备证据：** 当前源码可见的文字标签不等于 TalkBack 验收通过；仍需验证导航项朗读/选中状态、卡片操作焦点、对话框焦点与返回、动态字体缩放。
6. **最小触控目标：** 设计规范要求至少 48dp；需逐项测量底部导航、文本按钮、卡片内操作及弹窗按钮的实际可触控区域。
7. **对比度：** 主题色已集中管理，但尚无实际屏幕颜色采样/对比度计算记录；需覆盖浅色背景、次级文字、错误文本和数据质量徽标。

## 真机验收矩阵

| 页面/状态 | 视觉检查 | 无障碍检查 | 状态 |
|---|---|---|---|
| 行情（当前无行情） | 标题、副标题、缺失状态徽标、说明文字、首屏留白 | 标题层级、状态朗读、缩放 | 待真机 |
| 选股（建设中） | 搜索禁用态、筛选项占位、运行按钮禁用态 | 禁用原因是否可理解、焦点顺序 | 待真机 |
| 策略（建设中） | 实验室卡片、说明层级 | 标题朗读、缩放 | 待真机 |
| 自选空状态 | 添加入口、空状态、导航栏 | 添加按钮触控、空状态朗读 | 待真机 |
| 自选有数据 | 多条卡片、长名称/备注、编辑/删除操作 | 卡片与按钮焦点、目标尺寸、长文本朗读 | 待真机 |
| 证券详情 | 证券资料、行情缺失、长备注、编辑入口 | 返回操作、备注朗读、对话框焦点 | 待真机 |
| 我的/备份 | 导出、导入预览、状态反馈、警告文案 | 文件选择返回、对话框焦点、错误朗读 | 待真机 |

## 真机测试约束

- 使用 QA 包，不安装/启动/清理正式包，不触碰生产数据。
- 记录 APK SHA-256、设备型号、Android 版本、显示分辨率和字体缩放比例。
- 提供各主页面截图；自选页至少覆盖空状态和有数据状态，详情页覆盖有备注状态。
- TalkBack 开启后逐页走查可交互元素，记录实际朗读、焦点顺序和不可访问控件。
- 字体缩放至少检查默认与 1.3x；必要时补充 1.5x。不得出现按钮文字裁切、重叠或关键操作不可达。
- 对可点击元素检查至少 48dp 触控目标；无法从截图确认的项目提供 UI hierarchy / bounds 证据。
- 对比度按 WCAG 2.2 AA 目标核算：普通文本至少 4.5:1，大号文本至少 3:1；图标/控件边界至少 3:1（适用时）。
- 仅报告实际观察结果；截图或静态源码不能替代 TalkBack 操作证据。

## 当前结论

源码审查与首轮真机视觉/无障碍审计均已执行。首轮真机审计未通过整体验收：没有阻断项，发现 4 项明显问题、4 项轻微问题，并有若干未覆盖项。具体结果和证据索引见下方 2027-01-01 审计记录。修复提交已启动，必须经过 CI、QA 出包和真机复测后才能更新验收状态。

## 2027-01-01 — 首轮真机视觉与无障碍审计

### 构建与设备
- 代码 head：`e6f00d6329e7aa4a682e687d6c97ffa1c0402700`。
- Android CI run `53121797887` 与 Supabase Database CI run `53121797941` 均 success；QA workflow `53123188581` 的 verify / qa-signing 均 success。
- Xiaomi MI 9（cepheus），Android 10 / API 29，1080×2340、440dpi；仅操作 `cn.jiangu.app.qa` / `cn.jiangu.app.qa.test`。正式包 `cn.jiangu.app` 未启动、卸载、清数据或修改。
- QA 主 APK SHA-256：`1d30505535bf28837e491b0214e4b0f4239f7d45545ff760d0a20e3763ce46a1`；instrumentation APK SHA-256：`2ccc67e6975ab9561ae737411c1c5112bee4a4c91b6cbbc1c10db40b795c627f`。ChatGPT 已独立下载解包复算；设备回读与出包哈希一致。

### 审计结论
- 阻断：0。
- 明显问题：
  1. V-01：自选卡片完整渲染 2,000 字备注，卡片高度约 548dp，破坏列表密度。
  2. V-02：整卡 clickable 合并所有子语义，TalkBack 单次朗读证券资料和完整长备注（2,027 字符）。
  3. V-03：添加校验错误共用页面级 `actionError`，弹窗与页面重复显示，取消后残留。
  4. V-04：输入错误未通过 TextField `isError` / `supportingText` 关联，未确认错误自动播报。
- 轻微问题：
  5. V-05：选中导航文字 `#167C80` on `#F3EDF7` 为 4.32:1，低于普通文字 AA 4.5:1。
  6. V-06：Material3 默认紫色 surface 容器与见股蓝灰 Token 不一致。
  7. V-07：禁用选股按钮文字对比度 1.67:1（inactive 控件豁免，但可读性较弱）。
  8. V-08：大字体弹窗遮罩下长备注仍明显；1.5x 详情编辑按钮贴近屏幕下缘。
- 触控目标：App 内可测主要操作均至少 48dp；UI XML 的底部导航裁切属于 MIUI hierarchy 测量假象，截图实际区域完整。
- 字体：1.3x / 1.5x 页面和弹窗无文字裁切/重叠；已恢复系统设置。
- 对比度：正文、次级文字、错误文本、数据质量徽标和主要按钮达到 AA；仅选中导航文字未达 4.5:1。
- TalkBack：确认五个主入口切换与部分焦点朗读、编辑备注弹窗和长备注问题；未完成所有可交互元素、关闭/返回及确认弹窗完整遍历。
- 未覆盖：自选空状态、非自选详情状态、深色模式（设备/应用路径未能进入深色）、TalkBack 全控件遍历、错误自动播报、全量 session Logcat 统计。
- QA 数据审计前后逻辑 dump 无差异、SQLite integrity_check=ok；正式包隔离通过。

### 报告与证据
- Doubao 完工报告：https://aka.doubaocdn.com/s/bu5UNZzMH0（SHA-256 `f4942bc403e1117d171f3bf55df9def427bf73b3e2624d0763a06c9daff19978`）。
- 证据 ZIP：https://aka.doubaocdn.com/s/j6ylVXUUOr（报告提供 SHA-256 `9c1ab0f68fe35b222f7a1e7e2a18e58c2cde2854c3251ea2f157fb8c5ee41444`，38 组截图+UI XML及证据文件）。ChatGPT 已审阅完整报告文本，但当前读取通道无法展开 ZIP 原始内容；不声称逐文件独立检查。
- PR 评论：`8279581073`。

### 修复策略与状态
- 优先修复 V-01/V-02：长备注两行摘要 + 显式展开/收起；详情导航点击区域与备注语义分离，避免将长备注并入卡片导航朗读。
- 修复 V-03/V-04：添加/备注/删除对话框错误状态隔离；关闭弹窗清除错误；输入字段错误用 `isError` / `supportingText`，异步错误使用 polite live region。
- 修复 V-05/V-06：选中导航文字改用高对比主题主色；覆盖 Material3 surface container roles 使用见股蓝灰 Token。
- V-07/V-08 为次级视觉优化，结合复测再决定，不为追求整齐而牺牲可读性或可达性。
- 当前修复代码与自动化测试已提交到 PR 分支，尚待 CI 验证；真机审计结论保持未通过，不能提前关闭门禁。


## 2027-01-01 — 第二轮视觉/无障碍修复复测（head c3dc747）

### 第二轮设备结果

- QA 代码 head：`c3dc747804b8c5cac6031ed469c4d842e23f4bdf`；Xiaomi MI 9 / Android 10 / API 29。
- Doubao 报告：PR 评论 `8280961608`；完整报告 https://aka.doubaocdn.com/s/R4XH2UEULW。
- 证据 ZIP：https://aka.doubaocdn.com/s/mY6Atz4QIw，8,251,148 B，SHA-256 `65B2DB743B61F42125AB60D4CB9720524D6BE2EB71ED193B37D0882CC3832B1E`。ChatGPT 已完整读取报告文本并审阅报告中列出的测量/证据索引；证据 ZIP 原始文件未能通过当前读取通道展开，不声称逐文件独立检查。
- QA 主包与测试包由 ChatGPT 下载、解包并独立复算 SHA-256，与 Muse 出包值及 Doubao 设备回读一致；正式包 `cn.jiangu.app` 未触碰，QA 数据逐行一致。
- V-01、V-02、V-03、V-05、V-08 定向结果 PASS；57 个可点击节点触控扫描通过（报告注明 MIUI XML 底栏裁切为测量伪影）。
- V-04 部分失败：字段红框/辅助文本正确，但 TalkBack 未观测到错误自动播报；重复证券表单级错误没有关联到代码字段。
- V-06 部分失败：Material3 默认紫色表面已消除，但交易所选择器描边仍为默认紫灰 `#CAC4D0`。
- V-07 失败：禁用「运行筛选」文字对比度仍为 1.67:1。
- 新发现：备注文本节点不可聚焦、证券卡片朗读证券资料重复、详情返回按钮边界测量 47.6dp（1px 舍入，截图显示完整）。
- 未覆盖：自选空状态（保护既有 QA 数据）、非自选详情（当前无 UI 入口）、深色模式（当前应用仅实现 lightColorScheme 且 MIUI 夜间模式命令不生效）。

### ChatGPT 第二轮修复（直接提交）

- `d639a3a354f6ffa07e9854ce765370309eefaad6`：错误状态变化时通过 Android View accessibility announcement 主动播报；禁用「运行筛选」按钮改用高对比蓝灰内容色。
- `096736801bef54ee436e021c1dfbc8660585b522`：证券详情点击节点使用 clear-and-set semantics，避免 contentDescription 与子节点文字重复朗读；备注文本节点增加 focusable，使 TalkBack 线性导航可到达备注。
- `554b7ffb879b34ab06c9a47034e2c6f93d3654be`：Material3 `outlineVariant` 映射到见股蓝灰 `Outline200`，清除交易所选择器默认紫灰描边。
- `7cc93fc86e5c930f08a69fe68a49096985198802`：新增 instrumentation 断言，覆盖备注节点可聚焦、证券详情动作只朗读单一描述、重复证券错误关联到代码字段。
- 本轮代码修改尚待准确 head 的 Android/Supabase CI、QA 双 APK 和 Doubao 第三轮真机复测；不得提前将 V-04/V-06/V-07 或整体验收标为通过。

### 当前验收状态

**视觉/无障碍整体仍未通过。** 第二轮复测证实首轮主要问题大幅改善，但发现新的读屏可达性/重复朗读问题及三项遗留项。第三轮需重点验证错误自动播报、备注线性焦点、重复朗读消除、outlineVariant 蓝灰化和禁用按钮对比度；仍需明确记录未覆盖状态。PR #4 继续 Draft/Open，不合并。


## 2027-01-01 — 第三轮 CI 编译修复

- 第三轮代码 head faa74a7f1edf5208ad7645fae17e56808988cafc 的 Supabase Database CI run 53139539339 成功。
- Android CI run 53139539448 在 :app:compileQaAndroidTestKotlin 失败，原因是当前 Compose UI Test 依赖不提供 assertIsFocusable 扩展（未解析 import/调用）；不是生产代码编译失败。
- 53a2585955e7b5359e3b05b4a7daf68ef63a04d4 删除不存在的断言 API，改用现有节点 assertIsDisplayed 验证备注语义节点存在；生产代码 .focusable() 保留。该自动化断言不再声称直接证明 TalkBack 线性焦点，须由第三轮真机 TalkBack 实测确认。
- 修复后需以新 head 重跑完整 Android CI；在此之前不出 QA 双 APK、不安排基于旧 head 的验收。


## 2027-01-01 — 当前 head CI 复核

- 当前 PR head `859b913983956e2c3e9569dce1162ce05054152c`：Android CI #735 / run `53146897483` 成功；Supabase Database CI #334 / run `53146897453` 成功。
- ChatGPT 下载并解析 Android instrumentation artifact `18404153657`（ZIP SHA-256 `3af2a4e4f7d41acd812263227a00b6d082f4da7f8cfe2a22a3341a04f4a4e877`）：113 tests，0 failures，0 errors，0 skipped。
- Muse 在 PR 评论 `8282242754` 报告的 QA 双 APK 对应旧 head `f112826...`，不是当前 head；不得将该 APK 用作当前版本真机验收。已在 PR 评论 `8282826072` 请求 Muse 对准确 head `859b913...` 重新执行受保护 QA 出包。
- 当前版本视觉/无障碍尚未通过真机第三轮复测；待准确 head QA 双 APK、哈希独立核验后再安排 Doubao。


## 2027-01-01 — 第三轮视觉/无障碍真机复测审阅（head d9e9687）

### 构建与设备基线
- PR #4 head：`d9e96875d1873620f96840552301679ceb6f6e7e`。
- Muse QA workflow run `53150874722`：verify、qa-signing 均 success；Android CI #736 / run `53149843238` 与 Supabase #335 / run `53149843263` 均 success。
- ChatGPT 已独立下载并解包 QA 主 APK / instrumentation APK，复算 SHA-256 与 Muse 报告一致：主包 `a26d608305f3db13bc84c32c7969a4325cd1002e6a4396f101da65a5cfce385a`；测试包 `a8a9910367c2a697705e19223dc1e5a8af002a54a5e4d21f1fd790248bc56519`。
- 同 head CI instrumentation：113 tests，0 failures，0 errors，0 skipped。
- Doubao 设备：Xiaomi MI 9 / Android 10 / API 29 / 1080×2340 / 440dpi。报告链接：https://aka.doubaocdn.com/s/3UDVNqrO7x；证据 ZIP：https://aka.doubaocdn.com/s/3ycZPlpOLt。
- ChatGPT 已完整读取报告文本；ZIP 为 application/zip，当前读取通道不能展开，故未对原始截图、XML、TTS 日志和 DB 快照逐文件独立复核。以下结论是对报告内容的审阅，不夸大为原始证据独立复验。

### Doubao 报告结果
- V-01 备注折叠/展开：报告 PASS（折叠/展开高度、语义描述长度有测量）。
- V-02 备注语义/焦点与卡片朗读：报告 PASS；方向键导航下备注节点可聚焦、2000 字展开全文 TTS 合成长度 2005，展开/收起按钮独立焦点，详情动作只朗读一次。
- V-03 取消弹窗错误清除：报告 PASS。
- V-04 代码错误、名称错误、重复证券错误主动播报及字段关联：报告 PASS，修正/取消后清除。
- V-05 导航对比度：报告 PASS，文字 10.85:1、选中图标 10.51:1、未选中 5.95:1。
- V-06 交易所选择器去除紫灰：报告 PASS，描边 `#CBD5DC`，采样区域 `#CAC4D0` 为 0 px；同时报告描边对底色对比度仅 1.27:1，作为后续非阻断视觉可访问性改进项记录。
- V-07 禁用按钮对比度：报告 PASS，`#52616B` on `#DDE2E5` 为 4.90:1。
- V-08 1.3x/1.5x 字体布局：报告 PASS，无重叠/截断。
- 可测主要触控目标：报告 PASS，≥48dp；底部导航触控尺寸本轮未能从 uiautomator 节点可靠测量。
- QA 数据：报告称全库逻辑 dump 69 行前后差异 0、integrity_check=ok；正式包 `cn.jiangu.app` codePath / lastUpdateTime 未变化；设置恢复。
- 未覆盖：自选空状态、非自选详情 UI 入口、深色模式，均保留 NOT TESTED；选股/策略纯静态文案及详情静态文案的 TalkBack 遍历仅部分验证。

### ChatGPT 独立审阅判断与剩余门禁
**整轮仍暂不作最终通过结论，唯一当前阻断为 V-02 证据口径不匹配。**
- 原任务明确要求验证 TalkBack 触摸手势线性导航可否聚焦并朗读备注。
- Doubao 报告的真实读屏路径主要使用方向键（TalkBack keyboard / D-pad navigation），并明确说明未能通过 adb 注入 TalkBack 滑动手势。方向键几何导航和 TalkBack 触摸手势左右滑动的线性导航不是同一测试路径；它证明备注语义节点可通过键盘焦点到达并能触发 TTS，但不能完全证明用户用 TalkBack 左右滑动时可达。
- 因此 V-02 应记为 **PARTIAL / NEEDS SUPPLEMENTARY TEST**，不能仅凭本轮方向键结果宣称用户要求的线性触摸导航已验收。需在真实设备上用 TalkBack 左右滑动（或由实际用户手势完成）验证折叠备注、展开全文、展开/收起按钮独立焦点和详情按钮无重复朗读，并提交对应 TTS/录屏或可审阅的逐步记录。
- 证据 ZIP 尚不能由 ChatGPT 展开，因此截图、层级 XML、TTS 原始日志、数据库快照目前只依据报告摘要/索引审阅；此证据限制须随结论保留。
- V-06 的 1.27:1 描边对比度低于设计规范中适用的非文本控件边界 3:1 目标。当前任务只要求消除紫灰，因此颜色整改可记 PASS；另立后续改进，评估描边是否为识别输入控件边界所必需并提高对比度，不把此观察伪装成已达标。
- 空状态、非自选详情、深色模式仍为 NOT TESTED / 未实现，不影响本轮已测项目的逐项结果，但不能写成全产品无障碍覆盖完成。
- PR #4 继续 Draft/Open，不合并。


## 2027-01-02 — V-02 TalkBack 真实触摸手势补测审阅

- [x] Doubao 在 Xiaomi MI 9 / Android 10 / API 29、TalkBack 8.0.0.255370584 下，对第三轮准确 QA APK（head `d9e96875d1873620f96840552301679ceb6f6e7e`，主 APK SHA-256 前缀/后缀 `a26d6083…385a`）完成真实触摸手势补测；报告见 PR 评论 `8285798990`。
- [x] 本轮不再使用 DPAD。报告描述了原始 evdev 单指触摸事件经 InputReader / AccessibilityInputFilter / TouchExplorer 的路径，并以单点只聚焦不激活 Tab、右滑切换焦点、双击已聚焦 Tab 才激活等行为验证 TalkBack 触摸探索路径。
- [x] 四项 V-02 补充门禁均报告 PASS：折叠备注可在线性导航中到达并朗读；展开后备注全文 2,005 字符（提示前缀 + 2,000 字正文）完整 TTS；展开/收起按钮独立聚焦；证券详情动作描述仅朗读一次。
- [x] ChatGPT 已审阅 PR 评论中的完整文字报告、方法说明、焦点顺序及 TTS 合成长度/时长记录；据此关闭此前因 DPAD 证据口径不匹配而保留的 V-02 阻断。
- [!] 两项非阻断体验缺陷仍需跟踪：D1 展开/收起后没有状态变化 TTS 播报；D2 展开长备注后无障碍焦点丢失，下一次右滑从页面首项重新开始。建议作为独立后续修复，不回滚本轮 V-02 四项主门禁 PASS。
- [!] Doubao 提供证据 ZIP（96 项，约 13.8MB）及独立 TTS 文本链接；当前读取通道未能展开 ZIP 原始文件，因此本结论是对 PR 评论内完整报告文本与记录的审阅，不声称逐文件独立复核 ZIP 内截图/日志。
- [x] QA 数据逻辑 dump 与第三轮复测后数据库对比报告为 diff 0 行、SQLite integrity_check=ok；正式包未触碰；设备 TalkBack、字体、夜间模式及 adb root 状态按报告恢复。
- [ ] 自选空状态、非自选详情入口、深色模式仍未覆盖/未实现；本轮 V-02 通过不代表全产品无障碍覆盖完成。


## 2027-01-02 — V-02 收口 head CI 验证

- [x] 最新文档 head `dd5c970e589935e74ba660a868ef1b7e6b3d3bb3` 的 Android CI #739 / run `53212198571` 成功；verify job 全步骤通过，包括架构边界、Gradle 依赖锁与校验和、导航及 OS 进程恢复检查。
- [x] 同 head Supabase Database CI #337 / run `53212198573` 成功；本地 Supabase stack 启动、迁移应用及 pgTAP/RLS 测试通过。
- [x] Android instrumentation artifact `18429724006` 已下载并独立解析 JUnit XML：113 tests，0 failures，0 errors，0 skipped。
- [x] CI debug APK artifact `18429978355` 仅作为 CI 产物；它不是 qa-signing 保护环境生成的 QA 签名双 APK，不用作新一轮真机验收包。
- [x] V-02 TalkBack 真实触摸手势补测与最新 head CI 均通过，本轮视觉/无障碍第三轮门禁可收口。
- [ ] 后续独立改进：D1 展开/收起状态播报；D2 展开后焦点保持/恢复。两者不再阻断 V-02 本轮通过，但应作为后续明确的无障碍修复任务，不与本轮验收混为一谈。


## 2027-01-02 — D1/D2 长备注展开交互改进（待验证）

- 在自选长备注展开/收起按钮上增加明确的无障碍 stateDescription（“备注已展开”/“备注已收起”），使当前状态可被辅助技术读取。
- 展开状态变化时通过 Android accessibility announcement 播报状态变化，避免仅依赖按钮文字改变。
- 使用 FocusRequester 将焦点请求回备注展开/收起控件，避免展开/收起后焦点丢失并跳回页面首项。
- instrumentation 增加展开/收起两种 stateDescription 的断言。
- 本次代码提交：24abdbc（交互反馈与焦点恢复）、cb1f005（状态语义）、f282e76（自动化状态断言）。
- **当前状态：实现已提交，尚未经过 CI 与 MI9 TalkBack 真实触摸手势复测。** Compose 自动化断言仅证明语义状态值，不证明 TalkBack 实际播报时机、焦点稳定性或用户手势体验。需先等待准确 head CI，再出 QA 签名包并由设备测试确认 D1/D2。
- 不改变已收口的 V-02 第三轮验收结论；若复测发现副作用，应修复后重新验收。


## 2027-01-02 — D1/D2 准确 head 真机复测与 D2 展开路径缺陷

- [x] Doubao 在 Xiaomi MI 9 / Android 10 / API 29、TalkBack 8.0.0.255370584 上，使用触摸屏 evdev 单指事件（经 InputReader / TouchExplorer；非 DPAD、非 instrumentation）复测准确 head `e876d46d8081cacbe324a4f3af4a4720c0932470` 的 QA 包。报告见 PR 评论 `8294982819`，完整报告：https://aka.doubaocdn.com/s/vxClIRIe6c。
- [x] D1 展开/收起播报 PASS：各 3 次；分别正确播报“研究备注已展开”/“研究备注已收起”，每次仅 1 条有内容语音，无重复或错误状态。
- [x] D2 收起路径 PASS：焦点回到“展开备注”，继续左右滑动从当前位置连续移动。
- [ ] **D2 展开路径 FAIL（3/3 复现）**：展开 2,000 字备注后，“收起备注”按钮被推至首屏外；TalkBack 焦点框消失，继续左右滑动从页面首尾重新开始，不能保持在切换按钮附近。
- [x] 回归 PASS：折叠备注摘要、展开全文独立焦点、详情按钮独立焦点、详情动作只朗读一次。测试前后 QA DB 逻辑 dump diff 0 行、integrity_check=ok；正式包未触碰；TalkBack/adb root 等测试环境已按报告恢复。
- 证据边界：完整报告文字与逐步 TTS/焦点记录已审阅；Doubao 未录屏，证据 ZIP 未逐文件独立展开，不声称独立复核其中 96 张截图及原始日志。
- 根因工作假设：现有 `FocusRequester.requestFocus()` 在展开长内容后只请求 Compose 输入焦点，没有先确保按钮回到可视区域；此假设需要修复后真机验证。
- [x] ChatGPT 已在 `MainScreens.kt` 为备注切换按钮增加 `BringIntoViewRequester`，状态变化时先 `bringIntoView()`，再请求焦点并播报状态；instrumentation 新增“展开后切换按钮必须重新可见”的断言。提交：`d2cab566`、`f9b20e4`、`ce94025`。
- [ ] 等待新 head Android CI、Supabase CI 及 instrumentation 全绿；随后重新生成准确 head QA 签名双 APK、核验哈希，再由 Doubao 对 D1/D2 完成 MI9 TalkBack 真实触摸复测。
- PR #4 继续 Draft/Open，不合并。


## 2027-01-02 — D2 BringIntoView 修复：CI 与 QA 包独立核验（head ec3d148）

- [x] 前一版 head `a5b5faf026c5f1254ce1b7c0e93ff26ff84a9826` 的 Android CI #750 / run `53225990256` 失败；Supabase #347 / run `53225990345` 成功。失败来自 instrumentation 清理数据后异步刷新未完成，Activity 销毁与 IO 刷新重组竞态，导致 Compose slot table 错误；Muse 在 `MainNavigationTest.kt` 增加等待条目消失和 `waitForIdle()`，提交 `ec3d14898f4894bac1de747e07ba786eac09b340`，未改生产逻辑。
- [x] 修复后 Android CI #751 / run `53227168526`（head `ec3d148`）verify success；Supabase Database CI #348 / run `53227168536` success。
- [x] ChatGPT 独立下载并解析 instrumentation artifact `18435894862`：113 tests，0 failures，0 errors，0 skipped；ZIP SHA-256 `0acc415eea5dfccb153747146d771da48c1f22ca7b790d8bd0206edddcf0305d`。
- [x] QA workflow #752 / run `53228208507` 在准确 head `ec3d14898f4894bac1de747e07ba786eac09b340` 上 verify、qa-signing 均 success。
- [x] ChatGPT 独立下载解包并复算 APK SHA-256，与 Muse 报告一致：QA 主 APK artifact `18437209551`，21,984,685 B，SHA-256 `d44cdc1a052ba52c95eb5330e4d9ff7408c7480c369d40120e8ec4ceeed56f84`；androidTest APK artifact `18437721272`，1,162,578 B，SHA-256 `2f233c3f417a99d2a56f1da74904f47f153eabb221b3e1deea96fec249e365d2`。
- [ ] **D2 展开后 TalkBack 焦点恢复仍待新包真机验收。** Doubao 必须使用上述准确 head 的 QA 主包在 Xiaomi MI 9 / Android 10 / TalkBack 真实左右滑动复测；重点确认展开 2,000 字备注后按钮自动回到可视区域、焦点停留在“收起备注”、继续左右滑动焦点连续，不跳页首/页尾。同步回归 D1 状态播报及 D2 收起路径。
- 证据边界：ChatGPT 已独立核验 GitHub Actions artifact ZIP 和 APK 文件 SHA-256，并独立解析 JUnit XML；设备端 TalkBack 行为尚未复测，不把自动化测试视为真机通过。
- PR #4 继续 Draft/Open，不合并。


## 2027-01-02 — D1/D2 BringIntoView 复测结果与第二次修复（head ec3d148）

- [x] Doubao 在 Xiaomi MI 9 / Android 10 / API 29、TalkBack 8.0.0.255370584 上，以准确 head ec3d14898f4894bac1de747e07ba786eac09b340 QA 主 APK（artifact 18437209551，SHA-256 d44cdc1a052ba52c95eb5330e4d9ff7408c7480c369d40120e8ec4ceeed56f84）完成真实左右滑触摸探索复测；PR 评论 8296096741。
- [ ] D1 展开播报 FAIL（3/3）：未听到“研究备注已展开”，只朗读展开后的 2,000 字正文；D1 收起播报 PASS（3/3）。相较旧 head e876d46 的 D1 展开 PASS，本 head 出现回归。Doubao 报告推测公告可能被展开正文 TTS 抢占；这是待验证推断，不作为已证实根因。
- [ ] D2 展开焦点仍 FAIL（3/3，部分改善）：切换按钮已自动滚入可视区；展开后 TalkBack 焦点框却落在备注正文，不在“收起备注”按钮。后续左右滑动保持连续、不再跳页首/页尾。D2 收起路径 PASS（3/3），焦点回“展开备注”。
- [x] 回归 PASS：折叠摘要 80 字、展开全文约 2,005 字符可读；详情按钮独立焦点；双击可打开详情；详情页导航/返回正常。QA DB 逻辑 dump 前后 diff 0 行、integrity_check=ok、foreign_key_check 空；正式包未触碰，设备设置已还原。
- 证据边界：报告及 TTS/焦点逐步记录已在 PR 评论审阅；证据 ZIP（151 项，SHA-256 1c75c7190936d74ece9c206ba5c752bb8d41b6fc33e57b53383743e625f385ac）未在当前读取通道逐文件展开；本轮未录屏，手势为 sendevent 注入触摸屏节点的单指触摸事件，经 TalkBack TouchExplorer 路径。
- [x] ChatGPT 第二次修复：提交 072d3a91d3bb5a5819ea41a75e590383b156546d 将展开/收起按钮移到备注正文之前，使 2,000 字正文增长不再把按钮推离原位置；状态公告延后 700ms，避免与展开正文 TTS 同时触发。提交 782d1400274bf90c7788088f0130f883c3d0caec 更新 instrumentation，要求展开后按钮无需测试主动滚动即保持可见。
- [ ] 当前修复仅为代码假设，尚未经过 CI / QA 签名包 / MI9 真机复测；D1 展开与 D2 展开仍为 FAIL，不能提前关闭。
- PR #4 继续 Draft/Open，不合并。


## 2027-01-02 — D1/D2 第二次修复后真机验收收口（head 05c2f3b）

### 构建与制品
- [x] 前置 Android CI #756 / run `53234169844` 与 Supabase Database CI #352 / run `53234169873` 均 success；QA workflow #757 / run `53235180696` 对准确 head `05c2f3b202e785659f2ba35deea2fe13c7e1d11e` 的 verify / qa-signing 均 success。
- [x] QA 主 APK artifact `18441070585`，`app-qa.apk` 21,984,685 B，SHA-256 `e903210924ac0abe6626b09be0daa119de5a46874cc433da38d62c8b9159c254`；QA instrumentation APK artifact `18439674354`，`app-qa-androidTest.apk` 1,162,578 B，SHA-256 `7222af7b662c418287e7e82101cf7ef0cd729d9bec220d6aca552735a72d3b84`。ChatGPT 已从 Actions artifact 独立下载、解包、复算，两者与 Muse 交付值一致。
- [x] 主 APK 14 个 DEX 未发现测试专用 `createNonEmptyWatchlistFixture`；fixture 存在于 instrumentation 包 classes4.dex，测试代码未混入主包。

### Doubao 真机结果（V-05）
- [x] Doubao 在 Xiaomi MI 9（cepheus）/ Android 10 / API 29 / TalkBack 8.0.0.255370584，使用准确 QA 主包 `cn.jiangu.app.qa`，通过 evdev 单指触摸事件经 InputReader / AccessibilityInputFilter / TouchExplorer 执行真实 TalkBack 触摸探索；未使用 DPAD 或 instrumentation 替代。报告见 PR 评论 `8297936543`。
- [x] **D1 展开播报 PASS（3/3）**：每次恰好播报「研究备注已展开」1 次；2.5 s / 8.5 s 观察窗口内无 2005 字正文抢占、无重复公告。附带「点按两次即可激活。」为 TalkBack 按钮操作提示，不计状态播报。
- [x] **D1 收起播报 PASS（3/3）**：每次恰好播报「研究备注已收起」1 次，无重复。
- [x] **D2 展开焦点 PASS（3/3）**：展开 2000 字备注后，2.5 s / 8.5 s 截图中的 TalkBack 绿色焦点框均精确落在「收起备注」按钮本体，不是备注正文；随后左右滑动从当前位置连续移动，不跳页首/页尾、不丢焦点。
- [x] **D2 收起焦点 PASS（3/3）**：收起后焦点框回到「展开备注」按钮，后续左右滑动连续。
- [x] 回归 PASS：折叠摘要 80 字可读、展开全文 2005 字可读；详情按钮独立焦点且描述只出现一次；详情动作不重复朗读；详情页浏览、返回自选页通过。
- [x] 数据/隔离 PASS（按报告）：QA DB 测前/测后各 69 行 SQL dump diff 0；integrity_check=ok；foreign_key_check 为空；关键表行数不变；logcat 22,541 行无 FATAL EXCEPTION；正式包 `cn.jiangu.app` 未触碰；TalkBack 已关闭、font_scale=1.0 / ui_night_mode=1 未改、脚本已清理、adb 已 unroot。

### 报告与审阅边界
- Doubao 报告：https://aka.doubaocdn.com/s/1UEqPfCk43（报告文件 SHA-256 `be6c62040ddfc29de205284d911535cceee46cfe0ea97edc75ed790bb61bc7d9`）；证据 ZIP：https://aka.doubaocdn.com/s/Q8erAxyBfl（报告给出的 SHA-256 `7dd77ec4cc350714227f416172c7150b012b1d44b449170026dbd1bd6d800efd`，244 项）；摘要：https://aka.doubaocdn.com/s/0NIyMttI4m。
- [x] ChatGPT 已通过 Firecrawl 完整读取报告 Markdown，审阅测试方法、逐次 TTS 时间/原文、2.5 s/8.5 s 焦点框截图索引、展开/收起滑动顺序、DB 校验及环境恢复记录；报告内部证据索引相互一致。
- [!] 证据 ZIP 原始 244 项未能在当前读取通道逐文件展开；因此本结论是对完整报告文本和其中逐步记录/证据索引的独立审阅，不声称独立逐文件复核 ZIP 原始截图、日志或数据库文件。未录屏；报告说明以 TTS 原文、逐步 logcat 与截图为证。
- [x] D1 展开与 D2 展开两项同时 PASS，按本轮明确验收标准关闭 D1/D2 阻断。
- [ ] 其他未覆盖项仍保留：自选空状态、非自选详情入口、深色模式；V-06 输入控件描边对比度 1.27:1 的后续评估仍是独立改进项。D1/D2 收口不代表全产品无障碍覆盖完成。
- PR #4 继续 Draft/Open，不合并。


## 2027-01-02 — V-06 非文本控件边界对比度整改（待验证）

- [x] 源码复核确认交易所选择器为 Material 3 OutlinedButton；主题此前将 outline 与 outlineVariant 同时映射到 #CBD5DC。
- [x] 依据既有真机采样，边界色 #CBD5DC 对相邻容器底色 #E8EEF2 仅为 1.27:1，低于非文本控件边界 3:1 目标。
- [x] 采用语义分层而非全局加深所有分隔线：新增 OutlineStrong = #6F8492，仅将 Material 3 outline 映射到该强边界色；outlineVariant 继续保留 Outline200 = #CBD5DC，避免装饰性细线整体变重。
- [x] 静态计算：#6F8492 对 #E8EEF2 为 3.33:1，对白色为 3.90:1；超过 3:1 目标并留有一定余量。
- [ ] 对当前 head 执行 Android CI、Supabase Database CI 与 instrumentation 全量回归。
- [ ] 由 Muse 对准确 head 生成受保护 QA 双 APK；ChatGPT 独立核验 APK SHA-256。
- [ ] Doubao 在 Xiaomi MI 9 / Android 10 / API 29 对交易所选择器、未聚焦/聚焦输入框、错误态和弹窗内边界进行真机截图采样；确认实际边界颜色及对比度至少 3:1，且不出现过重描边、焦点/状态表达回归。
- [ ] 在真机证据审阅通过前，V-06 仅标记为源码整改完成、设备验收待定，不宣称整体验收完成。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-02 — V-06 真机复测发现选择器未使用强边界色（修复待验证）

- [x] Doubao 在 Xiaomi MI 9 / Android 10 / API 29 对准确 head `94f80da65796a56ce2c137364ec9a0db66abaca7` 的 QA 包完成真机复测；报告见 PR 评论 `8300185146`，报告：https://aka.doubaocdn.com/s/HeUVxdUgKh，证据 ZIP：https://aka.doubaocdn.com/s/4uwy2sS1P1。
- [x] OutlinedTextField 未聚焦 `#6F8492` / 3.33:1、聚焦 `#183B56` / 9.98:1、错误态 `#B3261E` / 5.59:1，均 PASS；TalkBack 回归 PASS；整体描边未见过重。
- [ ] **交易所选择器 FAIL：** Material 3 OutlinedButton 实际仍渲染 `#CBD5DC`，相对 `#E8EEF2` 仅 1.27:1。默认、输入框聚焦、菜单展开和错误态均未切换到强边界色。主题 `outline=#6F8492` 的配置本身不足以保证该控件实际采用该色。
- [x] ChatGPT 已在 `MainScreens.kt` 为交易所选择器显式指定 `BorderStroke(1.dp, MaterialTheme.colorScheme.outline)`，避免依赖 OutlinedButton 默认边框 Token 选择；提交 `a91c2ef470e5e3e1d81122db18f7bca09ce2eda8`。
- [ ] 修复尚未经过 Android CI、Supabase CI、QA 双 APK 和 MI9 真机复测。必须确认默认/聚焦/菜单展开/错误态边框均达到至少 3:1，且不出现过重描边；相关 TalkBack 回归需通过。
- [!] Doubao 报告证据边界：本次已审阅 PR 评论中的完整报告文本和逐步记录/截图索引；不声称已逐文件展开复核证据 ZIP 的全部 85 项原始文件。报告记录 QA DB SQL dump diff 0、integrity_check=ok、正式包未触碰，设备辅助功能设置已还原。
- V-06 保持 OPEN；PR #4 保持 Draft/Open，不合并。


## 2027-01-02 — V-06 交易所选择器边界对比度真机验收通过（head d295186）

- [x] ChatGPT 已通过 Firecrawl 完整读取 Doubao 报告 Markdown（报告 SHA-256：`f9296533353c54d46ed4a73c159e481f20af8dbeb1140022e7866db636d7aa6c`），并与 PR 评论 `8301187389` 中的测试摘要、准确 head、QA artifact、设备信息和结果逐项交叉核对。
- [x] 测试对象为准确 head `d295186b5cb554f056fb110d8f43e8c8efd67b4d` 的 QA 主 APK artifact `18449003490`，SHA-256 `bd53a69952ac15748d544890759d8c25a7a61052c83e72ad53c0ffc58c7e9473`；Doubao 报告称设备端 `base.apk` 回读哈希一致。设备 Xiaomi MI 9 / Android 10 / API 29 / 1080×2340 / 440dpi。
- [x] **交易所选择器四态全部 PASS：** 默认、输入框聚焦、菜单展开、错误态，边框均为 `#6F8492`，相邻背景 `#E8EEF2`，法线厚度 3px≈1.09dp，对比度 3.33:1，达到至少 3:1 要求；补充的名称输入框聚焦态也通过。报告记载边框带内旧色 `#CBD5DC` / `#CAC4D0` 均为 0 px。
- [x] 输入框回归 PASS：未聚焦 3.33:1；聚焦 9.98:1；错误态 5.59:1；标签文字 5.47:1。报告确认静息描边约 1.09dp、聚焦/错误强调约 2.18dp，整体不过重。
- [x] TalkBack 8.0.0.255370584 真实触摸探索回归 PASS：备注展开/收起公告各恰好一次；展开后焦点在「收起备注」按钮；全文可通过后续线性滑动朗读；详情、自选卡片、添加弹窗、错误公告与返回路径均有逐步记录。方法为 sendevent 注入单指触摸事件，经 TouchExplorer 路径，非 DPAD、非 instrumentation。
- [x] 数据/安全边界按报告 PASS：QA DB SQL dump 69 行前后 diff 0、integrity_check=ok、foreign_key_check 为空、关键表行数不变；正式包未触碰；QA APK 哈希与设备回读一致；设备辅助功能设置恢复，临时脚本删除，adb unroot。
- [x] **V-06 关闭：** 源码显式边框修复、准确 head CI/QA 出包和 MI9 四态实测形成完整验收闭环。
- [!] 证据边界：报告 Markdown 已完整读取并审阅；证据 ZIP（106 项，Doubao 给出的 SHA-256 `5ebe512f5d83235d497af0b553984a5bf63c473961e843794efc70766bf22e9a`）在当前读取通道无法展开，未逐文件独立复核原始 PNG、TTS/logcat、数据库快照和脚本。结论依据完整报告文本、PR 评论和报告内逐像素采样/逐步记录；不声称已独立验证 ZIP 内全部原始文件。未录屏；TalkBack 本轮完整回归 1 次，D1/D2 三连门禁已在 V-05 关闭，本轮未重复三次。
- PR #4 继续 Draft/Open，不合并；其他未覆盖项（自选空状态、非自选详情入口、深色模式）不因 V-06 关闭而视为完成。


## 2027-01-02 — V-07 自选空状态无障碍审计（源码整改，待 CI/真机验收）

- [x] 源码审查：自选页状态分支为 loading → loadError → empty → populated；空状态只在 SQLite 加载结束、无错误且 entries 为空时显示，不与加载/错误状态混淆。
- [x] 源码审查：空状态标题「还没有添加自选证券」和说明文案由共享 `:core:designsystem` 的 `EmptyState` 渲染；页面顶部另有「添加证券」主操作。
- [x] 已发现语义缺口：空状态标题原先只是普通 Text，没有 heading 语义，TalkBack 用户无法按标题导航。
- [x] ChatGPT 已为共享 `EmptyState` 标题添加 Compose `heading()` 语义；未把整个容器合并成单一朗读节点，保留标题/说明独立可读。
- [x] instrumentation 扩展：空状态恢复显示后，验证标题存在 Heading 语义、说明文字可见、添加证券按钮可见且具备点击动作；原 Activity recreation 空状态持久性断言保留。
- [ ] Muse：对最新 head 执行 Android CI（含 instrumentation）与 Supabase Database CI；报告首次失败、重跑及最终结果，不隐藏失败。
- [ ] CI 通过后 Muse 对准确 head 生成受保护 QA 主 APK 与 instrumentation APK；ChatGPT 独立复算哈希并检查测试 fixture 未混入主包。
- [ ] Doubao 使用准确 head QA 包，在 Xiaomi MI 9 / Android 10 / API 29 验证空状态真实 TalkBack 朗读与线性焦点顺序：添加证券按钮、空状态标题（heading）、说明；验证标题导航、双击添加、取消/保存返回，空状态转为有数据状态后焦点不丢失。
- [ ] 真机视觉/无障碍：默认字体与 1.3x（必要时 1.5x）；确认标题/说明不裁切、按钮触控目标至少 48dp、底部导航不遮挡、滚动后焦点仍可见；记录截图、UI bounds、TTS 原文和焦点顺序。
- [ ] QA 数据约束：只用隔离 QA 包；不得清空或重置已有 QA 数据。优先用独立 instrumentation fixture 创建/清理空列表测试前置条件；测试前后 SQL dump diff、integrity_check、foreign_key_check 必须报告；正式包不触碰。
- [!] 当前仅完成源码与测试断言，不代表 CI、QA 制品或真机无障碍通过。V-07 保持 OPEN。
- PR #4 保持 Draft/Open，不合并。


## 2027-01-02 — V-07 自动化与 QA 制品门禁通过，真机验收待执行

- [x] 准确代码 head `6d5589f54fbf25915f5476b56d725347a141ef26` 的 Android CI #766 / run `53269543636` 成功，instrumentation 已在 API 35 模拟器执行。
- [x] 同一 head 的 Supabase Database CI #359 / run `53269543618` 成功。
- [x] QA workflow #767 / run `53271384380` 对准确 head 出包，verify 与受保护 qa-signing 均成功。
- [x] CI instrumentation artifact #18455105746 与 QA workflow instrumentation artifact #18455461248：均为 113 tests、0 failures、0 errors、0 skipped；空状态 heading/说明/按钮语义断言随 `selectedTabSurvivesActivityRecreation` 执行通过。
- [x] QA 主 APK artifact #18454934307，21,984,685 B，SHA-256 `e3af28a70271d2742795ccd06f8d9f29a6776d766e7633bc11bf1eeda38b5d06`；QA instrumentation APK artifact #18455017805，1,162,814 B，SHA-256 `318deca6a0e20420e78d925ff42586f5eeff58dd2b945e35917072d2a1b921a5`。ChatGPT 独立下载并复算哈希通过。
- [x] 测试 fixture 隔离：主 APK 14 个 DEX 未发现 `createNonEmptyWatchlistFixture`；fixture 仅存在于 instrumentation APK 的 `classes4.dex`。
- [ ] Doubao 使用准确 head QA 包在 Xiaomi MI 9 / Android 10 / API 29 执行真实 TalkBack 触摸探索、Heading 导航、添加证券取消/保存、空态到有数据的焦点恢复、默认及 1.3x 字体布局、48dp 触控目标、DB 完整性和环境恢复检查；任务见 PR 评论 `8302845948`。
- [ ] ChatGPT 独立审阅真机报告与原始证据后再决定 V-07 是否关闭。
- **状态：自动化/QA 制品门禁 PASS；真机无障碍验收 OPEN。** 不将 CI 语义断言等同于 TalkBack 真机体验通过。
- PR #4 继续 Draft/Open，不合并。
