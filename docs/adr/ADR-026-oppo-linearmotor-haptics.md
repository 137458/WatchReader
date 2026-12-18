# ADR-026 · ColorOS 线性马达表冠触觉

2026-12-17 · 采用。当前实现位于 `app/src/main/kotlin/com/watchreader/device/LinearmotorHapticOutput.kt`，取代 ADR-025 的 Compose 语义触觉输出；保留实际消费像素门限和独立焦点步进。

## 证据

- 目标设备为中国大陆版 OPPO Watch X2，设备标识 OWW251，固件 `OWW251_11_A.319`，Android 11 / API 30。
- 从设备提取 `com.android.settings` versionName 11，APK SHA-256 为 `22C90AC48F27886D4504B8FD31BA089DA8F273EFBB525A24F8AB89728A82A7808`。
- `RecyclerView` 连续表冠滚动在达到 `crown_vibrator_instance` 门限后调用 `VibrateHelper.heytapVibrateMayRemoveBefore(302)`；设置主列表对齐轮选也调用同一个 `vibrate()`。
- `VibrateHelper` 获取 `linearmotor` 系统服务，在 `common_widgets_vibrate` HandlerThread 上执行 `removeCallbacks` 后重新 `post` 同一个 Runnable。Runnable 构造 `WaveformEffect`，设置 effect type 302、strength 2、loop false，再调用 `LinearmotorVibrator.vibrate`。
- Settings APK 声明 `android.permission.VIBRATE`。

## 决策

- 表冠滚动 tick 与离散焦点 tick 共用 ColorOS `linearmotor` 输出，按 Settings 相同参数生成 waveform。
- 反射调用 Android 11 ColorOS 接口，避免把 OEM 隐藏类型加入编译依赖。通过可选接口检查失败或调用异常时，回退到标准 Android `Vibrator` one-shot tick。
- 用单一可移除 Runnable 在 `common_widgets_vibrate` HandlerThread 调度；一批快速排队请求只保留最新待执行 tick。
- 连续滚动仍只按本应用实际消费的像素累计 `crown_vibrator_instance`；焦点仍按实际选中步进反馈。表冠输入路由、RSVP 强阻尼和滚动策略不变。
- 声明 `android.permission.VIBRATE`，供 linearmotor 服务及非 ColorOS 回退实现使用。无需 Wear OS 服务。

## 验证边界

- Robolectric 锁定 302 / strength 2 / non-loop 参数及 remove-before 合并行为。
- APK 静态分析确认系统调用链。2026-12-17 的 Release 包在 OWW251 启动后，设备 `dumpsys vibrator` 记录了 `opPkg=com.watchreader`、`LinearmotorVibrator`、effect 302 / strength 2 / non-loop。该记录不能测量马达的物理强度或主观手感；安装包与其余设备检查见 `docs/DEVICE.md`。
