# 记账本（安卓 APK 版）

本地多账号记账应用，无联网权限，数据全存手机本地。
包名 `com.kk.jizhangben`，minSdk 26（安卓 8.0+），单 Activity 原生 Java，无第三方依赖。

## 功能
- 首屏：净资产（余额−欠款）、总余额 / 总欠款 / 本月支出 / 本月收入
- 多账号：余额类（微信/支付宝/储蓄卡/现金）、信用类（花呗/京东白条/信用卡，记额度/已欠/账单日/还款日），可增删改、归档，一键补齐常用账号
- 记账：支出/收入选账号，余额自动扣减、信用自动加欠款；记账/还款/充话费/话费扣费和编辑账目都可自选时间（日期+时分选择器，默认当前时间，可补记过去任意时间），列表按发生时间倒序、跨年显示带年份
- 编辑/删除：账号（首页或账号页点开）、账目（点一条）、手机号均可编辑全部字段或删除；删账目自动回滚余额/欠款/话费，删账号/号码保留关联账目并显示「已删账号/已删号码」；删除后 7 秒内可撤销
- 账目筛选：关键词搜索、类型筛选、按月查看，筛选汇总与支出分类统计（Top 5）
- 提醒：首页提示 7 天内到期的信用账号还款日、3 天内话费扣费且余额不够；备份页提示上次导出时间
- 还款：从余额账号还到信用账号
- 转账：任意账号间互转（首页/账目页「转账」），选转出/转入账号（不能相同）、金额、手续费（每次手动填，默认 0；转出为花呗时突出提示）、时间、备注。手续费从金额里扣：转出扣金额（余额减余额、信用加欠款，如花呗转500欠款加500），转入到账金额-手续费（余额加余额、信用减欠款，超额欠款为负=溢缴款），手续费须小于金额；本金不计收支，手续费计入支出（分类「手续费」，含本月支出/趋势/分类占比/预算）；账目列表显示转出→转入与手续费，可编辑可删除并正确回滚两边账号
- 手机号：多个号码，话费余额、自定义月租、扣费日；充值选付款账号自动记支出，也可勾「免费活动充值」（运营商赠送，只加话费余额、不记支出、不扣账号，累计充值里单独标其中免费活动）；每月实际扣费单独记录，历史充值/扣费和累计可查，话费不够扣月租提醒；按余额/月租/扣费日推算预计下次充值日期（首页话费行和话费卡片显示「预计X月X日需充值（余额可撑约N个月）」，不足一个月红色醒目提醒，未设扣费日只显示可撑月数）
- 备份：JSON 全量导出/导入（系统文件选择器）、CSV 账目导出
- 分组折叠与排序：账号按类型、手机号按运营商分组折叠（首页话费也折叠）；账号按净值从大到小（余额多的靠前、信用欠得少的靠前，组间按净值合计），手机号按话费从大到小
- 统计与预算：首页近 6 个月收支趋势图、本月支出分类占比 Top5、月预算进度（备份页设置）
- 本地通知：备份页开启后每天约 9 点检查，还款前 3 天、话费不够扣前 2 天发系统通知（需授权通知权限，无联网）
- 应用锁：4-6 位数字密码（备份页设置，哈希存储），打开/切后台超 10 分钟需解锁；可开启指纹/面容解锁（系统 BiometricPrompt，失败回退输密码）
- 周期账单：房租/订阅等每月固定收支（账目页添加），到期自动记账或先弹窗确认，每月只记一次防重复，到期前有本地通知提醒
- 账目照片：记账/编辑账目可附小票发票照片（压缩存 App 私有目录，点图看大图，列表标 📷）；照片文件不进 JSON 备份，换机后照片不在、账目不受影响
- 小组件：蓝灰渐变圆角，两个变体尺寸都锁死不可拉伸（澎湃负一屏支持 2×2/4×2/4×4）：「记账本净资产 4x2」净资产+总余额、总欠款/本月支出；「记账本净资产 2x2」净资产+总欠款精简版（4×6 桌面布局下 4×2 拖负一屏被拒时用 2×2）。点 ↻ 手动刷新、记账后自动刷新。添加：长按桌面空白处→小组件→选 4x2 或 2x2；放负一屏：添加后长按拖到负一屏，或负一屏右上角＋→搜索「安卓小部件」添加
- 自动备份：可选开启，文件名带备份时间（如「下载/记账本自动备份_2026-12-16_2300.json」，只保留最近 10 份；手动导出 JSON/CSV 同样带时间戳）

## 数据格式（与 Muse 空间「记账本」互通）
导出 JSON 与空间版完全同一格式，可互相导入：
- `format`: `ji-zhang-ben-backup`，`format_version`: 1
- `accounts[]`：id / name / kind(balance|credit) / subtype / balance_cents / owed_cents / credit_limit_cents / statement_day / repayment_day / archived（金额 *_cents 单位分，*_yuan 单位元，以 cents 为准）
- `phones[]`：id / number / label / carrier / balance_cents / monthly_fee_cents / billing_day
- `transactions[]`：id / kind(expense|income|repayment|phone_deduction|transfer) / account_id / to_account_id / phone_id / amount_cents / category / note / occurred_at(ISO UTC) / occurred_at_beijing；可选 `free_topup:true`=免费活动充值（只加话费余额、不记支出、account_id=0）；可选 `attachment`=照片文件名（照片文件在 App 私有目录、不进备份）；可选 `recurring_id`/`recurring_ym`=周期账单生成的账目；`kind=transfer` 为账号间转账（account_id 转出、to_account_id 转入、amount_cents 转账金额），可选 `fee_cents`/`fee_yuan`=手续费（从金额里扣、到账=金额-手续费、本金不计收支、手续费计支出）；顶层 `transfer_fee_rule=2` 为新口径标记，旧备份无此字段导入/升级时自动校正旧转账余额。旧备份无这些字段不受影响，format_version 仍为 1；CSV 增加「手续费(元)」列
- `recurring_bills[]`（可选）：周期账单规则 id / name / kind / account_id / amount_cents / day_of_month / category / auto（true 到期自动记账，false 到期弹窗确认）/ enabled / last_posted_ym（上次已记月份，防重复）；旧备份无此字段按无周期账单处理
- 账号与话费余额是当前值，导入直接采用，不用账目重算
- App 内部存储文件就是同一结构（files/jizhangben.json）

## 编译
不需要 Gradle。需要 JDK 17+ 和 Android SDK（build-tools + platform android.jar）：

```bash
ANDROID_JAR=/path/to/android.jar BUILD_TOOLS=/path/to/build-tools ./build.sh
# 产物 build/jizhangben.apk
```

流程：javac → d8 → aapt2 link → 打包 classes.dex → zipalign → apksigner 签名。
也可以把 `app/` 导入 Android Studio 自行构建（源码是标准目录结构）。

## 签名
- keystore 在 `keystore/jizhangben.jks`（别名 jizhangben），密码在 `keystore/keystore.pass`
- **升级必须用同一签名**，否则无法覆盖安装。keystore 目录请本地备份保管，**不要上传 GitHub**（.gitignore 已排除）
- 详见 `keystore/KEYSTORE-NOTE.md`

## 源码结构
```
app/src/main/AndroidManifest.xml
app/src/main/java/com/kk/jizhangben/MainActivity.java   # 主逻辑（UI+数据+导入导出）
app/src/main/java/com/kk/jizhangben/LedgerCore.java     # 记账核心算法（纯逻辑，金额整数分运算，可 JVM 测试）
tests/                                                  # 核心算法单元测试（不进 APK，跑法见 LedgerCoreTest.java 头注释）
app/src/main/java/com/kk/jizhangben/ReminderReceiver.java # 还款/话费本地通知
app/src/main/java/com/kk/jizhangben/JizhangWidget.java    # 桌面小组件 4x2（+JizhangWidget2x2.java 为 2x2 变体）
build.sh                                               # 手工编译脚本
keystore/                                              # 签名（勿公开）
```
