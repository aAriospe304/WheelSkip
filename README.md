# WheelSkip · 滚轮跳广器

> **一根滚轮，划走全网广告。**
> 不点「跳过」、不等 5 秒、不用手指上滑 —— 滚轮一响，广告退场。

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Root](https://img.shields.io/badge/Root-不需要-22D3EE)
![Shizuku](https://img.shields.io/badge/Shizuku-13.1.5-blue)
![License](https://img.shields.io/badge/License-MIT-yellow)
![Stars](https://img.shields.io/github/stars/aAriospe304/WheelSkip?style=social)

---

## 这是什么

**WheelSkip** 把「鼠标滚轮」变成安卓系统级的输入事件，再注入到前台 App：

- 🟦 **悬浮球**：单击 = 向下滚 N 次（下一个视频 / 跳过广告），长按 = 向上滚 N 次，可随意拖动
- 🎚️ **音量键接管**：音量下 = 向下滚，音量上 = 向上滚
- 🔢 **次数自定**：1 ~ 30 次，间隔 0 ~ 500 ms，方向可反转
- 🔓 **不需要 Root**（需要 [Shizuku](https://shizuku.rikka.app/) 授权）
- 🆓 **免 Shizuku 模式**：只用无障碍服务也能滚 —— 节点滚动（`ACTION_SCROLL_FORWARD`）+ 手势滑动兜底
- 🪶 零第三方 UI 库、零广告 SDK、代码不到 1000 行

```
┌──────────────────────────┐
│  短视频 App              │
│   ┌────────────────┐     │
│   │  广告 / 视频    │     │
│   │                │  ●  │ ← 悬浮球：单击 ↓ ×5
│   └────────────────┘     │
└──────────────────────────┘
        ↑ 注入 ACTION_SCROLL + SOURCE_MOUSE
```

## 为什么它能跳过广告

这不是破解，也不是模拟点击，而是**注入一条和真实鼠标滚轮完全一样的系统事件**（原理同 scrcpy 的滚轮）：

| 步骤 | 做了什么 |
|---|---|
| 1 | Shizuku 以 **shell（uid 2000）** 身份拉起注入服务，该身份持有 `INJECT_EVENTS` 权限 |
| 2 | 构造 `MotionEvent`：`ACTION_SCROLL` + `SOURCE_MOUSE` + `AXIS_VSCROLL = ±1` + `toolType = TOOL_TYPE_MOUSE` |
| 3 | 调用隐藏 API `InputManager.injectInputEvent(event, MODE_ASYNC)` 注入系统 |
| 4 | 事件按坐标分发到**前台 App 的列表容器**，走 `onGenericMotionEvent()` |

关键点：

- **它不是触摸滑动**。手指上滑是 `ACTION_DOWN / MOVE / UP`，会进入广告层的 `dispatchTouchEvent` / `onInterceptTouchEvent`，被拦下来；而 `ACTION_SCROLL` 走的是 `onGenericMotionEvent`，**根本不进触摸分发链**，广告层的拦截收不到它。
- **它也不是点击**。不会触发广告的点击计数 / 跳转校验。
- 事件直接落到短视频的竖向 Feed 容器（ViewPager2 / RecyclerView 一类），容器收到滚轮就翻页 —— 广告只是 Feed 里的一个 item，翻过去就没了。
- 注入源是系统 `InputManager`，事件来源与**真实 OTG 鼠标**在系统层面无法区分。

> 一句话：**广告防的是手指和点击，没防滚轮。**

## 免 Shizuku 模式（无障碍）

不想装 Shizuku 也行。App 里把「滚动方式」切到 **仅无障碍（免 Shizuku）**，开启无障碍服务后：

1. **节点滚动**（优先）：找到屏幕中央的可滚动节点，直接 `performAction(ACTION_SCROLL_FORWARD / BACKWARD)`。这是无障碍动作，**不产生触摸事件、不经过触摸分发链**，广告层的触摸拦截同样收不到。
2. **手势滑动**（兜底）：节点滚动无效时，用 `dispatchGesture` 注入上/下滑动（`canPerformGestures`）。

区别与取舍：

| | 滚轮（Shizuku） | 无障碍节点滚动 | 无障碍手势滑动 |
|---|---|---|---|
| 事件类型 | `ACTION_SCROLL` + 鼠标源 | 无障碍滚动动作 | 触摸滑动（带 `FLAG_IS_ACCESSIBILITY_EVENT`） |
| 进触摸分发链 | ❌ | ❌ | ✅（可能被广告层拦） |
| 兼容性 | 高（处理滚轮的容器都行） | 取决于容器是否实现滚动无障碍动作 | 基本都能滑，但可能被拦截/被识别 |
| 需要 | Shizuku | 无障碍服务 | 无障碍服务 |

> 实测结论以你自己手机为准：节点滚动对 ViewPager2 / RecyclerView 类 Feed 通常有效；手势滑动是最后的兜底。

## 安装

### 1. 装 Shizuku 并启动服务

1. 安装 [Shizuku](https://shizuku.rikka.app/)（Play 商店或 GitHub Releases）
2. 开发者选项 → 打开 **无线调试**（Android 11+）
3. 在 Shizuku 里点「启动」→ 通过无线调试配对
4. 记下 Shizuku 是否在运行（通知栏有常驻通知即成功）

### 2. 安装 WheelSkip

- 到 [Releases](../../releases/latest) 下载 `WheelSkip-debug.apk`，或者自己构建（见下方）

### 3. 授权

打开 WheelSkip，按顺序点：

1. **① 授权 Shizuku** → 在 Shizuku 弹窗里点「允许」
2. **② 悬浮窗权限** → 打开「显示在其他应用上层」
3. **③ 无障碍设置** → 开启「WheelSkip 音量键滚轮」（只用悬浮球的话可以跳过）

状态栏三项全绿即可。

## 使用

| 操作 | 效果 |
|---|---|
| 单击悬浮球 | 向下滚 N 次（下一个视频 / 跳过广告） |
| 长按悬浮球 | 向上滚 N 次（上一个视频） |
| 拖动悬浮球 | 移动位置，松手自动记住 |
| 音量下键 | 向下滚 N 次 |
| 音量上键 | 向上滚 N 次 |
| App 内「测试」 | 直接在当前页面验证注入是否成功 |

> 滚反了？打开「方向反转」即可。

## 设置项

| 设置 | 默认 | 范围 |
|---|---|---|
| 每次滚动次数 | 5 | 1 ~ 30 |
| 滚动间隔 | 100 ms | 0 ~ 500 ms |
| 方向反转 | 关 | 开 / 关 |
| 悬浮按钮 | 关 | 开 / 关 |
| 音量键接管 | 关 | 开 / 关 |

## 从源码构建

两种方式都行：

**Android Studio**：直接打开本仓库，等待 Gradle 同步后运行。

**无 Gradle（只用 Android SDK + JDK 17）**：

```bash
bash scripts/build.sh
# 产物：app/build/outputs/apk/debug/WheelSkip-debug.apk
```

脚本只依赖：

- Android SDK（`ANDROID_HOME`，platform 33 + build-tools 35）
- JDK 17（`JDK_HOME`）
- 首次构建会从 Maven Central 下载 Shizuku 的 `api` / `provider` AAR

## 常见问题

**Q：没有 Shizuku 能用吗？**
能。切到「仅无障碍（免 Shizuku）」模式：优先走节点滚动（`ACTION_SCROLL_FORWARD`，不产生触摸事件），无效时退回手势滑动。效果取决于 App 的容器实现，通常不如滚轮稳定。

**Q：为什么滚轮要 Shizuku，无障碍就不用？**
滚轮是系统级输入事件，需要 `INJECT_EVENTS` 权限（只有 root / shell 拿得到），Shizuku 就是让代码以 shell 身份跑；无障碍服务本身是系统授予的合法通道，不需要那个权限，但只能用无障碍动作或触摸手势。

**Q：会不会把音量调不了？**
开启「音量键接管」后音量键会被消费掉（这正是它能滚轮的原因）。不用时在 App 里关掉即可，或在无障碍设置里关掉 WheelSkip。

**Q：为什么有些 App 没效果？**
取决于 App 是否处理 `ACTION_SCROLL`。短视频 Feed、列表类 App 基本都处理；纯全屏播放器可能不处理。

**Q：这算不算作弊 / 会被封号吗？**
注入的是系统级鼠标滚轮事件，与插一个真实鼠标在系统层面完全等价；它不是破解、不修改任何 App 数据。但广告是内容创作者的收入来源，请自行评估使用场景与各 App 的用户协议。

**Q：为什么叫 WheelSkip？**
Wheel（滚轮）+ Skip（跳过）。

## 免责声明

本项目仅供**学习系统输入事件机制、个人设备自动化**使用。请遵守所在地法律法规及各 App 的用户协议；因使用本工具产生的一切后果由使用者自行承担。

## License

[MIT](LICENSE)

---

<p align="center">
  <a href="https://star-history.com/#aAriospe304/WheelSkip&Date">
    <img src="https://api.star-history.com/svg?repos=aAriospe304/WheelSkip&type=Date" alt="Star History Chart" width="600" />
  </a>
</p>
