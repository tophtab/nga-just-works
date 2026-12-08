# NGA 匿名外观统计（Worker + D1）

固定公网入口：`https://nga-appearance-stats.ghr0229.workers.dev`。

一个原生 ES module、一个 D1 表、一页中文看板，无框架、构建步骤、第三方依赖、CDN 或客户端追踪。Android 在首次有效进入前台时自动匿名上报，没有统计开关或设置说明；旧版已关闭状态也会在前台迁移为上报，保留同一安装标识并递增序号。`deploy.py` 管理本任务独立资源；`live_verify.py --run` 执行带精确清理的真实验收。实际部署状态以 `.hermes/evidence/appearance-statistics/` 的最终验收报告为准，不能把本地 SQLite 测试当作生产验证。

## 本轮五维扩展（仅本地，尚未部署）

新增应用版本、底栏样式、平板模式、平板分栏设置、首页布局分布。证据在 `.hermes/evidence/appearance-stats-dimensions-20261207/worker-local/`，包含真实 Node/SQLite RED-GREEN TAP 与源文件 SHA-256。此轮子任务没有远端迁移、部署、API 请求或设备验收；下节为此前无 `details` 版本的历史线上验收，不代表这五个新维度已上线。

## 此前版本的真实验收与传播等待

`python3 -B tools/appearance-stats/live_verify.py --run` 已在当前 Worker/D1/Access 完整验证：匿名管理访问被重定向登录、临时授权后真实 HTML/CSP 与统计 API 返回 200、公开上报返回空 204、重复不双计、切组、撤回、迟到与重开行为一致。每轮精确删除 fixture、临时策略和 token，最终 owner-only policy 与原计数读回恢复。最终报告为 `.hermes/evidence/appearance-statistics/live-verification.json` 与 `remote-final-readback.json`。

- `workers.dev` 会在 Worker 执行前以 BIC 1010 拦截 Python 默认 UA。验收脚本仅管理/健康 GET 使用固定工具标识，不伪装浏览器；报告 POST 清除默认 UA，匹配 Android wire 合同，不增加设备或用户数据。
- 新开启路由的 404/1042、新 Access 策略的 302/303 仅允许有界传播等待。最终必须是 `200 healthy` / 正确 200 JSON，不能把登录页面或重定向算成功。
- 客户端源码已通过全量门禁，但未安装到设备或发布正式 APK；此结果不代表旧版本已能产生上报。新的客户端源码改为前台自动上报；只有包含此改动的新 APK 才会生效，不能把源码验收当作已安装或发布。看板源文案同步改为活跃安装口径，但本轮未重新部署 Worker，线上页面仍是此前版本。

## 文件与本地验证

- **上传入口：`src/index.mjs`**，HTML/CSS/浏览器脚本均在同一个模块内，不能挂 Static Assets。
- **D1 migrations：`migrations/0001_appearance.sql`** 原字节不变、可重复执行 `CREATE … IF NOT EXISTS`；新增 `0002_dimensions.sql` 在其后执行一次，仅追加五个 nullable 列及值约束，无默认值/回填。重试前必须逐列读回 schema，不盲重放 `ALTER TABLE ADD COLUMN`。
- 新 Worker 部署前必须先完成 `0002`，否则业务读写 fail-closed 503；`healthz` 仍仅校验绑定，不证明新 schema 就绪。迁移与远端读回由主代理负责。
- `test/local-d1.mjs`：Node 26 `node:sqlite` 的真实内存 SQLite 适配 D1 `prepare/bind/run/first/all`，每个新 fixture 顺序应用两份迁移。不是假 SQL、不是 Cloudflare D1 live。
- `test/*.test.mjs`：协议、序号/撤回、统计、鉴权、fail-closed、SQL 约束/注入、页面控制器安全测试。
- `evidence/*-red.tap` / `*-green.tap`：真实分片 RED/GREEN 输出；`DESIGN.md`：最小方案审查与保留期限制。
- `deploy.py`、`test_deploy.py`：Python stdlib REST 部署与安全契约测试。部署显式传 `--entry src/index.mjs`，命令参数以 `python3 deploy.py --help` 为准。
- `live_verify.py`、`test_live_verify.py`：显式 `--run` 才创建线上 fixture；提前以 0600 pending intent 记录唯一临时资源名称，响应丢失也按名称与完整分页列表清理。存在未清理 intent 时拒绝开启新轮，清理无法证实就报告失败，不把内存无 ID 当作资源不存在。
- Python 本地验证：仓库根目录运行 `python3 -B -m unittest discover -s tools/appearance-stats -p 'test_*.py' -v`。

在本目录、Node 26+ 下运行（无需 `npm install` / Wrangler）：

```sh
node --version
npm test
npm run check
```

`npm test` 只跑 `test/*.test.mjs`，不包含主代理的 Python 测试。浏览器控制器测试在 `node:vm` 内执行真实页面 JS，其中一项接入真实 Worker + SQLite；DOM、限流和 Access 对象是明确的本地边界替身，并非浏览器视觉验收、Cloudflare 鉴权或多 POP 限流验证。

## 固定协议

仅使用 JSON UTF-8（`Content-Type: application/json`，可带 `charset=utf-8`）；不支持压缩正文。包括空白在内最多 **512 字节**，流式累计；虚报 `Content-Length` 不绕过上限。严格字段集，重复字段（含转义字段名）也拒绝，不接受客户端时间、IP、UA、NGA 账号或额外字段。

| 方法 / 路径 | 请求或响应 |
| --- | --- |
| `POST /v1/appearance` | v1 `{installation_id, sequence, appearance}`；可选 v2 `details` 必须是下述完整五字段对象。外观仅 `classic` / `miuix` |
| `POST /v1/opt-out` | `{installation_id, sequence}`；为旧客户端保留的兼容协议，撤回仍写 tombstone；新版自动上报客户端不再调用 |
| `GET /admin`、`GET /admin/` | 仅 `ctx.access` 已建立时返回中文看板 |
| `GET /admin/api/stats` | 仅 `ctx.access` 已建立时返回下列唯一聚合对象 |
| `GET /` | 相对地址 `302 Location: /admin` |
| `GET /healthz` | 配置绑定存在时仅文本 `healthy`，不查/返回数量；不是 D1 就绪探针 |

`details` 没有独立协议号，沿用 `/v1/appearance`。根对象只允许旧三字段，或旧三字段加精确键 `details`；不接受 `metadata` 别名、部分字段、额外字段、数组或 null。撤回仍严格只有旧两个字段，绝不接受 `details`。

| `details` 字段 | 允许值与含义 |
| --- | --- |
| `version` | 原样 ASCII `[A-Za-z0-9._+-]{1,64}`，拒绝空白/控制字符/Unicode；不采集 versionCode |
| `bottom_bar` | `miuix`：`classic` / `floating` / `os4`；经典外观：`not_applicable`。为生效的底栏样式配置，平板侧栏不改变此口径 |
| `tablet_mode` | `phone` / `tablet`，不采集屏幕尺寸或设备型号 |
| `tablet_split` | 平板：`enabled` / `disabled`，表示设置是否启用，不是当前方向是否正在分栏；手机：`not_applicable` |
| `home_layout` | 平板：`fill` / `compact`；手机：`not_applicable` |

`installation_id` 必须是小写 RFC 4122 UUIDv4（version=4、variant=8/9/a/b）。`sequence` 是 1…9007199254740991 的 JS safe integer，两个写入端点共用同一单调序列。有效写入返回空 `204`；相同或旧序号在预算允许时同样返回 `204`，但不刷新服务器 `last_seen`。限流返回 `429` + `Retry-After: 60`；客户端应保留待发事件并退避。无效正文 `400`，超长 `413`，类型不符 `415`，方法不符 `405`，未知路由 `404`，无 Access `403`，绑定/限流服务/数据库不可用 `503`。所有错误不回显入参或底层错误。

统计 API 固定返回且仅返回：

```json
{
  "window_days": 30,
  "as_of": "2026-12-01T00:00:00.000Z",
  "total": 0,
  "classic": 0,
  "miuix": 0,
  "versions": [{"key": null, "count": 0}],
  "bottom_bar": [{"key": "classic", "count": 0}, {"key": "floating", "count": 0}, {"key": "os4", "count": 0}, {"key": "not_applicable", "count": 0}, {"key": null, "count": 0}],
  "tablet_mode": [{"key": "phone", "count": 0}, {"key": "tablet", "count": 0}, {"key": null, "count": 0}],
  "tablet_split": [{"key": "enabled", "count": 0}, {"key": "disabled", "count": 0}, {"key": "not_applicable", "count": 0}, {"key": null, "count": 0}],
  "home_layout": [{"key": "fill", "count": 0}, {"key": "compact", "count": 0}, {"key": "not_applicable", "count": 0}, {"key": null, "count": 0}]
}
```

上面是格式示例，不是线上查询结果。`as_of` 为该请求查询前的服务器 ISO 8601 时间；数据库时间列是服务器 epoch 毫秒。不接受客户端时间。固定 `last_seen >= now - 30d AND opted_out = 0`。一条 SQL 按外观与五列联合 `GROUP BY`，同时用 window `SUM(COUNT(*)) OVER ()` / `COUNT(*) OVER ()` 声明本快照总安装数和分组数，再由 JS 归约全部分布。不先读总数再独立查询维度，避免并发混合快照；不读安装 ID/HMAC、不导出联合分组或安装明细。

五个分布一致使用 `{key, count}[]`；`key: null` 唯一表示未知，`not_applicable` 是独立的已知枚举。合法版本字符串 `unknown` / `__proto__` 与未知不冲突。`versions` 列出窗口内实际出现的原版本字符串（ASCII 升序）及末尾未知项；其余分布保持上例枚举顺序，零值和未知项始终保留。每个分布总和都等于 `total`，页面全部百分比亦用 `total` 作分母，包含未知与不适用，不偷偷改用平板分母。

分组 count 必须是正 safe integer；输出 count/total 是 0…9007199254740991 的 safe integer。结果类型错误、部分/交叉无效元数据、重复分组、不安全整数、声明分组数/总数与完整归约不一致均返回通用 503，不能伪造零统计。没有 SQL `LIMIT`、版本 top-N 或样本上限；提供方返回部分分组时按同快照声明值拒绝输出。保留原正文 **512 字节** 上限、限流/鉴权/路由/错误与 no-store 合同；64 字符版本的完整 v2 请求可在原上限内发送。

## 数据与隐私语义

唯一表 `installations`：

```text
id_hash TEXT PRIMARY KEY NOT NULL     // HMAC-SHA256(lowercase UUID, IDENTITY_SALT)，64 位小写 hex
appearance TEXT NULL                 // classic / miuix；撤回必须 NULL
sequence INTEGER NOT NULL            // 1…MAX_SAFE_INTEGER
last_seen INTEGER NOT NULL           // 服务端 epoch ms
opted_out INTEGER NOT NULL           // 0 / 1
version_name TEXT NULL               // details.version，未知 NULL
bottom_bar_style TEXT NULL           // classic / floating / os4 / not_applicable
tablet_mode TEXT NULL                // phone / tablet
tablet_split TEXT NULL               // enabled / disabled / not_applicable
home_layout TEXT NULL                // fill / compact / not_applicable
```

CHECK 约束防止无效外观、无效序号、撤回外观非空；`last_seen` 有索引。所有入库值和 cutoff 都经 prepared statement `.bind()`，没有字符串插值 SQL。

UPSERT 是一个 SQL 原子语句，`WHERE excluded.sequence > installations.sequence`；不先 SELECT 再 UPDATE。外观或仅配置变化仍是一行、一份计数。五列与外观/sequence/last_seen/opted_out 在同一个 UPSERT 中全部原子替换；更高序号的 v1 无 details 写入五个 NULL，绝不沿用旧画像或回填默认值；opt-out 同样清空五列，只留下原 tombstone 状态。重复/迟到不能刷新 last_seen 或任何配置。只有当前逻辑安装状态，不新增画像历史表或设备/账号信息。更高序号的撤回立即不计数；其后相同/更旧报告不复活。更高序号重新上报才恢复。

**当前部署不使用 Cron Trigger。** 免费账号的 5 个 Cron 名额已用满，未升级套餐或接管现有服务。每次成功认证读取 `/admin/api/stats` 时删除 `last_seen < now - 30d` 的全部行（含 tombstone），精确边界保留。因此：

- 查询始终是严格 30 天窗口。没有看板访问时物理过期行可能继续保留，直到下次读取；不承诺每日物理删除。D1 平台备份/Time Travel 不受本条 SQL 的即时删除承诺覆盖。
- **tombstone 清理后无法永久阻止旧报告复活。** 30 天全行删除与无限期序号记忆不可同时成立。客户端必须撤回时取消未发报告、串行发送、持久化单调序号；本系统仅保证行仍保留时迟到不复活。
- 统计单位是近 30 天成功上报的活跃安装，不是真实用户、总安装量或反作弊人数。公众随机 ID 可伪造/轮换；公开写接口不带“共享客户端 API key”伪装管理鉴权。
- Worker 不存原始安装 ID、IP、UA、NGA 身份，不读 Access identity/email、不请求画像、不打印请求或底层错误。Cloudflare 自身 Access 审计、网络处理、备份等平台能力不等于应用私自存这些字段。

## 部署 metadata 与绑定契约

以下是 REST multipart **示意模板，不含真实资源 ID 或 secret**。主代理 `deploy.py` 负责创建仅本任务的资源并填入；同一部署反复上传必须复用原有 secret、D1、RateLimit namespaces，不能每次新建。

```json
{
  "main_module": "index.mjs",
  "compatibility_date": "2026-12-01",
  "compatibility_flags": [],
  "logpush": false,
  "observability": {
    "enabled": false,
    "logs": { "enabled": false, "invocation_logs": false },
    "traces": { "enabled": false }
  },
  "bindings": [
    { "type": "d1", "name": "DB", "id": "<D1_DATABASE_ID>" },
    { "type": "secret_text", "name": "IDENTITY_SALT", "text": "<PERSISTED_RANDOM_SECRET>" },
    { "type": "ratelimit", "name": "INSTALL_LIMITER", "namespace_id": "<INSTALL_NAMESPACE_ID>", "simple": { "limit": 6, "period": 60 } },
    { "type": "ratelimit", "name": "WRITE_LIMITER", "namespace_id": "<WRITE_NAMESPACE_ID>", "simple": { "limit": 600, "period": 60 } }
  ]
}
```

- 上传 `PUT /accounts/{account_id}/workers/scripts/nga-appearance-stats`：multipart 的 `metadata` 为 JSON，代码 part 名与 `main_module` 完全一致、内容来自 `src/index.mjs`，`Content-Type: application/javascript+module`。`main_module` 是上传 part 名，不是必须为仓库相对路径。
- `DB` 必须为单独新建的 D1 UUID，按 REST binding 字段 `id` 填入（Wrangler TOML/JSON 里的 `database_id` 不要照抄到 REST）。创建后通过 D1 REST query 执行完整 migration；读回 `sqlite_master` / `PRAGMA table_info` 与索引确认。
- `IDENTITY_SALT` 必须为 secret_text，建议生成 **32 随机字节以上**并以 hex/base64 字符串保存，Worker 要求 UTF-8 至少 32 字节且非纯空白。Secret 不落库、代码、日志或公开 state manifest。可由上传 metadata 初次设置或独立 Worker secrets REST 设置；更新时使用相同 secret，或明确 `keep_bindings: ["secret_text"]` 保留。**旋转 secret 会改变全部哈希：原行不能自动迁移、旧/新行可能重复计数、tombstone 不再关联。不得当普通升级步骤。**
- 两个 RateLimit `namespace_id` 都是账户内唯一、互不相同的数值字符串；不得复用现有服务 namespace。`INSTALL_LIMITER` 对 HMAC key 限 6/60 秒，`WRITE_LIMITER` 对固定 `all-writes` key 限 600/60 秒（可按用量复核）。阈值在 metadata，不在应用内存 Map 中。
- 顺序为正文验证 → 必需绑定 → 全局预算 → HMAC → 安装预算 → 一次 D1 UPSERT。无效正文不会消耗 D1 或预算；全局拒绝不再执行 HMAC/安装预算/D1。全部业务成功路径和 healthz 对缺绑定均 `503`，不偷偷绕过。
- Cloudflare Rate Limiting 是**每 POP 独立、近似且更新非强一致**，不是跨 POP 严格全局配额，也不能证明防刷/防作弊。应用的“全局”仅指同一 POP 的所有安装共用 key。大规模恶意流量仍需另行授权的边缘防护/预算策略，不能承诺 D1 绝对上界。
- 不创建 Cron Trigger，`GET /accounts/{account_id}/workers/scripts/nga-appearance-stats/schedules` 必须精确读回 `schedules: []`。已保留并测试 `scheduled` 清理 handler 供未来显式启用，当前并不执行。不要为此修改现有服务的计划任务。
- 上传/设置明确写入 `observability.enabled=false`、logs/invocation logs=false、Logpush=false 和无 tail consumer；该账户支持 traces 时亦显式关闭。权威读回 `/script-settings` 可能将未配置且关闭的 observability/tail_consumers 表示为显式 `null`，这与缺字段不同；缺字段或任何开启的子系统一律拒绝。不要为本任务启用请求日志，不能改动其他服务的观测配置。
- 启用该 Worker 的 `workers.dev` 正式子域，**禁用 preview URLs**；不要新增其他公开 route 或 custom domain，不改账户全局设置。

## Cloudflare Access 安全边界

仅主代理新增 path-based self-hosted Access application，目标为 `nga-appearance-stats.ghr0229.workers.dev/admin`（需远端验证确实涵盖 `/admin`、`/admin/`、`/admin/api/stats` 及所有子路径）。只允许已确认唯一 owner 的精确 email，不用 Everyone、bypass、账号所有成员或应用共享 key。不改既有 Access app/全局策略。

Worker 自己还会先检查 `ctx.access`；未创建、意外移除/错配 Access 时也不泄露 HTML 或数量。**不解析或信任客户端 `Cf-Access-*` header、email、Cookie/Authorization 来自行放行，不引入 JWT 库。** 官方运行时负责建立该对象，Worker 不要求 `getIdentity()`、email、groups；WARP 的 aud-only context 和获 Access 策略批准的临时 service token 都可工作。只检查 runtime 对象不代替正确配置 owner-only Access policy。

不要套 Static Assets / Vite router；官方文档说明内部 router 不把 `ctx.access` 传给用户 Worker。也不要误用“整个 Worker 需 Access”把公开 `/v1/*`、`/healthz` 一起锁住。

页面仅同源 fetch `/admin/api/stats`、`credentials: same-origin`、`cache: no-store`、`redirect: error`；无跨域允许头。nonce CSP 限 script/style、无 unsafe-inline/eval、所有版本及动态文案用 textContent/createElement，使用原生响应式表格，不把版本插进 HTML 字符串。0 样本显示 0.0%，失败不伪造零，保留且明确标识上次成功结果；刷新时间用服务端 as_of，显示北京时间。

## 可重复部署、读回、live 验证与回滚

生产步骤由主代理负责；下列是执行/验收顺序，不是已完成的线上结果：

1. 先独立 review Worker/SQL/测试和主代理 Python 部署脚本；运行本地 Node 与 Python 全套测试。记录新建资源的账户/Worker/D1/Access app/policy/RateLimit namespace ID，绝不记录 secret 明文或 owner 私密信息到仓库。
2. 只创建/复用这些新资源；D1 先 migration，Access owner-only policy 先就绪，再上传 Worker + 明确 bindings/观测关闭、先核验禁用状态，再启用 workers.dev/禁 previews，读回无 Cron。部署重试必须读回现有 state/远端对象，不重建盐或命名空间。
3. 每次写入后读回精确资源：Worker settings/bindings（只核对 secret 名存在，不显示值）、模块 entry、D1 schema、cron、Access 精确目标/策略、workers.dev/preview 状态。验证 public healthz 不含统计；未鉴权/伪造头访问 admin 全路径不得拿到 HTML 或数量。
4. 若需要非交互已鉴权 live 验证，由主代理临时创建 **15 分钟** Access service token + **只挂到此新 app** 的 non_identity policy。客户端 headers 交给 Cloudflare Access 评估，Worker 不自行信任它们。成功或异常都必须 finally 删除临时 policy/token，并读回恢复唯一 owner policy；这不是常驻旁路。
5. 用 fresh UUID fixtures 验证：classic → miuix 不增长总数、同/旧序号不刷新时间、撤回即排除、旧 report 不复活、更高 seq 重新计数、0 样本/边界 cutoff；同一个安装一分钟内不要超过 6 次，否则等 Retry-After 后再验证，不把 429 冒称业务失败。已鉴权页面/API、CSP、伪造头拦截需线上实测。
6. 没有管理写接口。fixture 清理由主代理直接 D1 **参数化、按本轮 fixture HMAC 精确条件删除**，不 `DELETE` 全表、不展示/导出其他行；然后读回本轮 hash 不存在和聚合恢复。secret 不打印到命令日志。不要给应用加调试/清理端点。
7. 版本回滚：保留审查通过的上一个 module 内容、metadata 和相同 salt/DB/namespace，只回传旧代码；初始 migration 不破坏数据。先校验旧版兼容当前 schema；未来破坏式 migration 不能仅回滚代码冒称数据回滚。
8. 首次上线失败/完整撤销：只关闭/删除本任务 Worker 与其 cron/preview，删除本任务 Access policy/app/临时 token，最后按用户保留策略处理这个新 D1。完整删 D1 是不可恢复的业务数据操作，先确认 scope/备份。不触及其他 Worker/D1/Access/套餐。每一步再次读回精确 ID 证实生效，不以 REST 2xx 当完成。

## 官方依据

- [runtime `ctx.access` 与限制](https://developers.cloudflare.com/workers/configuration/cloudflare-access/)
- [Rate Limiting API：近似、每 location](https://developers.cloudflare.com/workers/runtime-apis/bindings/rate-limit/)
- [D1 prepared statements](https://developers.cloudflare.com/d1/worker-api/prepared-statements/)
- [REST multipart metadata](https://developers.cloudflare.com/workers/configuration/multipart-upload-metadata/)
- [Upload Worker API](https://developers.cloudflare.com/api/resources/workers/subresources/scripts/methods/update/)
- [Cron Triggers](https://developers.cloudflare.com/workers/configuration/cron-triggers/)
