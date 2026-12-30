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
签名默认关闭期间无实际暴露；CEO 已选方案 C（见后段），A/B 不再实施，不声称已隔离。

## 未完成项
- Required reviewers（计划限制）；QA secrets 迁 Environment 待启用签名时与维护者配合。
- 豆包 Run #287 标题 6/6→7/7 更正与 #267/#287 证据 ZIP 原件归档：原件不在 Muse 手里，待豆包上传 GitHub 原生附件后核 SHA-256；豆包自报哈希非 CEO 独立复核。
- verify-signatures=false 供应链签名验证后续项。

## 审计表补充（2026-12-30 回复 8204747750）
覆盖范围：三份 workflow 全部 uses 引用共 21 处，逐条映射如下（行号以 f7981b5 为准，注释提交后行号不变）：
- android-ci.yml:22,125 checkout v5.1.0；27 wrapper-validation v4.4.3；30,130 setup-java v5.7.0；36,136 setup-android v3.2.2；47,144 setup-gradle v4.4.3；84 emulator-runner v2.38.0；99,108,169 upload-artifact v4.6.2。
- supabase-ci.yml:28 checkout v5.1.0；33 setup-cli v3.2.0。
- dependency-bootstrap.yml:25 checkout v5.1.0；30 wrapper-validation v4.4.3；33 setup-java v5.7.0；39 setup-android v3.2.2；47 setup-gradle v4.4.3；83 upload-artifact v4.6.2。
无漏项；workflow pin SHA 与解引用 commit SHA 逐条一致。

tag 类型：emulator-runner v2.38.0 与 gradle/actions v4.4.3 为 annotated tag（tag object 与 peeled commit 分列上表）；其余为 lightweight tag，tag ref 即 commit（ls-remote 无 ^{} 行），上表「同左」即此意。
官方链接：github.com/actions/checkout、github.com/actions/setup-java、github.com/android-actions/setup-android、github.com/reactivecircus/android-emulator-runner、github.com/actions/upload-artifact、github.com/supabase/setup-cli、github.com/gradle/actions；tag 核验 https://github.com/<repo>/releases/tag/<tag>。Node runtime 依据各 tag action.yml runs.using；runner 依据 GitHub 官方 runner-images（github.com/actions/runner-images，ubuntu-latest 含 Node 20/24）与 docs.github.com/actions/using-github-hosted-runners。

## QA 本地签名迁移设计（方案 C，CEO 已选）
约束：QA variant 包名 cn.jiangu.app.qa，与 debug/release 共存靠 applicationIdSuffix；覆盖安装要求签名证书一致，换证书须卸载重装（数据丢失）。现 QA keystore 别名 jiangu-qa，维护者持有四项材料。
迁移：CI 只产出未签名/调试构建产物；维护者本地用 apksigner 以 QA keystore 签名后交豆包真机安装，核 SHA-256 与证书指纹。CI 的 qa-signing job 保持默认关闭，后续可删除 job 与 Repository QA secrets（删除 secrets 需维护者确认，属不可逆凭据操作）。真机流程影响：多一步本地签名与转交，包身份不变。


## 官方证据链接（逐项，2026-12-30 补）
- checkout v5.1.0: https://github.com/actions/checkout/releases/tag/v5.1.0 ；action.yml https://github.com/actions/checkout/blob/v5.1.0/action.yml (node24)
- setup-java v5.7.0: https://github.com/actions/setup-java/releases/tag/v5.7.0 ；https://github.com/actions/setup-java/blob/v5.7.0/action.yml (node24)
- setup-android v3.2.2: https://github.com/android-actions/setup-android/releases/tag/v3.2.2 ；https://github.com/android-actions/setup-android/blob/v3.2.2/action.yml (node20)
- emulator-runner v2.38.0: https://github.com/reactivecircus/android-emulator-runner/releases/tag/v2.38.0 ；https://github.com/reactivecircus/android-emulator-runner/blob/v2.38.0/action.yml (node24)
- upload-artifact v4.6.2: https://github.com/actions/upload-artifact/releases/tag/v4.6.2 ；https://github.com/actions/upload-artifact/blob/v4.6.2/action.yml (node20)
- setup-cli v3.2.0: https://github.com/supabase/setup-cli/releases/tag/v3.2.0 ；https://github.com/supabase/setup-cli/blob/v3.2.0/action.yml (composite)
- gradle/actions v4.4.3: https://github.com/gradle/actions/releases/tag/v4.4.3 ；https://github.com/gradle/actions/blob/v4.4.3/setup-gradle/action.yml 与 wrapper-validation/action.yml (node20)
- runner: https://github.com/actions/runner-images （ubuntu-latest 镜像清单含 Node 20/24）；https://docs.github.com/en/actions/using-github-hosted-runners/about-github-hosted-runners ；JavaScript action runtime https://docs.github.com/en/actions/creating-actions/metadata-syntax-for-github-actions#runs-for-javascript-actions

## 方案 C 状态统一
已选 C：QA 私钥签名移出 CI、维护者本地签名。待维护者确认的不可逆操作：删除 qa-signing job、删除 Repository QA secrets。未确认前不删除、不启用 QA_SIGNING_ENABLED、不触发签名构建。迁移未实施，仅设计已定。


## 公开仓库安全审计（2026-12-30）
- 全历史扫描 374 提交：无 ghp_/github_pat_/sk-/AKIA/私钥头命中；历史文件名无 .jks/.keystore/.p12/.pem/.key。
- QA keystore/密码只在 GitHub Secrets 与维护者本地，不在仓库/历史/artifact/日志/评论。
- workflow 权限：android-ci permissions contents:read；无 pull_request_target；PR 路径不读 QA secrets；qa-signing 默认关闭且 Environment required reviewer=lixg94 已生效（2026-12-30 公开后配置），deployment 仅 integration 分支。
- CI failure 52659718371 根因：私有仓 Actions 免费分钟用满 2000/2000 + $0 封顶停跑；转公开后重跑 Android 52659724209 success、Supabase 52659724189 success。
- runner 依据：https://github.com/actions/runner-images/blob/main/images/ubuntu/Ubuntu2404-Readme.md （ubuntu-latest=24.04 软件清单含 Node 20/24）。
- 待办：SECURITY.md、README 许可说明、main 分支保护核对、artifacts 保留期抽查，未确认前不删证据。
