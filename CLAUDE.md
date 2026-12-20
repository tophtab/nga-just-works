# NGA Just Works — Engineering Guidelines

全仓采用 **100% Kotlin + Jetpack Compose + Coroutines**（Classic Material3 与 Miuix 双外观）。常用校验命令：

- 单元测试：`./gradlew testDebugUnitTest`
- 编译与仪表测试编译：`./gradlew :nga_phone_base_3.0:assembleDebug :nga_phone_base_3.0:compileDebugAndroidTestKotlin`

## 1. 精简代码体积

- **先复用再新建**：修改前先检索现有组件、工具与状态模型，避免复制相似实现。
- **双外观共享业务**：Classic 与 Miuix 共享 ViewModel、状态映射、分页/交互逻辑，仅在最终渲染外壳分叉。
- **控制单文件规模**：新文件与重构文件尽量控制在 ~400 行内；职责耦合紧密的小文件直接合并，避免为几行数据或单一常量拆出大量碎片文件。
- **零死代码与零兼容壳**：不保留“以后可能用到”的未调用类/方法、废弃 HTML/WebView 路径或空壳转发层；删功能时同步删掉其附属工具与测试。
- **用 Kotlin 标准库替代手写循环**：优先使用集合操作符、作用域函数、`substringBefore`/`substringAfter` 等惯用写法。

## 2. 少写防御性样板

- **内部边界默认非空**：Kotlin 内部函数与主构造函数直接使用非空类型，不在内部层重复写 `if (x == null) return`、`init { requireNotNull(...) }` 或无意义的 `?: return`。
- **异常在真实边界处理**：仅在网络、磁盘 I/O 或不可信外部数据解析处捕获具体异常；拒绝静默空 `catch` 与无理由的宽泛 `catch (Throwable)`。
- **协程统一结果封装**：使用 `suspendRunCatching` 自动透传 `CancellationException`，禁止在各处手写重复的 `catch (e: CancellationException) { throw e }` 样板。
- **禁止过度本地防御**：对应用私有目录（`cacheDir`/`filesDir`）和内部状态不做重复 symlink/canonical/double-check 校验；不要把 `suspend` 函数再通过回调接口（`OnHttpCallBack` 等）来回桥接。
- **禁止 Java 互操作残留**：纯 Kotlin 仓不再新增 `@JvmStatic`、`@JvmOverloads`、`java.util.function.*` 或 `m` 前缀字段；`@JvmField` 仅用于序列化/反射明确需要的 DTO 字段。

## 3. 控制测试篇幅

- **只测真实行为，拒绝源码扫描测试**：禁止新增读取 `.kt`/`.java` 源码做字符串/正则匹配的 `*ContractTest*`，禁止新增离线 `.py`/`.sh` 校验脚本。
- **纯 Kotlin + 紧凑表达**：测试统一使用 Kotlin；多边界场景用数据驱动循环（`listOf(...).forEach`）而非复制整段 `@Test` 模板。
- **复用共享夹具**：协程调度、Fake Repository 与常用数据构造集中在公共测试辅助文件中复用，不在每个测试文件重复定义 `drain()` / `runVmTest()` / `fakeRepository()`。
- **测试篇幅与变更成比例**：聚焦关键业务不变量、解析边界与状态机流转；不为简单 data class、纯透传或内部实现细节堆砌长篇测试，单个测试文件尽量控制在 250 行以内。
