# 编辑器引用卡离线回归

在仓库根目录执行：

```sh
python3 nga_phone_base_3.0/src/test/wysiwyg_editor/run_quote_regressions.py
```

总收据默认在 `~/.hermes/cache/scratch/nga-ux650-editor-quotes/result.json`；每套日志、源码 SHA、实际 span 绘制 PNG 位于同目录。需要现有 JDK 17、缓存 JUnit/Hamcrest/Commons IO 和 Android SDK 35，不下载依赖，不使用 Gradle、设备、发送、发帖或发布。

- `PostBody`、`PostFormatSpans.apply`、引用/元数据 span 的绘图方法使用生产源码。
- Android Editable/EditText/Paint/Canvas 使用明确的宿主 seam，Canvas 输出 Java2D PNG；媒体请求复用现有离线 Glide seam。
- 另用真实 `android.jar` 编译新增 Java 生产代码，验证 API 签名。
- 覆盖空 header/UID、嵌套同范围、跨行与行内引用、长作者与正文、主题切换、反向选区、源码/可视化切换、普通格式、classic owner、media/composing span 保留。
- UI chip 只绘制译词，不改字符或提交 BBCode；不获取、不自动写入父楼补全。

旧版差分复现（预期退出 1）：

```sh
python3 nga_phone_base_3.0/src/test/wysiwyg_editor/run_body_offline.py --baseline
python3 nga_phone_base_3.0/src/test/wysiwyg_editor/run_render_offline.py --baseline
```

基线使用固定提交的真实生产源码，仅补转调旧方法的 API 桥以让同一测试能运行。不要把宿主 PNG、Java API 编译当作 Android 原生断行、IME、设备或全量 APK 的验证；这些仍由集成 owner 执行获授权的门禁。
