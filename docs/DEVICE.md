# 设备适配记录

## 目标设备

- 主目标为中国大陆版 OPPO Watch X2，运行非 Wear OS 的 ColorOS Watch 系统。
- Wear Compose 仅作为 Android UI 组件库；运行时不得依赖 Wear OS 服务或 API。
- 可选的 ColorOS `linearmotor` 触觉适配见 ADR-026；其他设备回退到 Android `Vibrator`。

## 已知约束

- OPPO Watch X/X2 可能把物理表冠暴露为鼠标类输入，不能只读取 `AXIS_SCROLL`；`AXIS_VSCROLL` 需要按源取反。
- 系统列表的连续滚动采用缩放后的整像素位移；新版以 0.5 阻尼、至少 1px、边界静默和 24px 距离微振为默认。
- 表冠触觉使用 ColorOS Settings 同款线性马达波形与待执行振动合并语义；未提供该接口时使用标准 Android vibrator。
- 圆屏阅读区按 466x466 的内接区域留出约 34dp 侧边和 46dp 上下安全边界，底部操作行保持 48dp 触控高度。
- 长章节不进入一个巨型 Text 节点；导入时切成 384~768 字符的短页，正文只装载当前页。
- ROM 的 `serif` 族可能没有中文衬线字形，因此默认使用稳定的 SansSerif，不把字体回退结果伪装成宋体。

## 复测清单

- 在 Release 包上验证表冠正反向、慢转、快甩、触顶触底和振感节奏。
- 在 466x466 圆屏上验证安全区、长标题、中文字号 14~28sp、三键操作行与系统返回手势。
- 在无网、弱网、屏幕熄灭、进程被杀和文件损坏时验证导入、传书、备份恢复和进度落盘。

开发机在 2026-12-14 没有连接手表，因此以上实机项仍需后续设备回归；不会把模拟器结果冒充实机结论。

## 设备复核（2026-12-16）

- ADB 已连接 OWW251，运行 Android 11（API 30）；设备现有 WatchReader 1.3.1。
- 本轮 Release 为 3.0.0，但 APK 签名与设备已安装包不匹配。为保留现有应用数据，未卸载或安装新版。
- 因此本轮仅验证构建与 APK 清单，WatchReader 3 的运行界面、表冠、触觉与圆屏裁切仍未实机验证。

## 主机复核（2026-12-17）

- 先前主机检查时未连接设备；本轮随后连接到 OWW251，Android 11 / API 30，固件 `OWW251_11_A.319`。
- 目标系统 `com.android.settings` versionName 11；提取 APK SHA-256：`22C90AC48F27886D4504B8FD31BA089DA8F273EFB525A24F8AB89728A82A7808`。
- 从 APK 静态确认 `VibrateHelper` 使用 `linearmotor`、`WaveformEffect` 类型 302 / 强度 2 / 不循环，以及 `common_widgets_vibrate` HandlerThread 的 remove-before 调度；细节见 ADR-026。
- Robolectric 可验证距离门限、输出参数与待执行 tick 合并；这不等于已验证 OPPO 执行器的实体振感，Release 实机复测结果另行记录。

## Release 实机复核（2026-12-17）

- Release APK `app/build/outputs/apk/release/app-release.apk` 安装到 OWW251；签名与设备原安装版一致，使用 `adb install -r` 保留应用数据。
- 安装包 SHA-256：`C2FA9D3916369B613FF9693A66CB73EE9E772D26EB4A647CDF6179C56AC82412`；从设备拉回的 APK 哈希与本地产物一致。
- 应用启动成功，`android.permission.VIBRATE` 已授予；设备 `dumpsys vibrator` 为 `uid: 10131, opPkg: com.watchreader, reason: LinearmotorVibrator` 记录了 `mEffectType=302`、`mEffectStrength=2`、`mLoop=0`。
- 这证明当前 Release 进程实际通过 ColorOS linearmotor 提交了系统波形；主机无法测量马达物理强度，触觉主观手感仍以佩戴者体验为准。
- 随后的主机 ADB 检查中手表已进入 recovery 状态；本轮未从 recovery 执行任何安装或写入操作。
