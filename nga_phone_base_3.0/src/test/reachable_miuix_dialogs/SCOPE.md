# 剩余可达 Miuix 弹窗：范围及离线验收

## 已接线

| 文件 / 入口 | Miuix 路径 | 保留的 owner / 语义 |
| --- | --- | --- |
| `ImageZoomActivity.showDownloadAllDialog` | 官方底部悬浮确认 | `saveBitmap(mGalleryUrls)` 原下载任务；取消不下载；classic AlertDialog |
| `UserManagerService.showUserSwitchDialog` | 底部单选账号列表 | 私信列表 OptionsMenu；`UserManagerImpl.setActiveUser`、原成功 toast 账号标签与 callback；classic 单选；拒绝对已变动账号列表应用旧 index |
| `FunctionUtils.createVoteDialog` | 底部悬浮 WebView；JS alert/confirm 同家族 | 原 `VoteToHtmlText`、`ProxyBridge`、WebView 设置/链接/表单；alert 不能返回取消，confirm 可以；每个 JsResult 只 confirm/cancel 一次；父 WebView 销毁前结算 pending 子窗口 |
| `ActivityUtils.SayingDialogFragment*` | fragment-owned 进度面板 | 现有 `saying` tag 和调用方法；保存/恢复提前到达的百分比；classic ProgressDialog 的 spinner / horizontal、max=100、可取消；关闭面板不取消上传任务 |
| `AvatarDialogFragment` | fragment-owned 头像预览 | 关闭不结束宿主；有 URL 时原 `ImageZoomActivity.KEY_GALLERY_CUR_URL` 入口；classic 预览仍由 BaseDialogFragment 关闭按钮管理 |
| `VersionUpgradeDialogFragment` | 仅已有真实 tip 的 fragment-owned 面板 | 保持 `tip_VERSION_CODE` 查询和 `NgaClientApp.setNewVersion(false)`；无匹配 tip 时两种外观均不创建空窗口；不添加 GitHub 更新 UI 或新造更新内容 |

共享实现是新的 `MiuixLegacyDialogUi.kt`、`LegacyDialogCompletion.java`、`MiuixLegacyProgressFragment.java`；新文案仅在 `values/miuix_remaining_dialogs.xml`。所有面板用项目 `NgaMiuixTheme` 和 Miuix `0.9.5-rc01` 的 `WindowDialog`：外边距、透明宿主、所有角圆角、强制底部、默认 IME/nav/caption 安全区。标题和正文可滚，原有按钮固定并采用 48dp 触控目标。

## 明确未改

- `FunctionUtils.Create_Signature_Dialog` 没有生产调用方，保持原样。
- `FunctionUtils.handleNickName` 之后全部代码（包含签名/投票 HTML、引用生成和头像 URL 解析）byte hash 与基线完全相同。
- 已有 `MiuixProfileAccountMenu`、`MiuixAiSummarySheet`、`MiuixGithubUpdateSheet` 没有另接路由或重复替代。
- 不改系统权限入口、登录协议、上传/下载任务、引用生成、主 settings 或共享 BaseDialogFragment。
- 无额外 Activity / router；没有要求其它工作树补接的连接点。

## 可复跑命令

从本工作树根运行，`JAVA_HOME` 必须指向现有 JDK17（脚本不安装/下载，也不写死本机路径）：

```sh
python3 nga_phone_base_3.0/src/test/reachable_miuix_dialogs/test_reachable_miuix_dialogs.py
python3 nga_phone_base_3.0/src/test/reachable_miuix_dialogs/check_compile.py
git diff --check
```

- 前者包含源码范围契约、真实 completion gate 的 JDK17 执行（22 断言）及故意移除 CAS 门禁的 mutant；mutant 必须失败，不能将测试成功误当作 mutant 正常。
- 后者直接调用本地 Kotlin/Compose `2.4.21` 编译器和缓存的 Miuix rc01 AAR。真实 sheet/theme/service 编译、真实 fragment Java 类编译；三个大旧类的变更方法/内部类按源码原样提取 typecheck。只为不相关 DTO、账号存储、HTML 生成和资源 ID 提供编译期 fixture，不执行这些 fixture。
- 五个新增 `RemainingMiuixDialogsInstrumentedTest` 用例已 typecheck：头像恢复/关闭、进度恢复/更新/返回、不可取消 JS alert、长 JS confirm 的滚动/安全按钮/取消一次、没有旧 tip 时无第二更新窗口。
- 现有 `AvatarDialogFragmentInstrumentedTest` 显式选择 classic，结束后恢复原外观，避免外观配置使旧测试错误地强转 Miuix 为 AlertDialog。

## 尚需主代理验收

未运行 Gradle、AAPT/ARouter 全模块处理、APK 构建或设备。仪器用例未执行；极端字号、横屏、键盘 WebView 及实际系统安全区/窗口动画仍需统一设备验收。离线编译并不等于这些窗口测量通过。所有临时 fixture、class、日志和 mutant 只在本树 `build/reachable-miuix-dialogs/`。
