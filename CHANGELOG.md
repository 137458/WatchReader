# Changelog

## [Unreleased]

### Added
- Add unified crown scrolling physics engine (`CrownScrollPhysics` / `CrownInertiaTracker`) with velocity estimation, exponential decay fling, frame-aligned haptic feedback, and instant abort on reverse rotation or touch.
- Add paragraph-chunked lazy reader projection (`ReaderParagraphs`) so `ReaderScreen` renders visible paragraphs on demand inside `LazyColumn` with native touch fling inertia and zero per-frame top-level recomposition.
- Add Wear Compose Material 3 `WatchListScreen` (`AppScaffold` + `ScreenScaffold` + curved `TimeText` + `WatchEdgeButton` + `WatchPageTitle`) and native two-layer `WatchSwipeToDismiss` (`SwipeToDismissBox` + `watchEdgeSwipeToDismiss`).
- Add in-app brightness override (`Preferences.brightness`, system / 20% / 45% / 75% / 100%) with `StateCodec` / `BackupValidator` compatibility, window lifecycle restoration, and Settings/ReaderTools controls.
- Wire `Preferences.autoAdvance` as a once-per-open auto-scroll trigger in `ReaderScreen` with toggles in Settings and ReaderTools.
- Add bookmark note editing/clearing overlay in `BookmarkScreen` (`ReaderViewModel.updateBookmarkNote`), first-crossing daily reading goal haptic celebration (`ReadingLedger.crossedDailyGoal` + `ReaderViewModel.goalReachedEvents`), the 4th line-spacing tier (`1.85f`), RSVP horizontal swipe `±5` word stepping (`Rsvp.stepIndex`), and a collapsible title/author quick filter on `ShelfScreen` (`BookSorting.sort(..., query)`).
- Add shared watch UI control primitives in `WatchControls.kt` (`WatchActionButton`, `WatchCompactGridButton`, `WatchSectionHeader`, `WatchSegmentedSelector`, and `watchSliderColors`) plus `RoundLayout.bandHorizontalDp` chord-width calculation for round-watch bands.
- Add in-place long-press delete confirmation on bookmark cards and day-indexed bar labels on `WeeklyReadingCard`.
- Add deep FB2 and Markdown parsing with XML/BOM charset detection, footnote/binary filtering, ATX heading chapter extraction (skipping fenced code blocks), inline markdown cleanup with aligned UTF-16 offsets, and explicit chapter propagation in `BookStorage.import`.
- Add `AutoScrollEngine` and `SeekPlanner` in `reading/`, wiring frame-driven auto-scroll (touch/crown/tap-to-pause and `ON_PAUSE`/`ON_STOP` shutdown), confirmation-gated `ReaderSeekOverlay`, immersive low-brightness footer hint with scroll avoidance, and lightweight time/battery reading status bar into `ReaderScreen`.
- Add pure-black deep-red `NIGHT_RED` WCAG-compliant theme (`NightRed`), unified `ReaderFontResolver` with ADR-010 zero-bundle CJK system serif resolution, body text alignment (`START`/`JUSTIFY`), letter-spacing tuning, `enhancedClean` paragraph indentation with bidirectional projection mapping, and daily reading goal tracking (`15/30/60` min) with weekly summary progress.
- Upgrade `HttpTransferServer` into a bidirectional token-authenticated LAN management console (`/api/books`, `/api/books/download`, `/api/books/delete`) with zero-double-copy staged file ingestion (`importStagedFile`), shelf listing, source export, double-confirmed remote delete, and cancellation/temp cleanup.
- Add shelf book pinning, finished-state badges/auto-completion at document end, shelf status filters (`ALL`/`UNFINISHED`/`FINISHED`), single-book scoped search with `SearchProgress` and 200-hit capping, and automatic first-line clean bookmark snippet extraction with optional notes.
- Support EPUB 3 `nav` and EPUB 2 `toc.ncx` chapter extraction with exact UTF-16 anchor mapping, full URL percent-decoding, declared charset detection, and block-level newline preservation; fall back to regex chapter detection when TOC is missing.
- Stream PalmDOC/MOBI records via `RandomAccessFile` to avoid 64 MiB heap spikes, parse PalmDB/MOBI/EXTH title, author, and encoding metadata, and replace naive tag stripping with HTML entity decoding and paragraph breaks.
- Split oversized untitled sections at paragraph boundaries, add bounded 4096-char LRU block caching with handle reuse in `TextDocument`, and add CJK-aware hybrid tokenization, cross-64KB window continuation, position write-back, reading-time tracking, and `FLAG_KEEP_SCREEN_ON` in RSVP.
- Add per-session 128-bit token authentication, standard HTTP status reason phrases, throttled upload progress reporting, and a multi-file responsive HTML upload queue to foreground LAN transfer; serialize library/backup mutations with a shared `LibraryMutationLock`.
- Add `searching` state and title/author matching to cross-book search, debounced slider persistence and a 7-day reading summary card in Settings, and top-level quick actions and midnight day-refresh on the Shelf.

### Improved
- Redesign the entire watch UI around OLED pure-black charcoal containers and restrained blue accents (`Theme.kt`, `WatchControls.kt`), removing noisy 1dp borders and aligning round-screen safe insets across Shelf, Reader, ReaderTools, ReaderSeek, Chapters, Bookmarks, Search, Settings, LAN Transfer, RSVP, and overlays to prevent edge clipping.
- Eliminate Shelf scroll jank by removing per-card `SwipeToReveal` and `IntrinsicSize.Min` double-measurement on `ShelfBookCard` and `ChapterScreen`, collapsing the Shelf reading overview into a lightweight single-line digest (keeping the full 7-day chart in Settings), and fixing the permanently highlighted Transfer button so all 4 quick actions share a uniform neutral style.
- Replace custom black-scrim `Modifier.swipeBack` navigation in `ReaderApp` with Wear Compose native `SwipeToDismissBox` so right-swiping scales the foreground screen and reveals the real previous screen beneath with fling dismissal and edge-swipe protection on sliders/RSVP.
- Redesign populated `ShelfScreen` around large hero/standard book cards (`BookCard`) with visible reading progress, chapter/character/bookmark metrics, author line, and an inline `WeeklyReadingCard` overview showing today's minutes, daily goal bar, weekly/active/finished tiles, and 7-day bars; replace the cramped 4-column toolbar with 2x2 action buttons and anchor the shelf list at `ItemStart`.
- Simplify `ReaderScreen` to a pure full-screen reading viewport with no persistent top/bottom chrome or hint pills; open `ReaderToolsOverlay` on long-press (moving quick bookmark creation into the tools overlay alongside chapter status metadata) and keep only a subtle top pill while auto-scrolling.
- Align curved bezel `ScrollIndicator` instances onto full-screen containers across `ReaderScreen`, `SettingsScreen`, and `SearchScreen` (floating `SearchHeaderBar` over a full-screen `CrownScalingList` with dynamic top inset) so indicator curvature matches the physical round display.
- Rebuild `SwipeBack` with an `Animatable`-driven single-layer translation and left-edge gradient shadow (removing the outer black scrim rectangle, sudden rounded-corner clip, and post-dismiss spring bounce); fix `ReaderApp` forward/back transition directions so returning pages slide in from left to right without double-sliding.
- Prevent outer border clipping on `WatchSegmentedSelector`, `WatchCompactGridButton`, cards, and input pills by adding inner slot padding, drawing `background(..., shape)` before `border(..., shape)` instead of clipping at the same path before stroking, and widening `RoundLayout.listHorizontalDp` minimum margin from `12dp` to `14dp`.
- Overhaul watch UI/UX layouts across Shelf, Reader, ReaderTools, ReaderSeek, RSVP, Chapters, Bookmarks, Search, Settings, LAN Transfer, and modal overlays: compact 4-icon quick grid + single-track segmented shelf filter so the first book card is visible on open, 2-row centered card long-press action panel, rounded reading viewport breathing space and translucent bottom bar, grouped tools overlay with visible progress track, one-screen seek overlay, deduplicated bookmark excerpts, 2-column/segmented settings selectors with live typography preview, framed QR + host/port split on Transfer, and scrim-backed `SwipeBack` dismissal.
- Unify crown behavior across all scrollable screens and overlays (including empty Shelf, LAN Transfer, and Seek overlay) to continuous vertical scrolling, removing discrete `CrownFocusStepper`/`focusCrown` focus-wheel routing while retaining 0.5x + >=1px normalization, 24px gear haptics, and RSVP WPM damping.
- Split oversized modules (`FormatParser`, `BackupManager`, `SearchSettingsScreen`, `ShelfScreen`, `ReaderScreen`, `HttpTransferServer`) into focused files; stream HTML/XHTML files in chunks and decode PalmDOC/MOBI records incrementally with extended East Asian/Cyrillic codepages (`936`/`54936`, `950`, `932`, `949`, `1200`, `1201`, `1251`) and chapter/pagebreak extraction.
- Smooth `ReaderWindow` cross-window edge shifting (`planWindowShift`), switch `ReaderViewModel.state` to `SharingStarted.Eagerly`, and guard `savePosition`/`addBookmark` against concurrent deletion races and remote deletes.
- Refine `ShelfScreen` empty-state format list (all 8 supported formats), narrow/wide round-watch card alignment, and `SwipeToReveal` + long-press pin/finish/delete controls.
- Split `Reader` into focused composables, enforce 100% completion when scrolling to the document end, and persist progress/active reading seconds on `ON_PAUSE`/`ON_STOP` lifecycle transitions.
- Restrict `SwipeBack` horizontal drag interception to a left-edge zone so `WearSlider` and `SwipeToReveal` gestures are never stolen; unify card/overlay borders onto theme color roles and enforce 48dp minimum touch targets with semantic roles.
- Deepen round-watch UI/UX adaptation: introduce `RoundLayout.listHorizontalDp` and `arcEdgeHorizontalDp` so scrollable lists and curved-edge bars fit the watch equator and chord geometry without wasting center width.
- Maximize the reader text viewport by slimming the top status strip and bottom dock to the round bezels, adding top/bottom fading edges, smooth 86%-viewport anchor scrolling, non-blocking bookmark toast feedback, an immersive reading toggle, and animated tools switching.
- Add hierarchical `AnimatedContent` page transitions, `AnimatedVisibility` modal overlays, scaled rounded-edge swipe-back dismissal, and edge fade overlays on `CrownScalingList`.
- Refine Shelf, RSVP, Search, Settings, Chapter, Bookmark, and Transfer screens with format-tinted badges, tabular numerals, ORP focal framing with persistent WPM rate updates, keyword-highlighted search pills, live typography preview, chapter index/percent progress, swipe-to-delete bookmarks, and enlarged QR framing.
- Add Wear Compose curved bezel `ScrollIndicator` to scrollable watch lists and the reader viewport; use `SwipeToReveal` with long-press delete and format/latest badges on shelf book cards.
- Expand reader body width via mid-chord round geometry, add top reading progress bar and quick font-size/theme controls inside reader tools, highlight RSVP focal characters with tap-to-pause, and expose line-spacing, tap-mode, and shelf-sort controls in Settings.
- Expand Search and Settings list viewports by moving bottom safe padding into list content padding, refine chapter/bookmark/transfer/overlay cards and destructive button styling, and add QR quiet-zone framing.
- Refined bookshelf, search, settings, chapter, bookmark, RSVP, and transfer screens for round safe areas; route list input through scaling lists and support swipe-back navigation.
- Open search hits at their matching text, keep reader controls on demand, pin the search field, and preserve the transfer address during uploads.
- Improve shelf ordering, chapter/bookmark context, transfer QR codes, and RSVP position feedback.
- Bridge Material 3 roles into Wear Compose, use compact theme/font choices, and expose custom controls and blocking overlays with accessibility semantics.

### Fixed
- Align `docs/DEVICE.md` with the unified crown continuous scrolling policy, removing stale discrete focus-wheel references.
- Sync `WearLocalContentColor` with `MaterialTheme.colorScheme.onBackground` in `WatchTheme` and `WatchScaffold` and apply explicit semantic text colors in `RsvpScreen` and `ReaderToolsOverlay`, fixing white-on-light invisible text in light display mode.
- Center-align all watch button contents via `WatchActionButton`, replace `RsvpStage` overlapping footer overlay with a vertical 3-band layout, and fix `RsvpBottomControls` button sizing/circle shapes so all three controls render symmetrically without clipping or squashing.
- Enable edge-to-edge display and hide system status/navigation bars on `WristActivity` / `WatchTheme` (with transient swipe reveal), and resolve `rememberRoundMetrics()` dimensions from `LocalWindowInfo.current.containerDpSize` so non-Wear round watch ROMs and emulators do not clip the viewport with system bars.
- Fix `BackupManager` `UsableSpace` lint warnings using NIO `Files.getFileStore`, `TransferScreen` `UseKtx` bitmap warning, `LinearmotorHapticOutput` `PrivateApi` annotation with ADR-026 rationale, and `AndroidManifest.xml` `WearRecents`/`UnusedResources`/`DataExtractionRules` lint warnings (via `backup_rules.xml` and `data_extraction_rules.xml`).
- Fix `HttpTransferServer` `ByteArrayOutputStream.toString(Charset)` API 33 call, `WatchScaffold` unused scaffold padding parameter, and `AndroidManifest.xml` watch feature lint error; move `server.start` and ZXing QR encoding off the main thread.

## 3.0.0 - 2026-12-15

- Rebuilt the application from a new source tree around a bounded UTF-8 folio index and atomic DataStore journal.
- Added TXT/HTML/FB2/EPUB 2/3/PalmDOC import, chapter and anchor navigation, cross-book search, bookmarks, resume, RSVP, backup preview/restore, and foreground LAN transfer.
- Added OPPO mouse-style crown normalization, system distance threshold carry, 0.5x damping, round safe-area geometry, and independent rate/focus input logic.
- Added JVM tests for import parsing, state integrity, storage recovery, round-screen input, and transfer lifecycle boundaries.

## [v1.3.1] - 2026-10-08

### 修复
- 修复了书内全文搜索在大部头书籍上扫描极慢的问题：全书改为单趟顺序解码、按章节边界切片匹配，扫描耗时不再随章节数平方增长。
- 修复了搜索过程中命中结果不实时显示的问题：结果列表现边扫边出，并实时展示「已扫描 x/y 章」进度；离开搜索页或点击命中即停止后台扫描，不再空转耗电。
- 修复了极光黑等深色主题下搜索框、书名搜索框与标签文字显示为深绿色块的问题：输入框配色现与主题表面色对齐。
- 修复了书架「日 / 夜」快捷开关在 HyperOS 深色档下方向不明确的问题，现按当前主题明暗定向切换。

### 新增
- HyperOS 主题新增亮色档：采用 miuix 官方浅色默认色板，与深色档并列循环，菜单与书架日夜开关均即时生效。

## [v1.3.0] - 2026-10-08

### 新增
- 添加了 miuix（HyperOS 设计语言）组件主题：全新「HyperOS」主题档采用 miuix 深色默认色板，与既有羊皮纸 / 极光黑 / 红光夜视并列循环切换。
- 迁移界面组件库至 miuix：卡片、分割线、进度指示与输入框等基础件统一替换为 miuix 对应组件，圆角升级为超椭圆平滑轮廓（低版本系统自动降级），不再使用的 Material 3 依赖一并移除；阅读页正文渲染、表冠滚动与振感完全不受影响。

### 变更
- 构建工具链升级：Kotlin 1.9.22 → 2.4.20、AGP 8.13.2 → 9.4.1、Gradle 8.13 → 9.7.1、compileSdk 34 → 37、Compose BOM 2024.01.00 → 2026.09.00（miuix 0.9.4 依赖 Kotlin 2.4 元数据与 Compose Multiplatform 1.12 基线）。
- 添加了书内全文搜索：菜单新增「搜索」入口，逐章后台扫描全书（TXT / EPUB / MOBI / FB2 / HTML 统一支持），结果边扫边出并按全书命中 200 条封顶，点击命中即按章节与精确偏移跳转，正文与摘要大小写不敏感匹配。
- 添加了书架备份与恢复：单文件 JSON 快照涵盖书架（含置顶与读完标记）、全部书签、阅读统计与显示偏好，经系统文件选择器导出 / 导入；类型或版本不符的文件拒绝导入。
- 添加了阅读统计：按日记录阅读时长并保留最近 30 天，菜单新增统计分区展示本周逐日条形图（今日高亮）、本周总分钟数与已读完本数（进度贴近全书结尾自动标记，一次性置位不回退）。
- 添加了每日阅读目标：可设 15 / 30 / 60 分钟档位，统计分区展示今日进度条，当日首次达成时轻振一次庆祝，跨日自动重置。
- 添加了正文行距与字距微调：行距四档（紧凑 / 标准 / 宽松 / 疏朗）、字距三档（标准 / 宽松 / 疏朗），标准档与历史渲染参数一致，菜单偏好区循环切换并持久化，切换即时生效不触发章节重排。
- 书签新增琥珀色语义：书签列表标题以琥珀高亮呈现，与目录条目的强调蓝在色彩上即时区分，三套主题各自提供同族色值（红夜主题为红橙同色相，维持夜视纪律）。
- 无线传书新增一次性访问令牌鉴权：二维码携带 token，网页与全部接口逐请求校验，同网段未授权设备或网页无法再读取书架、删除或上传书籍。
- 添加了 MOBI / AZW3 / AZW / PRC（Kindle 系）格式支持：零依赖复刻 PalmDOC 解压与容器解析，逐记录流式解压，DRM 与 HUFF/CDIC 压缩文件给出明确提示。
- 添加了 FB2（FictionBook）格式支持：XML 单趟流式解析，自动跳过元数据、封面二进制与注释本体。
- 添加了 HTML / HTM 网页小说格式支持：流式标签剥离，自动探测 BOM、meta charset 与 GB18030 等编码。
- 添加了书架格式徽标（EPUB / MOBI / FB2 / HTML / TXT），Wi-Fi 传书网页端同步支持上述全部格式。

### 修复
- 修复了闪读（RSVP）模式下 CJK 扩展 A 区汉字永远单字成组、不参与两字注视节奏的问题。
- 修复了无线传书关闭后正在进行的传输不中止、仍在后台写文件的问题，关闭现即取消全部传输协程，上传计数同时归零不再跨会话突跳。
- 修复了开启自动滚屏后返回书架，后台仍持续逐帧空转耗电的问题。
- 修复了从菜单开启自动滚屏后返回阅读页，点按无法暂停反而触发翻页，以及切换点按热区后阅读页热区不生效的问题。
- 修复了无线传书对 multipart 表单上传产出损坏文件的问题，现统一要求内置网页直传协议并对不支持的请求明确拒绝；传输中断时不再残留半成品书籍文件。
- 修复了打开含数万字超长章节的书籍时阅读页冻结数秒的问题，超长章节现按自然段自动切分为「原标题 · n/m」续节，单章排版量封顶后翻章恢复毫秒级；书首无标题的超长开篇文本同样封顶并以「开篇」标注，目录中续节可正常阅读、翻页与定位。
- 修复了「排版净化」关闭后毫无效果的问题，现关闭即原样保留源文件的换行、空行与自带缩进，仅隐藏与章节标题重复的首行。
- 修复了切换排版净化开关时清空全部章节缓存、从文件头重新解码导致的数秒停顿，现两种排版态各自缓存，开关即时生效且阅读位置不再弹回章首。
- 修复了在菜单中切换排版净化时阅读控制界面被无过渡踢掉的问题，现与字号、主题、字体档一致保持菜单打开。
- 修复了「衬线」字体档在 OPPO Watch 上对汉字无效（与黑体完全同形）的问题，现应用侧零包体显式加载系统内置 CJK 宋体字面，设备不具备条件时静默回退；档位名相应更正为「宋体」。

### 优化
- 重构了全套主题配色为「命名令牌 + 全量 Material 3 角色」系统（ADR-013）：补齐全部 container 角色杜绝默认紫泄漏；全部正文对比度按 WCAG 逐对实测 ≥ 4.5:1（亮色强调蓝微调至 #1A6C9C，红夜主题次级文字对比度由 3.5 提升至 4.8）；分隔线、进度轨与卡片发丝描边改用预混弱档角色，不再运行时叠加透明度；寻道 HUD、二维码面板等主题外固定色集中登记审查。
- 架构整改：页面路由 `Screen`、书架页与章节排版格式化器各自独立成文件；阅读 ViewModel 删除零调用死代码，关书路径与六处复制粘贴的「返回阅读页」收敛为统一出口；RSVP 表冠阻尼算法抽出为注入时钟的纯类并新增 6 项单测；DataStore 书架合并逻辑去重并新增 3 项单测；三处重复的表冠滚动注册下沉为统一辅助函数；ViewModel 初始化增加重入保护，Activity 重建不再整本书重载。
- 优化了多格式大文件的内存占用：新格式首开时单趟流式转换为 UTF-8 文本缓存（转换期常驻内存与 TXT 扫描同级），此后章节索引、超长章节封顶与分块读取完全复用 TXT 流式内核，二次打开零转换毫秒级秒开，阅读进度与书签在缓存重建后依旧有效。
- 优化了 EPUB 打开速度：移除每开一书多余的章节索引磁盘缓存反序列化（解析结果本就由会话级元数据缓存承担）。
- 优化了无线传书启动路径：端口绑定与网卡枚举移出主线程，打开传书页不再有主线程阻塞。
- 优化了字体与字号切换的排版路径，一次切换引发的整章重排由 3 次收敛为 1 次，阅读时长统计等低频界面刷新不再触发全页重排，滚动更平稳。
- 移除了全源码零引用的 Wear Compose 依赖，减小包体。

## [v1.2.0] - 2026-09-27

### 新增
- 添加了正文点按分屏翻页：支持上下分屏（上半屏上翻、下半屏下翻、中央呼出菜单）与左右分屏两种模式，翻页时自动保留视觉锚点行，消除整屏跳动带来的眩晕感。
- 添加了网文排版智能净化：自动压缩连续空行、剥离行尾与冗余空白，并为自然段规范补齐段首缩进。
- 添加了正文两端对齐排版，消除圆屏窄行宽下的右侧参差空隙。
- 添加了 AMOLED 纯黑深红夜视色彩主题，低照度单色显示更适合睡前暗光环境，同时进一步省电。
- 添加了系统衬线字体（宋体）一键切换，可在设置中与黑体随时互换。
- 添加了阅读时长统计，后台记录有效阅读时间并可在设置中查看累计时长。
- 添加了表盘右侧弧形快速寻道滑块，沿弧边滑动即可实时预览目标章节与百分比，松手即跳。
- 添加了阅读页底部微光进度指示，安静阅读时平稳显示章节与百分比，翻页与转动表冠时主动淡出避让。
- 添加了无线传书网页端书架管理，可实时查看手表内已存书籍、直接删除，并一键下载导出书籍文件。
- 添加了 Wi-Fi 传书高对比度二维码扫码直连，手机相机扫码即可进入传书页面，无需手动输入地址与端口。
- 添加了目录界面一键定位当前章节，支持平滑居中滚动。
- 添加了闪读（RSVP）模式的黄金注视焦点高亮与视线对齐微标，并支持左右滑动微步回退与快进。
- 添加了书架删除的两段式防误触确认与超时自动恢复。
- 添加了深色模式纯黑启动背景，夜间冷启动不再有白屏一闪。

### 修复
- 修复了物理表冠滚动方向与直觉相反的问题，现顺时针即为向下翻页。
- 修复了表冠灵敏度过高导致的“转一点滚一大截”，滚动手感全面对齐系统标准。
- 修复了菜单、书架、目录与阅读页表冠节奏不一致、部分页面无振动反馈的问题，全应用统一为跟手滚动加逐格齿轮微振，快速转动不再振感粘连。
- 修复了松手后惯性滚动的顿挫与越界，滚动到顶或到底改为安静停止，不再重复震动。
- 修复了点按屏幕悬浮控件后物理表冠失灵，以及章节末段无法继续滚动的问题。
- 修复了闪读与自动滚屏界面下表冠无响应、调速时振动连成一片的问题。
- 修复了阅读进度概率性丢失、重进跳回章首，以及全书百分比与章节定位互相错位的问题，现在可精确回到上次阅读位置。
- 修复了章节缓存命中时字数统计虚高导致全书百分比不准的问题。
- 修复了弧形寻道轻触即误跳章节，以及寻道层覆盖导致阅读页点击、长按与滑动全部失效的问题。
- 修复了无线传书网页端删除书籍后书架残留点开报错的幽灵条目，以及传书中断后残缺书籍滞留在设备内的问题。
- 修复了超大 EPUB 打开时内存溢出崩溃，以及长时间使用后文件句柄耗尽导致的章节加载失败。
- 修复了目录与书签列表内容更新不同步的问题。
- 修复了左侧边缘滑动调光与正文滚动争夺手势的冲突，全屏触摸现完全归还正文翻页。
- 修复了按住屏幕缓慢拖动时自动滚屏强行恢复造成的画面抖动与手势撕裂。
- 修复了阅读页底部进度与自动滚屏胶囊、目录页顶部标签与底部操作栏在圆屏边缘被切角或飞出表盘的问题。
- 修复了书架搜索在全屏输入法下反复重启输入法造成的闪退与字符跳跃，以及软键盘遮挡搜索框的问题。

### 优化
- 优化了非阅读界面的视觉与动效体系，统一动效节奏、描边卡片、胶囊按钮与错峰入场编排，书架、菜单、目录与无线传书观感更沉稳一致。
- 优化了页面切换过渡，新增短促淡入与微缩放归位，阅读进度等参数变化不再触发多余动画。
- 优化了目录与章节列表，重构为贴合圆屏安全区的圆角卡片流并强化当前章节高亮，顶部标签升级为填充指示与文字颜色双通道动画。
- 优化了书架信息层级，书籍卡片新增格式徽章、细描边与弹簧进度轨。
- 优化了菜单与书架的触控人机工效，关键按钮与卡片热区显著扩充以减少圆屏误触，亮度预设重排为双行自适应不再折行破位。
- 优化了侧边时间与电量的弧形绘制，改为外轮廓相切对齐，消除字符宽度不均引起的弧度塌陷。
- 优化了界面浮层与进度控件的实现一致性，并恢复全应用关键操作的触控水波纹反馈。
- 优化了滚动与排版性能，背景与渐变资源改为按需复用、动效与进度指示迁移至绘制阶段更新，大幅减少逐帧对象分配与无谓重绘，高刷滚动更平稳并降低发热耗电。
- 优化了书架搜索过滤，结果按内容缓存，输入与确认操作不再反复全表重排。
- 优化了无线传书二维码生成时序，编码移出首帧渲染，进入页面不再掉帧；扫码界面整体垂直居中重排，二维码、地址与操作按钮全部落于表盘安全区。
- 优化了无线传书界面质感，进度环描边收窄并柔化底轨，服务就绪状态改为呼吸动效。
- 优化了加载界面动效，重构为旋转弧环配合呼吸文字的轻量呈现。
- 优化了阅读页安静状态下进度提示的位置，更贴近视线焦点。

### 其他
- 开源许可协议更新为 CC BY-NC-SA 4.0，明确禁止任何形式的商业用途与收费分发。

## [v1.1.0] - 2026-08-19

### 新增
- 添加了专为手表屏幕定制的极简腕表阅读主题应用图标与自适应圆形图标。
- 添加了局域网 Wi-Fi 网页无线传书、RSVP 动态单行速读、书签管理与书架即时搜索。
- 添加了 EPUB 2/3 解析与阅读支持，包括 NCX、EPUB3 Nav 与 Spine 目录抽取。

### 优化
- 优化了 EPUB 加载、章节切换、表冠调速与圆屏界面布局。
- 优化了单一 XHTML 内部多章节锚点区间切片，避免长章节内容重复展示。

### 修复
- 修复了无线传书完成后书架未即时刷新、闪读表冠事件被拦截及章节标题重叠问题。

## [v1.0.0] - 2026-08-19

### 新增
- 支持本地 TXT 电子书导入与多书籍书架管理。
- 支持圆屏内接安全区适配、物理旋转表冠平滑滚屏与线性马达触觉反馈。
- 支持多档速度自动滚屏、GBK 与 UTF-8 编码识别、智能章节索引和断点记忆。
- 支持字体大小调节、AMOLED 纯黑省电模式与独立亮度控制。
