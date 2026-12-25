# NGA 统计（Worker + D1）

管理入口：`https://nga.fluidcrystal.net/admin`。原 `nga-appearance-stats.ghr0229.workers.dev` 继续提供公开匿名上报和受保护的管理页。只允许 Cloudflare Access 原账户所有者访问 `/admin` 及其子路径；不依赖客户端伪造的身份头。公开上报没有 NGA 账号、设备型号、IP、UA 或客户端时间。

## 客户端与看板

统计协议对齐上游 7.0.3（`0c7f65c4`）。本轮比对确认 7.0.0 至 7.0.3 的统计调用、配置取值及偏好枚举未变化；不覆盖工作区已有 UI 改动。此前仓库统计源码落后于线上：本轮从正在运行的 Worker 恢复每日历史和独立图表，再追加功能，没有用旧本地源码覆盖线上能力。

- Android 支持 `classic`、`expressive`、`miuix`；修复 Expressive 被文件存储和 HTTP 校验拒绝的问题。保留原安装 ID、单调序号、noBackupFilesDir、v1/v2/v3 文件格式及旧撤回协议。
- 兼容无 details、五字段 details、当前九字段 details。新增安装不增加任何客户端信息，首次日期来自服务端。
- 保留既有活跃安装、外观和九个维度：应用版本、底栏、平板模式、分栏、首页布局、预测返回手势、自动清除缓存、板块栏、自动检查更新。外观单独展示经典 / Expressive / Miuix。
- 安装概览、外观、应用版本、底栏样式各一张卡片；平板模式、分栏和首页布局合并为「设备与布局」，其余四项合并为「功能设置」。共 6 张卡片、11 个独立指标。每项可切换存量/新增、七天/三十天、柱状图/线形图。切换组内指标或刷新时保留各自选择，重新打开默认显示存量、七天、柱状图。

## 存量与新增的口径

- 存量汇总取近 30 天活跃安装的最近一次上报配置。存量日趋势只统计当日实际有上报的安装，同一天多次上报取最后一次；没有观测的日期留空。七天/三十天切换仅改变存量趋势的展示范围。
- 新增汇总取所选 7 或 30 个北京时间自然日内第一次被服务端接收的安装。各项分布保留首次上报时的配置，切换外观或升级不会改写。只有首次日期、没有首次配置的旧记录归入「未知」。

**每日新增安装 = 该匿名安装第一次被服务端成功接收上报的日期（北京时间）。** 不是下载量、账号人数或应用商店安装量。

- 新行 `first_seen` 写服务端接收时间。更高序号、重试、同日/跨日上报、升级或切换外观都不改变它。
- 迁移时既有安装 `first_seen=0`，表示未知；不把其最近活跃时间当安装时间、不补造历史。新功能上线前的日子零值仅表示没有记录到新增。
- 撤回清除历史和首次时间；重新加入不再生成首次时间。超过 30 天未上报的物理行仍按既有策略清理；清理后同一安装重新出现可能再次算首次记录。这是有限保留期的边界，不承诺终身去重。
- 当前版本仍在有效活跃窗口内的首次记录进入日统计。新安装曲线缺口补零；已有活跃/维度日图未观测日期仍留空。

## 协议与 API

`POST /v1/appearance` 根字段严格为 `installation_id`（小写 UUIDv4）、`sequence`（1…JS MAX_SAFE_INTEGER）、`appearance`（上述三值），可带完整 `details`。`POST /v1/opt-out` 严格只有 ID 和 sequence。JSON UTF-8 流式累计最多 512 字节；重复键、额外/部分字段、无效组合拒绝。成功空 204；相同/旧序号不刷新时间或覆盖历史。保持原限流、no-store、通用错误、不记录原始标识的边界。

| details 字段 | 值 |
|---|---|
| version | ASCII `[A-Za-z0-9._+-]{1,64}`，保留原字符串 |
| bottom_bar | Miuix: classic / floating / os4 / liquid；其余外观 not_applicable |
| tablet_mode | phone / tablet |
| tablet_split | enabled / disabled；手机 not_applicable |
| home_layout | fill / compact；手机 not_applicable |
| predictive_back | enabled / disabled |
| auto_clear_cache | 0 / 50 / 100 / 200（MB） |
| board_tabs | enabled / disabled |
| auto_check_updates | enabled / disabled |

后四项必须同时存在或同时省略；省略存 NULL。未知和 not_applicable 分开，版本字面值 unknown 不等于未知桶。

`GET /admin/api/stats` 返回 window_days、as_of、total、classic、expressive、miuix、九个 `{key,count}[]` 分布，以及 `daily_new_install_window_days=30`、`daily_new_installs=[{date,count},…]`（最近30个北京时间自然日，含今天）。加 `?days=7` 或 `?days=30` 时新增 time_zone、history_days、daily；同时新增安装序列取对应天数。daily 条目未观测为 `{date,observed:false}`，已观测为日期、observed、当天总数/三外观/九分布。汇总窗口仍为30天。

`cohorts.stock` 为存量汇总，`cohorts.new` 为新增汇总；指定 `days` 时，`daily_new_profiles` 是按首次上报日期拆分的外观与配置分布，`appearance_unknown` 表示缺少首次外观的数量。旧的顶层存量字段和 `daily_new_installs` 保持兼容。

同一次 D1 batch 事务读取汇总、新增和可选历史，避免混合快照。聚合验证安全整数、总量、分布、窗口组数完整性，错误不伪造零。只返回聚合，不导出安装级明细。

## 数据迁移与回滚

1. `0001_appearance.sql`、`0002_dimensions.sql` 原文件不变。
2. `0003_daily_history.sql` 恢复线上已有的四设置列和 daily_history；本轮通过 sqlite_master 精确匹配确认，线上不能盲重放。
3. `0004_expressive_new_installs.sql` 只加 nullable ui_style 和默认0的 first_seen。原表 appearance CHECK 保持不变：Expressive 落原 family classic + ui_style=expressive；汇总用 COALESCE(ui_style,appearance)，每日数组第一项保存真实外观。不重建表、不丢原行/索引/历史。
4. `0005_first_profile.sql` 增加首次上报数组 `first_profile`，不使用最新配置补历史；撤回或超出保留窗口时清除。
5. `0006_navigation_style.sql` 新增 `navigation_style` 保存 `liquid`，其他样式沿用 `bottom_bar_style`。两列按上报同时替换，避免切换后保留旧样式。先完成迁移再更新读写这些列的 Worker。
6. 增量部署逐语句写私有 intent，记录迁移哈希、前后 schema；丢响应时读回决定是否继续，不盲重试 ALTER。
7. 更新 Worker 使用 `keep_bindings:[secret_text]` 保留原 IDENTITY_SALT，不上传替换盐，避免重新哈希/双计。D1、RateLimit namespace、两个管理域名和 Access 策略均保留。
8. 回滚只恢复升级前 Worker 模块及同一绑定。新增列可留存，旧代码忽略；不通过 DROP COLUMN 回滚用户数据。旧 Worker 可能不识别 `liquid` 的上报或日历史，回滚前须核对目标版本兼容性。

当前不新增 Cron：认证读取统计时按 last_seen 清理30天过期行，同时裁剪旧日历史；无看板访问时物理清理可能延后。不是永久安装总数，也不是反作弊人数。

## 本地验证

```sh
cd tools/appearance-stats
npm test
npm run check
cd ../..
python3 -B -m unittest discover -s tools/appearance-stats -p 'test_*.py'
./gradlew :nga_phone_base_3.0:testDebugUnitTest --tests 'gov.anzong.androidnga.appearance.stats.*'
```

Node 用真实 node:sqlite 执行生产 SQL；页面控制器在 VM 执行实际脚本，不等于浏览器或 Cloudflare 验收。Android JVM 测试不等于 APK 已安装或用户设备已上报。

## 部署与真实验收

`deploy.py` 维护0600资源 manifest；缺失不能按名字重建。先读回 exact Worker marker/tag/etag/active version、D1 schema、Access、域名和绑定，恢复受限记录；保存上一版源模块和 schema 再升级。本轮证据在 `.hermes/evidence/appearance-stats-latest/`，部署状态以该目录实际结果为准。

`live_verify.py --run --dimensions` 创建15分钟、仅目标应用有效的临时 service token/policy，使用预登记随机 fixture 验证三外观、首次/重试/切换/撤回/重开、历史与每个分布。管理/健康 GET 用真实固定工具标识；报告 POST 无 UA，保持 Android wire。finally 精确删本轮 fixture，回读数量/全部分布/新增计数恢复、临时资源不存在、原 owner-only 策略恢复。创建/删除响应丢失时按私有 intent 和完整分页恢复，不重复创建或宣称假清理。

不得擅自修改套餐、无关 Worker、Access、DNS、Tunnel 或限流额度。
