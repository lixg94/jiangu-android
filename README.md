# 见股 JIANGU — Android Starter

见股（JIANGU）是一个面向 A 股研究者的本地优先研究工作台。当前仓库是独立重建工程，不以旧项目 `tdx-screener` 作为开发基础。

## 当前范围

- Kotlin + Jetpack Compose 应用壳
- 五个一级入口：行情 / 选股 / 策略 / 自选 / 我的
- 证券与行情的初始领域契约
- 金额使用整数分（fen），行情带来源、时间戳和质量状态
- 尚未接入网络行情，不生成或伪造真实行情
- 持久化、备份与恢复在设计完成前不启用

## 项目治理

- ChatGPT：CEO，负责产品方向、系统方案、重大技术决策、风险控制和独立最终验收。
- Muse：项目经理，负责协调沟通、进度跟踪、任务状态与向 CEO 汇报。
- 豆包：执行工程任务，按已批准的任务与验收标准交付。
- 删除功能/数据及重大不可逆事项须用户拍板。
- 签名文件、密钥和凭据不得入库。

## 技术基线（候选，CI 验证中）

- JDK 17
- Android Gradle Plugin 9.4.1
- Gradle 9.6.0
- Kotlin Compose compiler plugin 2.4.10（AGP built-in Kotlin）
- compileSdk 37 / targetSdk 36 / minSdk 26
- Compose BOM 2026.12.00

Compose BOM 2026.12.00 解析出的 AndroidX / Compose 依赖要求 compileSdk 37 或更高，因此工程 compileSdk 与 CI SDK 安装均统一到 API 37。只有完整 CI 成功后才锁定该组合。

## 构建状态

Gradle Wrapper 配置文件已提交；wrapper 脚本与 JAR 尚未正式入库。CI 当前临时生成 Wrapper 后执行测试、Lint 和 Debug 构建。当前没有任何成功构建证据，不得将本工程描述为构建通过。

## 架构约束

1. UI 不得直接调用数据源。
2. 领域类型必须携带单位、时间戳、来源标识和质量状态。
3. 不得将模拟行情展示为真实行情。
4. 行情适配器必须可替换并通过契约测试。
5. 策略评估和回测必须确定性执行，且独立于 AI。
6. 启用持久化前必须同时具备 schema 版本管理、完整性校验、备份/恢复和损坏恢复设计。
7. AI 输出必须关联证据，不得执行交易。
