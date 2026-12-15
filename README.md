# 记账本（安卓 APK 版）

本地多账号记账应用，无联网权限，数据全存手机本地。
包名 `com.kk.jizhangben`，minSdk 26（安卓 8.0+），单 Activity 原生 Java，无第三方依赖。

## 功能
- 首屏：净资产（余额−欠款）、总余额 / 总欠款 / 本月支出 / 本月收入
- 多账号：余额类（微信/支付宝/储蓄卡/现金）、信用类（花呗/京东白条/信用卡，记额度/已欠/账单日/还款日），可增删改、归档，一键补齐常用账号
- 记账：支出/收入选账号，余额自动扣减、信用自动加欠款
- 还款：从余额账号还到信用账号
- 手机号：多个号码，话费余额、自定义月租、扣费日；充值选付款账号自动记支出；每月实际扣费单独记录，历史充值/扣费和累计可查，话费不够扣月租提醒
- 备份：JSON 全量导出/导入（系统文件选择器）、CSV 账目导出

## 数据格式（与 Muse 空间「记账本」互通）
导出 JSON 与空间版完全同一格式，可互相导入：
- `format`: `ji-zhang-ben-backup`，`format_version`: 1
- `accounts[]`：id / name / kind(balance|credit) / subtype / balance_cents / owed_cents / credit_limit_cents / statement_day / repayment_day / archived（金额 *_cents 单位分，*_yuan 单位元，以 cents 为准）
- `phones[]`：id / number / label / carrier / balance_cents / monthly_fee_cents / billing_day
- `transactions[]`：id / kind(expense|income|repayment|phone_deduction) / account_id / to_account_id / phone_id / amount_cents / category / note / occurred_at(ISO UTC) / occurred_at_beijing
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
app/src/main/java/com/kk/jizhangben/MainActivity.java   # 全部逻辑（UI+数据+导入导出）
build.sh                                               # 手工编译脚本
keystore/                                              # 签名（勿公开）
```
