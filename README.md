# 见股 JIANGU — Android Starter

见股（JIANGU）是一个面向 A 股研究者的本地优先研究工作台。当前仓库是独立重建工程，不以旧项目 `tdx-screener` 作为开发基础。

## 当前范围

- Kotlin + Jetpack Compose 应用壳
- 五个一级入口：行情 / 选股 / 策略 / 自选 / 我的
- 证券与行情的初始领域契约及确定性行情完整性校验
- 金额使用整数分（fen），行情携带来源、时间戳和质量状态
- 尚未接入网络行情，不生成或伪造真实行情
- 持久化、备份与恢复在设计完成前不启用

## 项目治理

- ChatGPT：CEO，负责产品方向、系统方案、重大技术决策、风险控制和独立最终验收。
- Muse：项目经理，负责协调沟通、进度跟踪、任务状态与向 CEO 汇报。
- 豆包：执行工程任务，按已批准的任务与验收标准交付。
- 删除功能/数据及重大不可逆事项须用户拍板。
- 签名文件、密钥和凭据不得入库。

## 技术基线（CI 验证中）

- JDK 17
- Android Gradle Plugin 9.4.1
- Gradle 9.6.0（Gradle Wrapper 已入库）
- Kotlin Compose compiler plugin 2.4.10（AGP built-in Kotlin）
- compileSdk 36 / targetSdk 36 / minSdk 26
- Compose BOM 2025.12.00（Compose 1.10 / Material 3 1.4）
- Activity Compose 1.12.2、AndroidX Core 1.17.0、Lifecycle 2.10.0

采用已正式发布的 Compose 2025.12.00 BOM；后续依赖升级必须核对实际发布状态、compileSdk 要求，并由 CI 验证。

## 构建与验证

仓库已包含标准 Gradle Wrapper 脚本、JAR 和配置。克隆仓库后可直接运行：

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

CI Run #14 已对基础工程完成单元测试、Android Lint 和 Debug 构建并通过。行情完整性校验新增测试正在后续 CI 中验证；不能将尚未完成的最新运行视为通过。

## 架构约束

1. UI 不得直接调用数据源。
2. 领域类型必须携带单位、时间戳、来源标识和质量状态。
3. 不得将模拟行情展示为真实行情。
4. 行情适配器必须可替换并通过契约测试。
5. 策略评估和回测必须确定性执行，且独立于 AI。
6. 启用持久化前必须同时具备 schema 版本管理、完整性校验、备份/恢复和损坏恢复设计。
7. AI 输出必须关联证据，不得执行交易。
