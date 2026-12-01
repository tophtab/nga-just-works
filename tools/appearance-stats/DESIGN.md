# 最小实现审查（本地轨道）

来源：`.hermes/plans/2026-12-01-appearance-statistics.md`、根 `AGENTS.md`、Trellis workflow、network-foundation、android-quality、Miuix appearance contract，以及 Cloudflare 官方 Access / D1 prepared statements / RateLimit / multipart upload 文档。

## 审查结论与边界

- 一个 `src/index.mjs` ES module，Web Crypto HMAC、D1 单表原子 UPSERT、SQL 聚合、内嵌中文 HTML/CSS/JS；不引入框架、JWT 库、CDN、原始身份展示或管理写接口。
- Access 只保护 `/admin` 和其全部子路径，Worker 只信任运行时 `ctx.access`，不要求 getIdentity/email（兼容 aud-only 和 Access 新鉴权的临时 service-token context）；不读取客户端 Access header/email。直接返回 HTML，不配 Static Assets（官方文档提示其内部 router 不传 `ctx.access`）。唯一 owner 的 allow 策略由主代理管理；live 验证的短期 token/policy 必须 finally 删除并读回恢复 owner-only。
- 写入顺序：方法/路径 → Content-Type/编码/512 字节流式上限/严格 JSON → 必需绑定 → 全局写预算 → HMAC → 安装限流 → prepared UPSERT。无效正文不消耗 D1 或限流预算；无绑定、限流失败、数据库失败均关闭路径。
- 更高 sequence 才更新最后接收时间；相同/旧 sequence 空 204。撤回保留 nullable appearance tombstone，重开只能用更高 sequence。统计只取一行聚合，固定服务端 30 天 cutoff。
- 当前账号 Cron 额度已满，不新增定时触发或改套餐。认证 stats 读取时以参数化 DELETE 清理 `last_seen < now - 30d`，没有看板访问时物理数据可能更晚删除。这同时删除过期 tombstone；因此无限期抗重放与 30 天全行删除不可兼得，序号防迟到只在行保留时成立。公开随机 ID 本来也可伪造，不宣称真实人数或防作弊。
- 仅新增本目录文件；不改 Android、不运行 Gradle/ADB/设备/WSL、不操作远端 Cloudflare、不 commit/push。`deploy.py` 保留给主代理，子代理不创建/修改。

## 逐片 TDD

1. RED：报告成功并只存 HMAC → GREEN：严格输入、真实 SQLite 单表首次写入。
2. RED：重复/旧序号时间不变、切换唯一计数 → GREEN：UPSERT sequence 条件、聚合。
3. RED：撤回、迟到不复活、重开 → GREEN：共享序号 tombstone 写入。
4. RED：过期查询排除、cron 精确删除 → GREEN：cutoff 与清理。
5. RED：Access/伪造头、限流/绑定/DB fail-closed → GREEN：路由保护与错误处理。
6. RED：中文看板、0 样本、恶意 HTML、安全 CSP → GREEN：内嵌页面与浏览器脚本。
7. 全套真实 `node:test` + `node:sqlite`，保留逐片 RED/GREEN 日志；本地测试不冒称 Cloudflare live 验证。

## 交接门禁

主代理独立审查后，使用 REST 创建新增 Worker/D1/Access/RateLimit。精确读回 bindings、secret 名称、观测关闭、owner policy、无 Cron 与公开域；再做未鉴权/伪造头拦截和真实随机 fixture 写入/切换/撤回/统计/精确清理验证。任何一项失败不得宣称上线完成。
