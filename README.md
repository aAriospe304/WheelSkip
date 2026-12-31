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
- 🔢 **次数自定**：默认 15 次 / 间隔 10 ms（1 ~ 30 次、0 ~ 500 ms 可调），方向可反转
- 🔓 **不需要 Root**（需要 [Shizuku](https://shizuku.rikka.app/) 授权）
- 🪶 零第三方 UI 库、零广告 SDK；**滚动不依赖无障碍**（无障碍只用来拦截音量键）
- 📄 代码不到 900 行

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
3. 状态栏显示 `已连接 · 注入进程 uid=2000（shell ✓）` 即就绪

> 如果显示「正在启动注入进程…」，看下一行的错误原因，日志在 `Android/data/com.ariospe.wheelskip/files/wheelskip.log`。

## 使用

| 操作 | 效果 |
|---|---|
| 单击悬浮球 | 向下滚 N 次（下一个视频 / 跳过广告） |
| 长按悬浮球 | 向上滚 N 次（上一个视频） |
| 拖动悬浮球 | 移动位置，松手自动记住 |
| 音量下键 | 向下滚 N 次（需开启「音量键接管」） |
| 音量上键 | 向上滚 N 次（需开启「音量键接管」） |
| App 内「测试」 | 直接在当前页面验证注入是否成功 |

> 滚反了？打开「方向反转」即可。

## 设置项

| 设置 | 默认 | 范围 |
|---|---|---|
| 每次滚动次数 | 15 | 1 ~ 30 |
| 滚动间隔 | 10 ms | 0 ~ 500 ms |
| 方向反转 | 关 | 开 / 关 |
| 悬浮按钮 | 关 | 开 / 关 |

## 从源码构建

两种方式都行：

**Android Studio**：直接打开本仓库，等待 Gradle 同步后运行。

**无 Gradle（只用 Android SDK + JDK 17）**：

```bash
bash scripts/build.sh            # 主版本 -> app/build/outputs/apk/debug/WheelSkip-debug.apk
bash scripts/build.sh hongguo    # 红果短剧专用版 -> app/build/outputs/apk/hongguo/WheelSkip-Hongguo-debug.apk
```

脚本只依赖：

- Android SDK（`ANDROID_HOME`，platform 33 + build-tools 35）
- JDK 17（`JDK_HOME`）
- 首次构建会从 Maven Central 下载 Shizuku 的 `api` / `provider` / `aidl` / `shared` 四个 AAR

## 红果短剧专用版

同仓库里的 `flavors/hongguo` 是红果短剧专用版本（独立包名 `com.ariospe.wheelskip.hongguo`，可与主版本共存）：

- 应用名「红果跳广」，红橙配色 + 播放三角图标
- 默认 15 次 / 10 ms，更快划走短剧里的广告
- 功能与主版本完全一致（悬浮球、音量键接管、次数/间隔/方向反转）
- 构建：`bash scripts/build.sh hongguo`；Release 见 [hongguo-v1.5.1](../../releases/tag/hongguo-v1.5.1)

## 常见问题

**Q：为什么必须装 Shizuku？**
滚轮是系统级输入事件，需要 `INJECT_EVENTS` 权限，只有 root / shell 拿得到。Shizuku 用无线调试把代码以 shell 身份跑起来，所以不用 Root。

**Q：无障碍是干什么的？**
滚动（悬浮球 / 注入）不依赖无障碍。无障碍只用来**拦截音量键**：无障碍服务在系统处理音量之前拿到按键并消费掉，所以音量不变、也不弹音量条。v1.2.0 曾移除过无障碍（当时的节点滚动/手势模式实测无效），v1.5.0 只把「拦截音量键」这一个功能加回来了。

**Q：音量键怎么触发？**
在「触发方式」里打开「音量键接管」，需要先在「③ 无障碍设置」里开启 **WheelSkip 音量键滚轮**。开启后音量键被拦截并消费掉，只触发滚轮，不调音量、不弹音量条。

**Q：不想用音量键了？**
关掉「音量键接管」开关即可（或在无障碍设置里关闭服务），音量键恢复正常。

**Q：为什么叫 WheelSkip？**
Wheel（滚轮）+ Skip（跳过）。

## 更新日志

- **v1.5.1** 默认滚动改为 15 次 / 10 ms；新增「恢复默认」按钮；新增红果短剧专用版（独立包名 + 红橙主题 + 新图标）
- **v1.5.0** 音量键改用无障碍拦截并消费（音量不变、不弹音量条），滚动仍走 Shizuku 注入
- **v1.4.1** 音量键接管不再改变音量：观察者锁 + 多次还原 + `MODIFY_AUDIO_SETTINGS`（已废弃）
- **v1.4.0** 加回音量键接管：Shizuku 跑 `getevent -l` 旁听音量键（免无障碍），按下触发滚轮并还原音量
- **v1.3.0** 修复「一直卡在正在连接注入服务」：改用 `Shizuku.newProcess` 起 `app_process` 注入进程（不再依赖 Shizuku 的 UserService），stdin/stdout 收发命令；状态栏显示注入进程 uid 与错误原因
- **v1.2.0** 移除无障碍服务（实测无效）；Shizuku 绑定加超时重试与文件日志
- **v1.1.1** 修复启动闪退（补全 Shizuku 的 aidl / shared 传递依赖）
- **v1.1.0** 无障碍模式（已废弃）
- **v1.0.0** 首版

## 免责声明

本项目仅供**学习系统输入事件机制、个人设备自动化**使用。请遵守所在地法律法规及各 App 的用户协议；因使用本工具产生的一切后果由使用者自行承担。

## License

[MIT](LICENSE)

---

<p align="center">
  <a href="https://star-history.com/#aAriospe304/WheelSkip&Date">
    <img src="https://api.star-history.com/svg?repos=aAriospe304/WheelSkip&Date" alt="Star History Chart" width="600" />
  </a>
</p>
