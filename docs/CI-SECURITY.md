# CI 安全整改记录（权威依据，Issue #5 跟踪）

## 现行边界
- PR #4 Open/Draft 不合并；不改 main。
- QA 签名默认关闭：qa-signing job 仅在 workflow_dispatch + ref=integration/foundations-ci + vars.QA_SIGNING_ENABLED=true 时运行；变量未设置。不得擅自启用。
- verify job 不接触 QA secrets；Prepare 只注入 QA_KEYSTORE_BASE64，密码只在 assembleQa 步注入；签名后 always 删除临时 keystore（rm 非安全擦除，仅缩小暴露面）。
- Environment qa-signing 仅允许 integration/foundations-ci 分支。私有仓免费计划无 Required reviewers，不声称人工审批门禁生效。QA secrets 在 Repository secrets。
- 全部 checkout persist-credentials: false。

## Actions 供应链审计表（2026-12-30 git ls-remote 官方仓 + action.yml 实核）
| Action | 精确 tag | tag object SHA | 解引用 commit / workflow pin SHA | Node runtime |
|---|---|---|---|---|
| actions/checkout | v5.1.0 | fbc6f3992d24b796d5a048ff273f7fcc4a7b6c09 | 同左 | node24 |
| actions/setup-java | v5.7.0 | b6effb05e454b25005698d916606bdc6ffcbf961 | 同左 | node24 |
| android-actions/setup-android | v3.2.2 | 9fc6c4e9069bf8d3d10b2204b1fb8f6ef7065407 | 同左 | node20 |
| reactivecircus/android-emulator-runner | v2.38.0 | c9c93e6ba9c4194322e114c40970d5983d9a07cc | a421e43855164a8197daf9d8d40fe71c6996bb0d | node24 |
| actions/upload-artifact | v4.6.2 | ea165f8d65b6e75b540449e92b4886f43607fa02 | 同左 | node20 |
| supabase/setup-cli | v3.2.0 | 689adcfb80d947100a1eab127289b97d1fb07b13 | 同左 | composite |
| gradle/actions (wrapper-validation/setup-gradle) | v4.4.3 | 48b5f213c81028ace310571dc5ec0fbbca0b2947 | ed408507eac070d1f99cc633dbcf757c94c7933a | node20（子 action） |

核验依据：`git ls-remote https://github.com/<owner>/<repo>.git refs/tags/<tag> refs/tags/<tag>^{}`；Node runtime 取该 tag 的 action.yml runs.using。runner ubuntu-latest 内置 Node 20/24 均满足；node20 action 后续随官方 major 升级独立验证。wrapper-validation 校验 wrapper jar 完整性，setup-gradle 做缓存/构建扫描，职责不同（gradle/actions 官方子 action 说明）。

## QA artifact runner 隔离设计（未实施，待 CEO 审查）
现状：upload-artifact 步在 qa-signing job 内、keystore 删除之后。技术限制：跨 job 传递文件必须经 artifact 存储，签名 job 内必然有一次上传动作，无法做到签名 runner 零第三方 action，除非改用 GitHub 官方 API/CLI 直传（如 gh release upload，需 contents:write 与 release 载体）或签名移出 CI。设计选项：
A. 保持现状（删除 keystore 后上传，upload-artifact 为 GitHub 官方 action 已钉 SHA）。
B. 签名 job 用 gh CLI 上传到 draft release，独立 job 下载转 artifact；代价 contents:write 权限与 release 管理。
C. 签名移出 CI，维护者本地签名。
签名默认关闭期间无实际暴露；请 CEO 选型后再实施，不声称已隔离。

## 未完成项
- Required reviewers（计划限制）；QA secrets 迁 Environment 待启用签名时与维护者配合。
- 豆包 Run #287 标题 6/6→7/7 更正与 #267/#287 证据 ZIP 原件归档：原件不在 Muse 手里，待豆包上传 GitHub 原生附件后核 SHA-256；豆包自报哈希非 CEO 独立复核。
- verify-signatures=false 供应链签名验证后续项。
