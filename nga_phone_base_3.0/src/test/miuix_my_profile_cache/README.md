# Miuix 自有账号资料缓存离线回归

在工作树根目录运行（只使用已有 JDK 17 和本机 Gradle artifact 缓存，不执行 Gradle、不联网）：

```sh
JAVA_HOME=<已有JDK17目录> python3 nga_phone_base_3.0/src/test/miuix_my_profile_cache/run_offline.py
```

默认使用仓库 Kotlin `2.4.21`；可附加 `--kotlin-version 1.9.24` 做 JVM 向后兼容检查，或 `--only MiuixMyProfileCacheTest,MiuixMyProfileCacheIntegrationTest` 运行指定类。编译与日志只写工作树 `build/miuix-my-profile-cache-offline/<Kotlin版本>/`。脚本根据自身路径寻找工作树，未写死本机用户或仓库路径。

执行真实 `MiuixMyProfileController` / `Session` / `TaskLoader` / `Cache` / `AccountCache`、真实 `ProfileData` 和真实 `lib_bu_account/UserManager.kt`。`framework/` 只替代 AndroidX LiveData、Room/Parcelable 账号字段、数据库/设置写入、线程启动与 HTTP task 的边界；未注入的 HTTP task 直接失败，不产生伪响应。假响应只来自测试显式的 callback fixture。既有 Java 构造器、资料字段完整性与入口/签名/账号/滚动 source contract 同时回归。它不代表 Gradle、APK、Android LiveData 主线程、Compose 或设备运行验收。

覆盖：同 UID/登录态重建立即命中且不重复请求；已持有账号的成功摘要不再因 60 秒 TTL 强制重验；8 项 LRU 上限；UID/凭据指纹/域名/登录世代隔离；drawer 销毁不是登出；关闭 drawer 后注销、删除账号与相同凭据重登仍失效；显式刷新和编辑替换磁盘摘要；停止期间刷新/编辑立即失效、恢复只请求一次；旧回调、错误、匿名与其他人资料不入缓存；清除前排队读写及晚到回包失效；缓存列表防外部变异；凭据不驻留于 owner 或 cache lease；内存摘要不保留邮箱、手机号或 IP 位置。

`MiuixMyProfilePersistenceBoundaryTest` 不给 loader 注入内存 cache，实际走生产默认的 Java 账号桥、磁盘仓库、后台线程与 Kotlin 回调接线，覆盖内存双重淘汰后磁盘命中、刷新/编辑替换、清除后晚到回包和迟到读不启动 HTTP。`ReentryBoundaryTest` 明确注入内存缓存，仅测试既有生命周期/通知边界。

共享接口：`sp.phone.profile.ProfileCacheStore.clearAll(android.content.Context)`。调用方在后台线程同步调用；保留外部目录，只清 `getCacheDir()/own-profiles-v1` 的磁盘内容和已注册的内存缓存。删除失败抛出 `IllegalStateException`，不能误报成功。持久文件名和校验键是域名、UID、当前已持有身份的确定性 SHA-256 摘要，不保存凭据、cookie、完整响应、联系方式或原始账号标记 JSON。Java 清除回归使用 package-private `clearAllFiles(File)`，不实例化抽象 Android Context。

另运行 Java/SDK 与跨进程验收：

```sh
JAVA_HOME=<已有JDK17目录> python3 nga_phone_base_3.0/src/test/profile_ux/run_profile_data_cache_jvm.py --activity
JAVA_HOME=<已有JDK17目录> python3 nga_phone_base_3.0/src/test/profile_ux/run_profile_store_sdk.py
JAVA_HOME=<已有JDK17目录> python3 nga_phone_base_3.0/src/test/miuix_my_profile_cache/run_offline.py --sdk-pure
```

第二条用真实 Android SDK jar 编译缓存/自有账号 HTTP 适配器及测试，运行真实文件和 parser 测试，并分别启动独立 JVM 写入、从非当前已持有账号命中、清除、再重启确认未命中。第三条用真实 Android SDK stub 替换私有 Android queue，排除仅用于离线生命周期接线的两个 boundary 类，以确认纯 JVM 用例不误调用 Android Context/Looper。报告在 `build/profile-activity-cache/jvm-report.json`、`build/profile-activity-cache/real-sdk/report.json`、`build/miuix-my-profile-cache-offline/2.4.21[-sdk-pure]/report.json`。全账号列表的移除和静默凭据变化也会重新验证已持有目标，不能因为当前 viewer 未变化而放行旧私有资料；不相关账号的变化则不退役当前账号的有效磁盘读和请求。所有运行时临时目录固定到当前用户 `.hermes/cache/scratch`。这些证据仍不替代主代理的独占 Gradle、APK、Compose 或设备验收。
