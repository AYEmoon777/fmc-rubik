# FMC 魔方最少步 (fmc-rubik)

一款 Android 应用：输入任意打乱的 3x3x3 魔方，按 **多米诺降群（Domino Reduction）路线**
计算 FMC 风格的最少步解法，配合 3D 转动动画、实时高亮、长龙图、NISS 与构块解释。

## 功能

- **FMC 求解引擎**（纯 Kotlin，无第三方依赖）：
  - 路线：**EO（棱朝向）→ DR（多米诺降群）→ HTR（半转归约）→ FIN（半转收尾）**
  - **NISS**：同时搜索打乱体与其逆序（固定 NISS 视角），自动选择更优一侧
  - **构块启发**：备选解按构块/归位块数与后续收尾下界排序评估
  - Kociemba 式 cubie 模型 + BFS 剪枝表（EO 2048 / CO×Slice 1.08M / 角 40320 / UD 棱 40320 / 角×E、棱×E 967K / 半转群 2×40320）
- **每步 5 个备选算法**，实时点选；切换后自动重算下游相位并即时更新总步数
- **3D 魔方**（OpenGL ES 2.0，自写渲染器）：层转动缓动动画、转动层发光高亮、触控环绕旋转
- **三个看不见的面（D/L/B）用外挂实时投影面板**显示，随每一步即时更新
- **上一步 / 下一步 / 播放**按钮连续转动，可调速度
- **还原庆祝特效**：彩虹明暗波 + 整体弹跳
- **长龙图**：横向解法时间轴，相位分色、NISS 标记、当前步高亮并跟随播放滚动
- **逐步标注**：每一步显示坏边/坏角/E 层错位/构块变化
- **相位原理讲解**：EO/DR/HTR/FIN 与 NISS 的中文原理说明

## 步数说明（诚实版）

应用不保证全局最优（严格 FMC 最优解是研究级难题）。实测随机打乱：

- 快速模式（约 10 秒预算）：**通常 21–27 步**，数秒内出解
- 深搜模式（约 60 秒预算）：**逼近 20–24 步**，可能需要几十秒

路线与思路参考 Nissy / Mallard 等 DR 求解器的公开方法论，实现为原创 Kotlin 代码。

## 构建与运行

1. 用 Android Studio（Koala 或更新，含 JDK 17）打开本仓库根目录
2. 首次同步会自动下载 Gradle 8.7、AGP 8.5.2、Kotlin 2.0.20 与 AndroidX 依赖
3. 若提示缺少 Gradle Wrapper JAR（仓库未提交二进制），选择
   `File → Settings → Build Tools → Gradle` 使用本地发行版，或终端执行
   `gradle wrapper` 重新生成
4. 连接手机或启动模拟器，点击 Run

要求：minSdk 26（Android 8.0+），无任何第三方依赖，仅需联网拉取 AndroidX。

## 架构

```
app/src/main/java/com/ayemoon/fmcrubik/
├── core/Cube.kt          # Kociemba cubie 模型（移动表、facelets、解析/逆序）
├── solver/Tables.kt      # BFS 剪枝表 + 坐标秩/反秩
├── solver/FmcSolver.kt   # EO/DR 搜索 + 多米诺群 IDA* + 半转群收尾 + NISS 双向 + 相位计划
├── solver/Explainer.kt   # 每步标注 + 相位/NISS 原理文本
├── render/CubeRenderer.kt# OpenGL ES 2.0 渲染器（动画/高亮/庆祝/环绕）
├── render/CubeGLView.kt  # GLSurfaceView 触控
└── ui/                   # MainActivity (Compose) + FmcViewModel（长龙图/投影面板/控制）
```

求解在后台线程执行；剪枝表在应用启动时构建（约 10–30 秒，仅一次，界面有进度提示）。

## 已知限制

- 严格"最少步"不保证；深搜模式在时间预算内逼近更优解
- 深搜模式在低端手机上可能用满 60 秒预算
- 备选切换后若下游状态过难，个别情况会提示"算不出后续"，换一个备选即可
