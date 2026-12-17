# ADR-025 · Wear Compose 语义化触觉反馈

2026-12-17 · 已被 ADR-026 取代。本文记录曾采用的语义触觉方案，保留作历史决策。

## 背景

重建版曾用 `Vibrator.vibrate(VibrationEffect.createOneShot(7, 55))` 实现齿轮微振。这绕过了 UI 语义反馈层，固定波形也不能适配设备的触觉执行器。目标设备运行 Android 11 / ColorOS Watch，并非 Wear OS，不能把 Wear OS 服务或 ROM 行为当作前提。

## 决策

- 连续滚动仍按真实消费像素累计 `crown_vibrator_instance` 门限；焦点轮选仍按实际选择步进反馈。
- 通过 Compose `LocalHapticFeedback` 发出语义反馈：连续表冠滚动使用 `SegmentFrequentTick`，焦点选择使用 `SegmentTick`。
- 普通 UI 反馈不直接调用 `Vibrator`、不手写振幅波形，也不请求 `VIBRATE` 权限；物理效果交由 AndroidX / 系统和设备触觉实现选择。
- Android 11 通过 AndroidX 兼容反馈常量映射到旧系统反馈类型；该路径不依赖 Wear OS 服务。无法提供触觉反馈的设备静默忽略。
- 不再宣称应用调用了厂商私有 302 效果。OPPO 实机上的强度、节奏和 ROM 映射仍须单独验证。

## 后果

- UI 语义和设备自适应优先于固定 7ms / 固定振幅；系统可按硬件能力处理频繁段落反馈。
- `GearVibration` 只负责门限和余量，不拥有 Android `Vibrator`。
- JVM / Robolectric 可验证滚动距离、跨门限脉冲数、反向余量和 Android 11 兼容运行；不能代替实机触感验收。
