# Historical: REFACTOR_PLAN — تفکیک SortViewModel به کنترلرها (فقط ساختاری)

> **تاریخی / superseded:** این سند نقشهٔ مرحله‌ای استخراج اولیه از `SortViewModel` است و دیگر مرجع معماری جاری نیست. جداسازی کنترلرها به ماژول JVM خالص، انتقال تست‌های کنترلر، ساخت آداپتورهای اندرویدی در `:app` و نگهبان‌های مرزی بعداً تکمیل شده‌اند. وضعیت فعلی در [`ARCHITECTURE.md`](ARCHITECTURE.md) ثبت شده است؛ این متن فقط برای سابقه نگه داشته می‌شود.

> نسخهٔ مبنا: `v1.5.2` / کامیت `ebdb1c8` — `SortViewModel.kt` با ۲۱۵۱ خط.
> قواعد سخت: رفتار، متن‌های UI، نام/نوع StateFlow ها و API عمومی SortViewModel بدون تغییر می‌مانند.
> صفحه‌ها (`ui/*Screen.kt`, `MainActivity.kt`) دست نمی‌خورند. هیچ ویژگی/باگ‌فیکس/بهینه‌سازی جدیدی اضافه نمی‌شود.
> در هر مرحله: `testDebugUnitTest` + `assembleDebug` باید سبز شوند (مبنای محلی: ۱۲۸ تست سبز).

## ۱. جدول نگاشت تابع/متغیر ← کنترلر مقصد

نشانه‌ها: **F** = SortViewModel (نمای نازک/facade) | **AS** = AppSettings | **SC** = ScanController | **UC** = UndoController | **CC** = CategoryController | **FC** = FeedController

### داده‌ها و ثابت‌ها (فقط F — API عمومی دست‌نخورده)

| عضو | مقصد |
|---|---|
| `SortFile`, `SortUiState`, `CategoryMenuAction` (enum) | F (همان فایل، همان package) |
| companion: `ADD_CATEGORY`, `ABSOLUTE_EXAMPLE`, `FEED_QUICK_MAX`, `SEND_SETTLE_MS`, `THUMB_MIN`, `THUMB_MAX` | F (ثابت‌های عمومی؛ کنترلرها از همان‌جا می‌خوانند) |
| ثابت‌های private: `MOVE_DEBOUNCE_S`, `KEY_DEBOUNCE_S` | CC |
| ثابت‌های private: `UNDO_WAIT_MS` | UC |
| ثابت‌های private: `CATEGORY_AVATAR_PX` | CC |

### init و موتور انتقال

| عضو | مقصد | توضیح |
|---|---|---|
| `init` (بدنه) | F + UC | F فقط wiring می‌کند: `undo.attach(scope)` (سه collector موتور)، `undo.reconcileOrphanedTransfers()`، `app.applySavedFolderRules()`، state اولیه، `app.saveConfig()`، `scan.openFolderWithCache(...)` یا پیام «پوشه انتخاب شود» |
| `reconcileOrphanedTransfers` | UC | چرخهٔ باز/انتظار/ثبت/مهر UndoCoordinator |
| `onEngineEvent`, `onTransferFinished`, `onTransferError`, `scanMedia` | UC | خط لولهٔ انتقال؛ تصمیم در بخش ۴ |
| collector های `engine.events` / `TransferHub.progress` / `TransferHub.droppedVersion` | UC (`attach(scope)`) | همان ترتیب و همان بدنه |

### config و تنظیمات (AS)

| عضو | مقصد |
|---|---|
| `store`, `rawConfig`, `cfg` | AS (مالک انحصاری config.json) |
| `applySavedFolderRules` | AS |
| `effectiveLanguage` | AS (config.json؛ زبان دستگاه با lambda تزریق می‌شود — بدون Context) |
| `saveConfig` | AS (پیاده‌سازی `ConfigPort`) |
| `rememberBrowseDir` | AS (private) |
| `setSortByName` | AS (طبق نقشهٔ اولیه؛ اسکن را از طریق `ScanPort` صدا می‌زند) |
| `setThumbSize` | AS |
| `setTheme` | AS |
| `setIncludeSubfolders` | AS |
| `showAbout`, `dismissAbout` | AS |
| `applySourceFolderPath` | AS (state + rememberBrowseDir + saveConfig + `scan.openFolderWithCache`) |

### اسکن و کش (SC)

| عضو | مقصد |
|---|---|
| `scanCache` | SC |
| `refresh` | SC (F یک‌خطی delegate) |
| `scanFolder` | SC |
| `File.toSortFile` | SC (به‌صورت `fileToSortFile(File)`؛ UC هم از طریق `ScanPort` مصرف می‌کند) |
| `updateFolderFingerprint` | SC (کش ۱.۵ ثانیه‌ای هم همین‌جاست) |
| `saveScanCache` | SC (private) |
| `refreshIfFolderChanged` | SC (گارد `undo.isActive` با lambda تزریقی — بدون وابستگی به UC) |
| `rescanSilently`, `performSilentScan`, `openFolderWithCache` | SC |
| `applyFilter` | SC (filterText ورودی اسکن است — تصمیم در بخش ۴) |
| `startClearThumbnailCache`, `dismissClearThumbnailCache`, `clearThumbnailCache` | SC (موتور تامبنیل اینجاست؛ `cacheDir/thumbs` با `thumbsDir: File` تزریقی — بدون Context) |
| `loadThumbnail` | SC (بدنه) / F (delegate یک‌خطی، امضای عمومی همان) |

### انتقال/بازگردانی (UC)

| عضو | مقصد |
|---|---|
| `undo` (UndoCoordinator) | UC |
| `cancelTransfers` | UC |
| `refreshUndoState` | UC (private؛ `canUndo` فقط اینجا نوشته می‌شود) |
| `undoLastMove` | UC |
| `runUndoBatch` | UC (FC از طریق پورت صدا می‌زند) |
| `restoreMove` | UC (private) |
| `onUndoFinished` | UC (ادغام FeedRestoreMerger + نوشتن `statusAfterRescan` روی SC) |
| `doEnqueue` | UC (FC و CC هر دو از طریق پورت صدا می‌زنند) |
| `statusAfterRescan` (متغیر) | SC (مالک) — UC می‌نویسد و همان‌جا مصرف می‌کند، `scanFolder` مصرف می‌کند؛ دقیقاً مثل امروز |

### دسته‌ها (CC)

| عضو | مقصد |
|---|---|
| `sets` (CategorySets) | CC |
| `startAddCategory`, `startEditCategory`, `dismissCategoryDialog`, `updateCategoryDialogName/Path`, `submitCategoryDialog` | CC |
| `removeCategory`, `moveCategoryPublic`, `moveCategory` (private) | CC |
| `openCategoryMenu`, `dismissCategoryMenu`, `onCategoryMenuAction` | CC |
| `applyCategoryFolderPath` | CC |
| `onCategoryTap`, `moveSelectedToCategory`, `onDigit` | CC (نوار دسته/میانبر اعداد — تصمیم در بخش ۴) |
| مجموعهٔ دسته‌ها: `startSaveCategorySet`, `dismissSaveCategorySet`, `saveCategorySet`, `startLoadCategorySet`, `dismissLoadCategorySet`, `chooseCategorySet`, `cancelReplaceMerge`, `applyCategorySet`, `exportCategorySetTo`, `importCategorySetFrom` | CC |
| آواتارها: `setCategoryAvatarImage`, `clearCategoryAvatar`, `avatarFileFor`, `centerCropSquare` | CC (استثنای Android: `Application` برای contentResolver/filesDir — بخش ۴) |
| `lastMoveRequestAt`, `lastKeyShortcutAt`, `moveEnqueuePending` | CC |
| `cleanupCategoryPrefs` | FC (مالک `_feedPrefs`)؛ CC با `forgetCategory: (String) -> Unit` صدا می‌زند |

### فید (FC)

| عضو | مقصد |
|---|---|
| `androidPrefs`, `_feedPrefs` / `feedPrefs` | FC (مالک انحصاری android_prefs.json) |
| `setSwipeLeftCategory`, `setSwipeRightCategory`, `toggleQuickCategory`, `saveFeedPrefs` (private) | FC |
| `sendPathToCategory`, `cancelPendingSend`, `undoFeedSend`, `undoFeedLast` | FC |
| `quickAddCategory` | FC |
| `bumpCategoryUsage` | FC (private) |
| `setFeedSoundOn`, `setFeedAutoplay`, `setFeedLoop`, `setFeedTypeFilter`, `setShowQuickDock`, `setSwipeGuideSeen` | FC |
| `setAppLanguage` | FC (تصمیم در بخش ۴ — state در FeedPrefs است) |
| `pendingSends`, `feedUndoStack` | FC |

### وضعیت‌های صرفاً UI (F — بدون منطق دامنه)

| عضو | مقصد |
|---|---|
| `openPreview`, `closePreview`, `notifyOpeningCancelled`, `notifyOpenedWithSystemPlayer`, `notifyCannotOpen` | F |
| `onTileTap`, `onTileLongPress`, `exitSelectionMode`, `selectAll`, `clearSelection` | F |
| `applySourceTreeUri`, `applyCategoryTreeUri`, `applySourcePickedPath`, `applyCategoryPickedPath`, `sourceTreeUriHint`, `categoryTreeUriHint`, `resolveTreeUriOrReport` | F (چسب Android: SAF/TreeUriResolver/permission) |

## ۲. state مشترک و مالک هر فیلد (نویسندهٔ مجاز)

`_state` همان یک `MutableStateFlow<SortUiState>` است (همان نمونه، همان ترتیب update ها — رفتار بیت‌به‌بیت حفظ می‌شود).
کنترل‌ها یک نمونهٔ مشترک از طریق سازنده می‌گیرند؛ حق نوشتن هر فیلد فقط برای مالکِ ثبت‌شدهٔ زیر:

| فیلد(SortUiState) | نویسنده(ها) |
|---|---|
| `candidateFolder`, `folderUserSelected`, `lastBrowseDir`, `folderSelectionEvent` | AS |
| `includeSubfolders` | AS |
| `thumbSize`, `theme` | AS |
| `categories`, `categoryDialogFor/Name/Path/Error`, `categoryMenuFor` | CC |
| `setSaveDialog`, `setLoadDialog`, `setFiles`, `pendingLoadSet` | CC |
| `files`, `scanning`, `foundCount`, `thumbGeneration` | SC (تولید) / UC (حذف ردیف در اتمام انتقال + ادغام undo) — همان دو نویسندهٔ امروز |
| `selection`, `selectionMode` | F (کاشی‌ها) / SC (ریست در اسکن) / UC (حذف src پس از انتقال) — همان سه نویسندهٔ امروز |
| `movingPaths`, `errorPaths`, `done`, `failed`, `queued`, `active`, `busy` | UC |
| `canUndo` | UC |
| `previewPath` | F |
| `confirmClearThumbs` | SC |
| `showAbout` | AS |
| `filterText`, `sortByName` | SC / AS |
| `status` | کانال مشترک پیام‌ها — هر کنترلر پیام دامنهٔ خودش را می‌گذارد (امروز هم همین است) |
| `feedUndoDepth`, `feedSentTotal` | FC |
| `feedPrefs` (StateFlow جدا) | FC انحصاری |

> توضیح حروف‌به‌حروفِ قاعدهٔ «دو کنترلر نباید یک MutableStateFlow را مستقیم تغییر دهند»: جداسازی فیزیکی flowها (combine) ترتیب انتشارات را عوض می‌کند و ریسک تغییر رفتار دارد؛ پس نمونهٔ flow دست‌نخورده می‌ماند و «مالکیت» در سطح فیلد با همین جدول قفل می‌شود. بازسازی flowها به تفکیک، کار یک refactor رفتاری است — نه این یکی.

## ۳. وابستگی کنترلرها (DAG — بدون چرخه)

```
ScanController(scope, state, scanCache, invalidateThumbsλ, thumbsDir, undoActiveλ)  → implements ScanPort
AppSettings(scope, state, store, deviceLanguageλ, scan: ScanPort)                   → implements ConfigPort
UndoController(scope, state, transfer: TransferPort, scan: ScanPort, scanMediaλ)
CategoryController(scope, state, sets, app: Application, config: ConfigPort, undo: UndoController, closePreviewλ, forgetCategoryλ)
FeedController(scope, state, loadPrefsλ, savePrefsλ, config: ConfigPort, undo: UndoController)
```

پورت‌ها (فایل `ui/controller/Ports.kt`): `ScanPort`، `TransferPort`، `ConfigPort` — فقط برای جداسازی مراحل و تست JVM؛ آداپتور واقعی‌شان در facade ساخته می‌شود. هیچ کنترلری Context/Application ندارد به‌جز CC (آواتار؛ BitmapFactory/ContentResolver ذاتاً Android است).

ترتیب ساخت در facade: `scan → undo → app → feed → category`؛ ترتیب مراحل طبق دستور کار: AppSettings → Scan → Undo → Category → Feed (در مرحلهٔ ۱ فراخوانی‌های اسکنِ AS با lambda به بدنهٔ موقت facade وصل است و در مرحلهٔ ۲ به SC ریسایم می‌شود؛ همین کار برای `forgetCategory` در مرحلهٔ ۴→۵).

## ۴. تصمیم‌های مستندشده (توابعی که مقصدشان از فهرست اولیه متفاوت است)

1. **خط لولهٔ انتقال → UC**: `doEnqueue`, `onEngineEvent`, `onTransferFinished`, `onTransferError`, `reconcileOrphanedTransfers`, `cancelTransfers` و سه collector موتور همه به چرخهٔ عمر بچِ UndoCoordinator گره خورده‌اند (open/expect/record/seal/adjustDropped). هم گرید هم فید از همین خط لوله می‌روند؛ خانهٔ مشترکشان UC است تا CC/FC از موتور بی‌نیاز بمانند.
2. **`setAppLanguage` → FC (نه AS)**: مقدار زبان در `FeedPrefs` (android_prefs.json) زندگی می‌کند و قاعدهٔ مالکیت انحصاری `_feedPrefs` را می‌شکند اگر AS بنویسدش؛ ضمناً چرخهٔ AS↔FC می‌ساخت. زبانِ config.json (`effectiveLanguage`) در AS می‌ماند.
3. **`moveSelectedToCategory`/`onCategoryTap`/`onDigit` → CC**: ارسال گرید به دستهٔ `idx` است؛ debounce های مربوطه هم همین‌جا. enqueue از طریق UC.
4. **`applyFilter` → SC**: `filterText` ورودی اسکن است و اسکن تغییرش را اجرا می‌کند (نه تنظیمات config-backed).
5. **پاک‌سازی کش تامبنیل → SC**: موتور تامبنیل در SC است و بعد از پاک‌سازی همان اسکن مجدد را اجرا می‌کند.
6. **`statusAfterRescan` مالکش SC است**: UC موقع `onUndoFinished` می‌نویسدش و بلافاصله مصرف می‌کند؛ `scanFolder` هم مصرف می‌کند — همان سه‌خطِ امروز، بدون تغییر ترتیب.
7. **preview/selection در facade می‌مانند**: state محض کاشی‌هاست بدون منطق دامنه؛ CC برای بستن پیش‌نمایش lambda می‌گیرد (نه وابستگی به facade).
8. **ثابت‌های عمومی در companion facade می‌مانند** (`SortViewModel.THUMB_MIN` و… در صفحه‌ها استفاده شده)؛ کنترلرها از همان‌جا می‌خوانند تا تک‌منبع بماند.

## ۵. مراحل اجرا

| مرحله | محتوا | کامیت |
|---|---|---|
| ۰ | همین سند — هیچ کدی جابه‌جا نمی‌شود | `refactor part 0: docs/REFACTOR_PLAN.md ...` |
| ۱ | AS + تست JVM منطق محض (`savedFolderRules`, `effectiveLanguage`) | `refactor part 1: AppSettings ...` |
| ۲ | SC + تست JVM اسکن واقعی روی پوشهٔ موقت | `refactor part 2: ScanController ...` |
| ۳ | UC + آداپتور TransferPort + تست JVM بازگردانی روی فایل واقعی | `refactor part 3: UndoController ...` |
| ۴ | CC + تست JVM CRUD/دیالوگ/منو | `refactor part 4: CategoryController ...` |
| ۵ | FC + تست JVM prefs/send/undo فید با fakeها | `refactor part 5: FeedController ...` |
| ۶ | تمیزکاری import، جدول اندازهٔ قبل/بعد، `versionCode 22 / versionName 1.5.3`، ورودی CHANGELOG فارسی «تغییر ساختاری، بدون تغییر رفتار» | `refactor part 6: cleanup + version 1.5.3` |

هدف اندازه: SortViewModel ≈ < ۴۰۰ خط، هر کنترلر ≈ < ۵۰۰ خط. گزارش نهایی: اندازهٔ قبل/بعد فایل‌ها، تست‌های جدید، و هر نکته‌ای که دیده شد ولی طبق قواعد دست نخورد.
