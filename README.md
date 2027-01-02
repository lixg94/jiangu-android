# 见股 JIANGU — Android Starter

见股（JIANGU）是一个面向 A 股研究者的本地优先研究工作台。当前仓库是独立重建工程，不以旧项目 `tdx-screener` 作为开发基础。

## 当前范围

- Kotlin + Jetpack Compose 应用壳
- 五个一级入口：行情 / 选股 / 策略 / 自选 / 我的
- Navigation Compose 类型安全路由；五个主 Tab 独立保存/恢复返回栈
- 证券详情作为跨模块上下文页，不占用第六个一级入口
- `:core:domain`：纯 Kotlin/JVM 领域模型、仓储契约、行情完整性规则和单元测试
- `:core:designsystem`：统一 Material 3 主题、间距/形状 Token、行情状态/数值/区块/空状态组件
- 行情金额使用整数分（fen），数据携带来源、时间戳和质量状态
- 尚未接入网络行情，不生成或伪造真实行情
- 自选与研究备注已使用本地 SQLite 持久化，包含 schema 版本管理、完整性检查、事务 outbox 与损坏隔离/恢复流程
- 自选数据支持 JSON 备份导出、导入预览、合并与显式确认替换；备份文件当前未加密，请妥善保管
- 云端账号绑定与跨设备同步尚未开放；本地功能无需登录即可使用

## 项目治理

- ChatGPT：CEO，负责产品方向、系统方案、重大技术决策、风险控制和独立最终验收。
- Muse：项目经理，负责协调沟通、进度跟踪、任务状态与向 CEO 汇报。
- 豆包：执行工程任务，按已批准的任务与验收标准交付。
- 删除功能/数据及重大不可逆事项须用户拍板。
- 签名文件、密钥和凭据不得入库。

## 技术基线

- JDK 17
- Android Gradle Plugin 9.4.1
- Gradle 9.6.0（Wrapper 脚本、JAR、发行包 SHA-256 校验均已配置）
- Kotlin JVM / Compose compiler / Serialization plugins 2.4.10
- compileSdk 36 / targetSdk 36 / minSdk 26
- Compose BOM 2025.12.00（Compose 1.10 / Material 3 1.4）
- Activity Compose 1.12.2、AndroidX Core 1.17.0、Lifecycle 2.10.0
- Navigation Compose 2.9.8（兼容 compileSdk 36）、kotlinx.serialization 1.13.0

依赖升级必须核对实际发布状态、compileSdk 要求和许可证，并由 CI 验证。

## 构建与验证

```bash
./gradlew :core:domain:test :core:designsystem:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

CI 执行 Wrapper 校验、领域单元测试、设计系统 Android Library 构建、App 单元测试、Lint 和 Debug APK 构建。以对应 GitHub Actions 结果作为验证依据。

## 架构约束

1. UI 不得直接调用数据源。
2. 领域模块不得依赖 Android、Compose、网络或数据库 SDK。
3. 设计系统不得依赖业务领域或数据访问。
4. 领域类型必须携带单位、时间戳、来源标识和质量状态。
5. 不得将模拟行情展示为真实行情。
6. 行情适配器必须可替换并通过契约测试。
7. 策略评估和回测必须确定性执行，且独立于 AI。
8. 启用持久化前必须同时具备 schema 版本管理、完整性校验、备份/恢复和损坏恢复设计。
9. AI 输出必须关联证据，不得执行交易。
10. 导航使用序列化类型安全路由，禁止拼接任意字符串路由。
