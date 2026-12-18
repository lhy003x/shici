# 拾词 · Shici

> 单词记忆（B4）主 App + P1 可交互桌面小组件
> 课程：Android 应用开发 · 作者：刘浩洋

**拾词**是一个纯本地的背单词 App：按艾宾浩斯间隔安排复习，把「今天该记的词」送到卡片上，也送到手机桌面。

---

## 一、为什么是「桌面小组件」

单词类 App 最大的问题是：**要打开 App 才会想起来背**。

所以这个项目把小组件当成**主入口**而不是装饰：

- 桌面直接显示今天要复习的词；
- 点「忘了 / 模糊 / 认识」就能完成一次复习，**不启动 Activity**，评分直接写回本地数据库；
- 进度条颜色随完成度变化（红 → 琥珀 → 绿），不复习就一直红着；
- 每天 0 点后自动换一批词。

技术上对应 `AppWidgetProvider` + `RemoteViews` + `PendingIntent` 广播 + `BroadcastReceiver.goAsync()` + Room。

> 模拟器提示：雷电自带的 Launcher3 是删减版，没有组件选择器，`requestPinAppWidget` 也返回不支持。
> 这种情况下首页的「添加」按钮会变成「预览」，进入 `WidgetPreviewActivity` ——
> 它复用**同一份 `widget_word.xml` 布局**和同一套数据逻辑，点按钮同样会写回复习计划。
> 在 Pixel 启动器 / 真机上，则是真正钉到桌面的小组件。

---

## 二、界面

| 首页 | 卡片学习 |
| --- | --- |
| <img src="docs/screenshots/home.png" width="280"> | <img src="docs/screenshots/study-card.png" width="280"> |

| 拼写听写 | 词库 |
| --- | --- |
| <img src="docs/screenshots/spell.png" width="280"> | <img src="docs/screenshots/words.png" width="280"> |

| 桌面小组件（Pixel 启动器实测） | 小组件预览（桌面无组件选择器时） |
| --- | --- |
| <img src="docs/screenshots/widget-home.png" width="280"> | <img src="docs/screenshots/widget-preview.png" width="280"> |

## 三、功能清单

| 类型 | 功能 |
| --- | --- |
| 必做 ① | **词库分级管理**：内置四级 / 六级 / 考研三本词书，支持按词书浏览、关键词搜索、生词本与已掌握筛选；**在线词库**可从项目仓库联网下载 5 个词包（四六级 / 考研 / 雅思 / 托福，共 1.6 万+ 词），下载后写入本地、离线可用 |
| 必做 ② | **艾宾浩斯复习调度**：三档反馈（忘了 / 模糊 / 认识）→ Leitner 记忆盒 1~7 级 → 自动计算下次复习时间；每日「先复习、再学新词」 |
| 自选 | **拼写听写模式**：TTS 发音 + 听音拼写 + 写错立即回炉重排；结果会写回复习算法 |
| 伴生 P1 | **可交互桌面小组件**：4×3 详细版 + 2×2 迷你版，桌面直接评分并刷新 |

已实现：首页今日任务、卡片学习流（翻转 + TTS 发音）、拼写听写、**在线词库**、词库浏览与搜索、统计（7 日柱状图 / 正确率 / 连续打卡）、设置（每日新词、演示加速、自动发音、重置进度）。

### 在线词库是怎么工作的

- 词包托管在项目的 `wordpacks/` 目录：`catalog.json` 是目录，每个词包一个 JSON；
- App 用 OkHttp 拉取，按顺序尝试 **GitHub Contents API → raw.githubusercontent.com → jsDelivr CDN** 三个镜像（`-PpackMirror=...` 可指定调试镜像）；
- 目录会缓存在本地，断网时显示上次的目录并提示；词包下载后写入 Room，**之后不联网也能背**；
- 下载的词书可以在词库页长按标签删除；
- 需要的权限只有 `INTERNET`，没有任何账号、上报或云端同步。

词库数据整理自开源项目 [qwerty-learner](https://github.com/RealKai42/qwerty-learner)（MIT）的公开词表，已转换为本项目的 JSON 格式。

---

## 四、复习算法

简化版 Leitner：

```
忘了 → box = 1
模糊 → box = max(1, box)
认识 → box = min(7, box + 1)

间隔（天）：box 1→1, 2→2, 3→4, 4→7, 5→15, 6→30, 7→60
下次复习 = 现在 + 间隔
```

- `box >= 5` 视为「已掌握」；
- `box` 在 1~3 的词记为「易忘」，可在统计页看到；
- 设置里的 **演示加速** 会把「天」换成「分钟」，答辩现场可以立刻看到间隔变化。

---

## 五、技术栈

- **Kotlin** + XML View（ViewBinding）
- **Room**：`book` / `word` / `review_log` 三张表
- **OkHttp**：在线词库下载（多镜像容错 + 本地目录缓存）
- **WorkManager**：每天 00:05 刷新小组件
- **AppWidget**：`RemoteViews` + 广播回写
- **Coroutines / Lifecycle**：异步查询与 UI 更新
- **TextToSpeech**：单词发音
- 单 Activity + 4 个 Fragment，MVVM 的轻量版（Fragment → Repository → DAO）

最低支持 Android 8.0（API 26），编译 SDK 34。

---

## 六、运行

```bash
# 需 JDK 17+ 与 Android SDK 34
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

首次启动会自动从 `app/src/main/res/assets/words.json` 导入 120 个词（三级词书）。

---

## 七、目录结构

```
app/src/main/java/com/shici/app/
├── App.kt                     Application：初始化词库、调度小组件
├── data/
│   ├── Entities.kt            Book / Word / ReviewLog
│   ├── Daos.kt                查询与更新
│   ├── AppDatabase.kt         Room 数据库
│   ├── Srs.kt                 Leitner 复习算法
│   ├── Settings.kt            SharedPreferences 设置
│   ├── OnlineWordStore.kt     在线词库：多镜像拉取 + 目录缓存
│   ├── WordImporter.kt        词包 JSON 解析 / 校验
│   └── WordRepository.kt      数据仓库（今日任务、队列、导入、统计）
├── ui/
│   ├── MainActivity.kt        底部导航
│   ├── home/                  今日 / 进度环 / 添加小组件
│   ├── study/                 卡片学习流（翻转 + 发音 + 评分）与拼写听写
│   ├── words/                 词库浏览 / 搜索 / 生词本 / 删除词书
│   ├── online/                在线词库列表与下载
│   ├── stats/                 统计与图表
│   ├── settings/              设置
│   ├── widget/                小组件预览页
│   └── views/                 RingView 进度环、BarChartView 柱状图
└── widget/
    ├── WidgetUpdater.kt       渲染小组件、PendingIntent、每日刷新
    └── WidgetProviders.kt     4×3 / 2×2 两个 Provider + Worker
```

`wordpacks/`（仓库根目录）：在线词库的目录与 5 个词包（`catalog.json`、`cet4.json`、`cet6.json`、`kaoyan.json`、`ielts.json`、`toefl.json`）。

---

## 八、后续计划

- [x] 拼写听写模式（自选功能）
- [x] 在线词库（联网下载词包，下载后离线可用）
- [ ] 小组件集合视图（`RemoteViewsService`，桌面可滚动刷词）
- [ ] 打卡日历热力图

## 九、词库来源

内置词条为课程演示用示例数据，释义参考通用词典整理，例句为自写例句。
