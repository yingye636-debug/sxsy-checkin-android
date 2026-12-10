# 尚香签到（Android）

尚香书苑每日签到的安卓客户端。多账号管理、一键签到、定时自动签到、金钱查询、域名自动适配——把每天手动签到这件事交给手机。

> 本项目为独立开发的第三方辅助工具，与尚香书苑官方无任何关联。
> **仅供学习研究使用**，请勿用于商业用途；因使用本软件产生的一切后果由使用者自行承担。

## 安装

在页面右侧 **发行版（Releases）** 中下载最新版本的 APK，传到手机安装即可覆盖旧版（Android 8.0+）。仅供学习研究使用。

- 最新版本：[v1.4.0](https://github.com/yingye636-debug/sxsy-checkin-android/releases/latest)
- 安装包：`shangxiang-checkin-v1.4.0.apk`（约 4.7 MB）

本应用由 [woziji1/shangxiang](https://github.com/woziji1/shangxiang)（Python + GitHub Actions 自动签到脚本）移植封装而来，把原来需要 Fork 仓库、配置 Secrets 的云端方案，改成手机上可直接运行的 App。界面与工程结构参考 [Luckyboy-daidai/wb-checkin-android](https://github.com/Luckyboy-daidai/wb-checkin-android)。

## 功能

- **网页登录**：内置浏览器打开书苑官方登录页，验证码由网页处理，登录后自动抓取并保存 Cookie，无需 OCR
- **多账号管理**：支持网页登录、Cookie、邮箱密码三种添加方式，账号列表卡片化管理
- **一键签到**：所有启用账号排队签到，实时显示进度与结果
- **自动签到**：可设置多个时间点，到点由后台任务执行
- **首次打开补签**：独立开关（默认开启），每天第一次打开应用就自动签一次，当天不重复；与定时开关无关，全部失败时下次打开自动重试
- **Cookie 自动保活**：账号保存了邮箱密码时，Cookie 失效会自动重新登录并更新
- **金钱 / UID 查询**：签到后同步读取积分页数据
- **域名自适应**：自动从发布页解析书苑最新域名，域名变更无需手动改代码
- **签到入口自适应**：不写死插件名，自动从站点首页发现「每日签到」入口，再从签到页解析真正的签到动作（链接或表单），站点更换签到插件后无需改代码
- **已签到识别**：签到前先看签到页状态，站点提示"已签到"时按成功处理并显示「今日已签到」，不会误报失败
- **推广访问**：每次签到后以游客身份访问一次自己的推广链接（与上游脚本的"推广奖励"步骤一致），结果记入日志
- **签到日志 / 账号导入导出 / 内置使用说明与隐私协议**

## 界面预览

| 首页 | 添加账号 |
| --- | --- |
| ![首页](docs/screenshots/02_home_accounts.png) | ![添加账号](docs/screenshots/03_add_account.png) |
| **设置** | **签到日志** |
| ![设置](docs/screenshots/05_settings.png) | ![签到日志](docs/screenshots/06_logs.png) |

## 隐私

- **零收集**：无账号体系、无统计 SDK、无广告 SDK、无自有服务器
- 账号 Cookie 与密码仅保存在应用私有目录，卸载即全部清除
- 网络请求只发往书苑站点域名与域名发布页（使用邮箱密码登录时，验证码会发往你自行配置的 OCR 服务）
- 内置浏览器仅允许停留在书苑官方域名且只走 https，其他域名的跳转会被拦截并提示

详见应用内「设置 → 隐私协议」。

## 版本信息

| 项目 | 内容 |
| --- | --- |
| 最新版本 | v1.4.0 |
| 安装包 | `shangxiang-checkin-v1.4.0.apk`（约 4.7 MB，见发行版附件） |
| 发布页 | <https://github.com/yingye636-debug/sxsy-checkin-android/releases> |
| 系统要求 | Android 8.0（API 26）及以上 |
| 签名 | Android Debug 签名（便于直接安装，非应用商店签名） |
| SHA-256 | `ce91449a748b7276c487d99c9afefefe7827e65dd53a337ac6edd66bee202aed` |

校验方法（可选）：下载后在该文件所在目录执行 `sha256sum shangxiang-checkin-v1.4.0.apk`，输出应与上表一致。

## 构建

环境：JDK 17+、Android SDK 34、Gradle 8.6+（AGP 8.4.2）

```bash
# Android Studio：打开工程根目录，直接 Run
# 命令行
./gradlew assembleDebug     # 调试包
./gradlew assembleRelease   # 正式包（当前使用 debug 签名，便于直接安装）
```

产物：`app/build/outputs/apk/debug/app-debug.apk`、`app/build/outputs/apk/release/app-release.apk`

发行版中的 `shangxiang-checkin-v1.4.0.apk` 即 `assembleRelease` 的产物。

## 使用提示

1. 首次添加账号推荐用 **网页登录**：在 App 内打开书苑官方登录页自行登录，成功后自动保存凭证
2. 备用方式一：**Cookie**，电脑浏览器登录书苑 → F12 → Network → 复制任意请求的整段 Cookie
3. 备用方式二：**邮箱密码**，需要自备 ddddocr 类验证码识别服务
4. 国产 ROM 请开启「自启动」并将电池策略设为「无限制」，否则定时任务可能被推迟（推迟后下次打开仍会补签）

## 工程结构

```
docs/                         界面截图
app/src/main/java/com/sxsy/mobile/
├── App.java                应用入口，初始化存储
├── Prefs.java              全局设置：域名、自动签到时间、OCR 地址
├── Account.java            账号模型
├── AccountStore.java       账号持久化（SharedPreferences + JSON）
├── Http.java               HTTP 客户端：手动 Cookie 管理与重定向
├── Site.java               站点业务：域名解析、登录、签到、信息读取
├── Runner.java             签到执行器：串行跑账号、失败回退登录
├── Scheduler.java          WorkManager 定时调度
├── CheckinWorker.java      后台签到任务
├── BootReceiver.java       开机/更新后恢复任务
├── Notifier.java           结果通知
├── Logs.java               按天存储的日志
├── MainActivity.java       首页：概览卡片 + 账号列表
├── AddAccountActivity.java 添加/编辑账号
├── WebLoginActivity.java   内置浏览器登录：官方页面登录后抓取 Cookie
├── LogsActivity.java       签到日志
├── SettingsActivity.java   设置：自动签到、域名、导入导出
└── DocsActivity.java       使用说明 / 隐私协议
```

## 与上游脚本的对应关系

| 上游 `尚香书苑.py` | 本应用 |
| --- | --- |
| `get_host()` | `Site.resolveHost()` |
| `get_param()` / `get_captcha_img()` / `check_captcha()` / `login_in()` | `Site.login()` |
| `get_sign_hash()` / `signin()` | `Site.sign()` |
| `get_user_info()` / `get_promotion_reward()` | `Site.userInfo()` / `Site.promotion()` |
| `check_cookie_valid()` | `Site.checkCookie()` / `Site.probe()` |
| 环境变量 `sxsy` 多账号 | 应用内账号列表 |
| Cookie 文件持久化 | 账号内 Cookie 字段自动保存 |
| GitHub Actions `cron` | `Scheduler` + `CheckinWorker` |

## 致谢

- 签到业务流程移植自 [woziji1/shangxiang](https://github.com/woziji1/shangxiang)（Python + GitHub Actions 自动签到脚本）
- 工程结构与界面交互风格参考 [Luckyboy-daidai/wb-checkin-android](https://github.com/Luckyboy-daidai/wb-checkin-android)（MIT License）

来源说明、许可声明与依赖库清单详见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。

## License

[MIT](LICENSE)
