# w19 多图正文工作量回归

`run_boundary_tests.py` 原样编译当前 `ArticleBodyViews`、`LocalWebView`、两个正文 DTO 和通用 `WebViewEx`，执行既有资源 owner 测试及本地多图回归。Android framework、页面 client、配置和日志是记录边界；Kotlin 分页/楼层模型与不变 DTO 依赖借用可用的 b4adf230 构建，执行前校验依赖源码一致，证据保存 class/JAR SHA-256。

```sh
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
python3 nga_phone_base_3.0/src/test/nativefixtures/article-body-work/run_boundary_tests.py --label current

# 实际 HEAD 的对照，而非重写一份旧实现
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
python3 nga_phone_base_3.0/src/test/nativefixtures/article-body-work/run_boundary_tests.py --baseline --label baseline
```

所有生成文件只在本工作树 `.temp/article-body-work/<label>/`，不启动 Gradle、ADB、网络或真实账号。可用 `NGA_BODY_DEPENDENCY_ROOT` 指定同基线的既有构建；依赖缺失/源码不符明确失败，不下载、不编造结果。

## 计量口径

- `create`：实际供应器创建的正文对象；`reuse`：已创建对象再次取回。
- `forwardedLoads`：真实 `LocalWebView` 去重分支之后转交平台边界的次数，**不是** Android 的实际完成加载或像素证据。
- `release`/`live`：释放回调中销毁次数 / 创建减释放；重复 clear 不应重复释放。
- `duplicateDebugCalls`：每个未变化正文重绑导致的冗余诊断调用。保持现有 HTML 去重与生命周期，不以改缓存、禁图片或每次滚出销毁换取计数下降。

真实 WebView 的页面开始、完成、DOM、晚图及阅读位置验收需要 Android instrumentation；主代理整合后统一编译/运行，host GREEN 不能替代设备结果。
