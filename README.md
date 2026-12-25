# 落笔 · LuoBi

> 一款 **本地优先、注重隐私与克制美学** 的 Android 学习伴侣应用，使用 Kotlin 与 Jetpack Compose 构建。

落笔将「长期目标倒计时 · 专注计时 · 数据分析 · 日历复盘 · 本地资料库」融为一体，所有学习记录、错题照片、复习文档与私密账号均**纯本地存储于设备**，无需联网注册，支持 `.zip` 全量备份与恢复。

---

## 核心功能

### 1. 今日首页与长期目标海报
- 顶部长期目标倒计时卡片支持自定义激励背景照片，可一键进入专属管理页。
- 内置 `3:4` / `9:16` 高清倒计时海报实时预览与导出（含竖排「落笔」朱砂方印），可直接保存到相册或分享。
- 直观展示今日全科专注进度环、科目切换胶囊、每日复盘落印状态与重点待办。

### 2. 专注计时与闪念速记
- 支持倒计时与正计时双模式，结合前台常驻通知与 `AlarmManager` 息屏唤醒，确保切后台或息屏走时精准。
- 计时中可随时拉起「关联资料速查抽屉」，查阅当前科目文档或笔记而不中断走时。
- 支持计时期间随手记录「闪念笔记」，结束后自动沉淀至对应记录，也支持手动补录。

### 3. 多维学习数据分析
- 提供 **日 / 周 / 月 / 全部** 时间维度切换与阶段筛选。
- 内置每日分科堆叠柱状图、科目时长占比环图、7 天 / 30 天趋势折线图与近 12 周打卡热力图。
- 图表支持横向滑动查看悬浮气泡详情，并配有轻量触觉刻度反馈。

### 4. 日历、错题卡点与每日/每周复盘
- 月视图与周视图支持手势上推收起、下拉展开，底部标记 4 维克制微标。
- 支持每日复盘「落印保存」（朱砂印章），并汇总生成周复盘视图。
- 带本地照片的待办自动同步至「卡点」池，保留错题笔记与照片缩略图，可一键回跳原日程。

### 5. 本地资料库与私密保险箱
- 支持多级文件夹管理、置顶常用、最近打开横滑卡片与面包屑导航。
- 内置纯文字笔记阅览与编辑（支持高亮可点击链接）、PDF 双指缩放预览，以及 `.docx` 正文提取预览（支持通过 `FileProvider` 唤起外部应用打开）。
- 私密账号卡片采用**主口令本地加密**（`ENC_V1`），支持生物识别（指纹 / 面容）快捷解锁、自动上锁与 **`FLAG_SECURE` 动态防截屏保护**。

### 6. `.zip` 全量备份与恢复
- 通过 SAF（Storage Access Framework）一键导出包含 `luobi.db`、偏好设置、照片与本地文档的完整 `.zip` 备份包。
- 恢复前自动校验压缩包结构与明细（备份时间、记录数、照片/文档数量），确认后覆盖恢复，私密资料仍需原主口令解密。

---

## 界面预览

| 今日首页 | 长期目标海报 | 专注计时 |
| :---: | :---: | :---: |
| ![今日首页](docs/screenshots/today_home.png) | ![长期目标海报](docs/screenshots/goal_poster.png) | ![专注计时](docs/screenshots/focus_timer.png) |

| 数据分析 | 日历视图 | 资料库 |
| :---: | :---: | :---: |
| ![数据分析](docs/screenshots/analytics_charts.png) | ![日历视图](docs/screenshots/calendar_month.png) | ![资料库](docs/screenshots/resources_home.png) |

---

## 技术栈

- **语言与界面**：Kotlin、Jetpack Compose、Material 3（Compose BOM `2025.04.01`）
- **架构与异步**：ViewModel、StateFlow、Kotlin Coroutines
- **本地持久化**：Room `2.7.0`（含 KSP Schema 导出）、DataStore Preferences `1.1.4`
- **媒体与安全**：Coil `2.7.0`、`androidx.biometric:1.1.0`、`FLAG_SECURE` 动态窗口保护
- **构建配置**：AGP / Gradle `8.14.3`、`compileSdk = 36`、`targetSdk = 36`、`minSdk = 26`、Java 17、R8 Release 混淆与资源压缩

---

## 目录结构

```text
app/src/main/java/com/luobi/app/
├── data/
│   ├── backup/        # .zip 全量备份与恢复
│   ├── local/         # Room 数据库、实体、DAO、照片与本地文档管理
│   └── repository/    # 统一数据仓库
├── reminder/          # 晚间复盘提醒
├── timer/             # 前台计时服务、控制器与状态存储
└── ui/
    ├── analytics/     # 数据图表与热力图
    ├── calendar/      # 日历、待办、卡点、照片预览与周复盘
    ├── components/    # 通用组件与底部安全区适配
    ├── goal/          # 长期目标与高清海报渲染
    ├── motion/        # 动效与保活切页容器
    ├── resources/     # 资料库、笔记编辑、PDF/Word 预览
    ├── settings/      # 设置、备份与私密锁配置
    ├── subjects/      # 科目管理
    ├── timer/         # 专注计时界面
    └── today/         # 今日首页
```

---

## 本地构建与运行

### 环境要求
- Android Studio（支持 `compileSdk 36` 与 JDK 17）
- Android SDK `API 36`（最低运行设备 Android 8.0 / `API 26`）

### 常用命令

```bash
# 运行单元测试
./gradlew testDebugUnitTest

# 构建 Debug APK
./gradlew assembleDebug

# 构建 Release APK（未配置 keystore.properties 时自动复用 debug 签名以便本地覆盖安装）
./gradlew assembleRelease
```

---

## 版本信息

- 当前版本：`v0.1.0`（`versionCode = 2`）
- 包名：`com.luobi.app`
- 说明：本项目以个人学习与效率管理为出发点，所有数据默认保存在设备本地私有目录中，**更新覆盖安装时请勿先卸载旧版**以免系统清空本地数据。
