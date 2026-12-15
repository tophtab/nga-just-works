# 回复头缺少引用正文：隔离回归

在工作树根目录运行。使用已有 JDK17+（必要时先把 `JAVA_HOME` 指向本机现有 JDK），不安装依赖，不运行 Gradle：

```sh
python3 nga_phone_base_3.0/src/test/reply_context/run_offline.py
python3 nga_phone_base_3.0/src/test/reply_context/run_boundary.py
python3 nga_phone_base_3.0/src/test/reply_context/run_presenter.py
python3 nga_phone_base_3.0/src/test/reply_context/test_wiring.py
git diff --check
```

`run_presenter.py` 依赖前一步生成的 `build/reply-context/boundary-classes`。Boundary 使用已有 Gradle 缓存中的 Fastjson2 `2.0.59.android8` 和 Commons IO `2.16.1`，不联网获取。生成源码、classes 和 JSON 证据均在本树 `build/reply-context/`。

- `run_offline.py`：真实 feature Java 解析/呈现/协调器，验证原页优先、同 PID 去重、一个缓存批次、3 个串行网络目标硬上限、暂停/恢复、失效回调、无数据、不递归、原 HTML/链接/图片列表不变。含长畸形元数据的栈溢出回归。
- `run_boundary.py`：编译真实 feature renderer/cache 桥、真实 `ThreadRowInfo` / `ThreadData` / `ThreadPageInfo`、实际 Basic/Image/Album/Emoticon/Metadata 解码器与 `NgaImageHost`。Android/设置、缓存存储/回放、vote/dice 是明示的私有边界 fixture；不声称验证真实磁盘格式、HTTP 或完整核心渲染。
- `run_presenter.py`：从真实 Presenter 提取 feature 方法体原样编译执行；真实 DTO、decoder、coordinator 配合隔离的 Rx/账号/模型交付边界。验证固定当前源/账号的一次精确 PID operation、旧账号/世代回调、错误 owner、响应外行、缺失行 TID 只用响应上下文、离线和后台零 HTTP。
- `test_wiring.py`：小范围连接点回归，检查 Fragment → Presenter → Adapter 的单一显示层正文路径、现有缓存 API/正文 decoder、禁止正文写回或新账号重试。

## 入口及边界

`ArticleListAdapter.onBindContentView` 调用 provider，经 `ArticleListPresenter.getReplyContext` 只为实际绑定行补直接父目标。完整开头回复头或无正文的 metadata quote 才参与；明确已有 quote 内容、非法/缺失目标、自回复、被屏蔽/不完整源均不补。由原页唯一 TID/PID 优先，随后在当前 owner 的明确布局内最多读取 4 个已有缓存页，最后复用 `ArticleListModel.loadScopedPage` 当前源、固定账号的单个 PID 窗口。父楼自身引用不再请求。未知 legacy owner/未知缓存布局不会触发全帖扫描；legacy 读帖若已走另一个账号重试，响应排除标记随原对象 handoff 保留，禁止与当前账号的外部补全混用。

补全正文与原有回复头共用一张卡片。作者、时间和跳转链接保留，自己的回复在卡片外。没有可复用的回复头时，才以「原帖」或「原回复」标注来源。只改显示副本，真实 `content`、已有格式化 HTML、编辑器 prefix、原链接和缓存文件保持不变。图片预览使用副本。成功只刷新当前响应内相关行的正文 payload，RecyclerView 通知由 Fragment post 后执行。

所有测试中的 PID/正文都是显式合成 fixture，**不是** tid `48095149` page 2 第 29 楼的已抓取样本。本树没有那一原始响应；没有联网账号或操作设备。完整 Gradle 构建、w13 解析整合和真实帖子/经典/Miuix 设备验收由主代理完成。
