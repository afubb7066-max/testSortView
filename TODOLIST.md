# TODOLIST — برنامه گام‌به‌گام توسعه (SortView Android — نسخه ۳، Micro-Steps)

> **دستورالعمل اجباری برای هر هوش مصنوعی که روی این مخزن کار می‌کند:**
> 1. در هر پیام **فقط و فقط یک گام (`Sxx`)** را انجام بده و بعد **بایست** — هرگز دو گام را در یک پیام ترکیب نکن تا پاسخ قطع نشود (`output cut off`).
> 2. هر گام طوری خرد شده که معمولاً **۱ تا ۲ فایل کوچک (حداکثر ~۳۰۰–۴۰۰ خط) + تست JVM آن** است.
> 3. برای هر گام: یک شاخه کوتاه بساز (مثلاً `step/s03-backup-readme`) ← فایل‌ها را کامل بنویس (بدون کد نیمه‌کاره) ← PR باز کن ← صبر کن `Build APK` (شامل نگهبان حجم فایل و تست‌های JVM) سبز شود ← پس از مرج، تیک همان گام را `[x]` بزن و شماره کامیت را کنارش بنویس.
> 4. **سیاست محصولی قطعی (Android-First):** نسخه اندروید مستقل از دسکتاپ ویندوز است؛ هیچ اجباری به حفظ محدودیت‌های `config.json` دسکتاپ نیست. فقط مهاجرت ایمن کاربران فعلی اندروید (`v1.5.x`) و لایسنس GPL-3.0 / اشاره به پروژه مرجع حفظ شود.

---

## ۰) وضعیت دقیق کارهای قبلی `TODOLIST` تا امروز (`main` = `adc1da9` / `v1.5.3`)

| بخش قبلی `TODOLIST` | وضعیت فعلی | توضیح / گام‌های جایگزین |
|---|---|---|
| **P0.1** مرج `refactor-mvc` (`v1.5.3`) + رفع تست‌های CI | **✅ انجام و مرج‌شده** | روی `main` (`b1ea5cb`، ۱۷۶ تست سبز) |
| **P0.2** نگهبان حجم فایل در CI | **🔄 کدش کامل روی شاخه** | شاخه `p0-2-file-size-guard` (`5f5c0d5`) — فقط PR/مرج مانده ← **`S01`** |
| **P0.3** `AtomicJsonStore.kt` + ۱۰ تست JVM | **🔄 کدش کامل روی شاخه** | شاخه `p0-3-atomic-json-store` (`404d78a`) — فقط PR/مرج مانده ← **`S02`** |
| **P0.4** قوانین Android Auto Backup | **❌ انجام نشده** | ← **`S03`** |
| **فاز ۱ (`v1.6.0`)** نشست، مرورشده، انتخاب بازه‌ای، Undo ماندگار، خردکردن `FeedScreen` | **❌ انجام نشده** | خردشده به ۱۱ گام کوچک ← **`S04` تا `S14`** |
| **فاز ۲ (`v1.7.0`)** `FileProbe` و شناسایی/انتقال فایل‌های خراب | **❌ انجام نشده** | خردشده به ۸ گام کوچک ← **`S15` تا `S22`** |
| **فاز ۳ (`v1.8.0`)** مرتب‌سازی ۷ حالته، زیرپوشه تاریخ، فیلتر کیفیت | **❌ انجام نشده** | خردشده به ۷ گام کوچک ← **`S23` تا `S29`** |
| **فاز ۴ (`v1.9.0`)** ماژولارسازی `StoragePicker`/`SortScreen`/`PreviewDialog` + پولیش | **❌ انجام نشده** | خردشده به ۶ گام کوچک ← **`S30` تا `S35`** |

*(پایه فعلی روی `main` شامل کل `v0.1.0` تا `v1.5.3` است: فید عمودی Reels، آواتار دسته‌ها، سوایپ، انتخابگر تمام‌صفحه `v1.5.1`، کش اسکن `v1.5.2`، و ۵ کنترلر ماژولار `v1.5.3`.)*

---

## ۱) خط قرمزهای ثابت (حاکم بر همه گام‌ها)

- **[R1] سقف حجم فایل:** فایل `.kt` جدید حداکثر **۴۰۰ خط** (ترجیحاً ۲۰۰–۳۰۰ خط)؛ `SortViewModel.kt` فقط Facade نازک است.
- **[R2] عدم رشد فایل‌های بزرگ UI:** `FeedScreen.kt` (۱۵۸۹)، `StoragePickerScreen.kt` (۱۴۹۴)، `SortScreen.kt` (۱۲۰۰)، `PreviewDialog.kt` (۸۰۰) **نباید بزرگ‌تر شوند** و در گام‌های مشخص زیر خرد می‌شوند.
- **[R3] ایمنی مطلق فایل‌ها:** هرگز فایل کاربر خودکار حذف یا رونویسی نشود؛ تمام جابه‌جایی‌ها فقط از `TransferEngine` + `UndoController` عبور می‌کنند.
- **[R4] ایمنی پوشه در Undo:** فقط پوشه‌های ساخته‌شده در همان عملیات (`createdDirs`) که اکنون خالی‌اند هنگام Undo حذف شوند؛ هیچ پوشه از‌قبل‌موجودی هرگز پاک نشود.
- **[R5] بدون لگ روی Main Thread و اسکن عادی:** هیچ `stat`/`length()`/`lastModified()`/`BitmapFactory`/`MediaMetadataRetriever`/`ExifInterface` روی Main Thread یا هنگام اسکن عادی پوشه اجرا نشود.
- **[R6] ذخیره‌ساز یکپارچه:** همه فایل‌های JSON جدید روی `AtomicJsonStore` (`schemaVersion` + نوشتن اتمی + قفل همزمانی + `*.corrupt`) ساخته شوند.
- **[R7] تشخیص خرابی بدون مثبت کاذب:** Motion Photo، تغییر پسوند (`WRONG_EXTENSION`)، PDF رمزدار و کدک پشتیبانی‌نشده هرگز «قطعاً خراب» نیستند؛ انتقال فقط بعد از پیش‌نمایش و تأیید کاربر.
- **[R8] دو زبان + ۶ تم + RTL + عمودی:** هر متن جدید در `values/strings.xml` و `values-fa/strings.xml`، هماهنگ با ۶ تم و RTL؛ چیدمان ریل فید با `LayoutDirection.Ltr` و جهت صفحه قفل روی `portrait`.
- **[R9] هر گام منطقی = تست JVM:** هر موتور/ذخیره‌ساز/کنترلر جدید در همان گام یا گام بلافاصله بعد تست JVM دارد.

---

## ۲) فهرست گام‌به‌گام (۳۵ گام کوچک — هر گام = یک نوبت کوتاه)

### فاز ۰ — تکمیل زیرساخت پایه
- [ ] **S01 — مرج نگهبان حجم فایل (`P0.2`):**
  - باز کردن PR برای شاخه آماده `p0-2-file-size-guard` (`scripts/check-file-sizes.sh` + `config/file-size-baseline.txt` + گام CI در `build-apk.yml`)، تأیید سبز شدن CI و مرج در `main`.
  - *(اصلاح ریز اختیاری در همان PR یا بلافاصله بعد: مستثنی کردن `*/build/*` و `*/.gradle/*` در `find` و حذف `\r` از عدد خطوط `lines`.)*
- [ ] **S02 — مرج ذخیره‌ساز اتمی (`P0.3`):**
  - باز کردن PR برای شاخه آماده `p0-3-atomic-json-store` (`data/store/AtomicJsonStore.kt` + `AtomicJsonStoreTest.kt` با ۱۰ تست)، تأیید سبز شدن CI (با نگهبان حجم فایل) و مرج در `main`.
- [ ] **S03 — قوانین Auto Backup + به‌روزرسانی `README.md`:**
  - تنظیم `dataExtractionRules` / `fullBackupContent` برای حذف `sessions/`، `undo_journal.json` و `cache/` از Android Auto Backup.
  - به‌روزرسانی `README.md` از `v1.0.0` به وضعیت واقعی فعلی (فید Reels، انتخابگر تمام‌صفحه، کش اسکن، معماری ماژولار، سیاست Android-First).

---

### فاز ۱ — `v1.6.0`: ماژولارسازی `FeedScreen` + نشست فید + مرورشده + انتخاب بازه‌ای + Undo ماندگار

- [ ] **S04 — ماژولارسازی `FeedScreen.kt` (گام ۱ از ۲):**
  - استخراج شیت ارسال دسته‌ها (Instagram-style Share Sheet + افزودن سریع دسته) از `FeedScreen.kt` به `ui/feed/FeedSendSheet.kt` (صرفاً جابه‌جایی بدون تغییر رفتار) + کاهش عدد `FeedScreen.kt` در `config/file-size-baseline.txt`.
- [ ] **S05 — ماژولارسازی `FeedScreen.kt` (گام ۲ از ۲):**
  - استخراج دیالوگ تنظیمات فید و راهنمای سوایپ از `FeedScreen.kt` به `ui/feed/FeedSettingsDialog.kt` (بدون تغییر رفتار) + کاهش عدد `FeedScreen.kt` در `baseline`.
- [ ] **S06 — ذخیره‌ساز نشست هر پوشه (`data/session/FolderSessionStore.kt` + تست):**
  - ساخت `FolderSessionStore.kt` روی `AtomicJsonStore`: یک فایل مجزا برای هر پوشه در `filesDir/sessions/<SHA-256(canonicalPath)>.json` با سقف ۳۰ پوشه (LRU بر اساس `lastOpened`).
  - فیلدها: `schemaVersion`, `folderPath`, `lastOpened`, `lastViewedPath`, `lastViewedIndex`, `randomSeed`, `sortMode`, `activeFilter`, `reviewed: List<ReviewedEntry>` (`{path, size, mtime}`).
  - نوشتن `FolderSessionStoreTest.kt` (ذخیره/خواندن، LRU، فایل خراب، مسیرهای هم‌نام در شاخه‌های مختلف).
- [ ] **S07 — اتصال ذخیره و بازیابی موقعیت فید (Resume Last Viewed):**
  - ذخیره `lastViewedPath` و `lastViewedIndex` هنگام تغییر صفحه در `FeedScreen` (debounce ~۵۰۰ms) + `flush()` اجباری در `ON_STOP`.
  - هنگام باز شدن پوشه (چه از `ScanCache` و چه بعد از اسکن): باز کردن `VerticalPager` مستقیم روی `lastViewedPath` (و در نبود آن روی `lastViewedIndex` کلمپ‌شده).
  - *معیار:* بستن کامل برنامه و باز کردن دوباره ← ادامه از دقیقاً همان فایل.
- [ ] **S08 — منطق «مرور شد / رد کن» (Reviewed) + تست JVM:**
  - در `FeedController` (یا کلاس کمکی `ui/controller/FeedSessionController.kt` ≤ ۳۰۰ خط): متدهای `markReviewed(path)`، `undoReviewed(path)`، `clearReviewedForCurrentFolder()`، `toggleShowReviewed()`، فیلتر O(1) مسیرها در فید، و پاکسازی خودکار مسیرهای حذف‌شده فقط پس از اسکن کامل موفق (سقف ۵۰٬۰۰۰ مورد).
  - نوشتن تست واحد JVM (`FeedReviewedTest.kt`).
- [ ] **S09 — رابط کاربری «مرور شد» + منوی یکپارچه `ui/feed/FeedToolsSheet.kt`:**
  - افزودن دکمه «مرور شد» به ریل فید (حداکثر ۵ دکمه در ریل: ارسال، Undo، صدا، «مرور شد»، «ابزارها») + Snackbar «مرور شد — بازگردانی».
  - ساخت `ui/feed/FeedToolsSheet.kt` شامل شمارنده «X مرورشده»، سوییچ «نمایش مرورشده‌ها»، «پاک کردن مرورشده‌ها» (با تأیید) و جایگاه آماده برای بازه، مرتب‌سازی، فیلتر و فایل‌های خراب + رشته‌های `en`/`fa`.
- [ ] **S10 — منطق خالص انتخاب بازه‌ای + ارتقای `FeedUndoStack` به گروهی:**
  - ساخت `ui/feed/FeedRangeSelector.kt` (منطق خالص JVM: «از اول تا اینجا» `0..current`، «از اینجا تا آخر» `current..last`، «لنگر A→B» `min..max` روی لیست فیلترشده `feedFiles`) + `FeedRangeSelectorTest.kt`.
  - ارتقای `FeedUndoStack` از `ArrayDeque<String>` به `ArrayDeque<List<String>>` (ارسال تکی = لیست ۱ عضوی؛ هر بازه = یک ورودی واحد Undo) + به‌روزرسانی `FeedUndoStackTest.kt`.
- [ ] **S11 — منطق ارسال گروهی و پیش‌بررسی فضای خالی (`fs/TransferSpaceCheck.kt` + `FeedController`):**
  - ساخت `fs/TransferSpaceCheck.kt` (تشخیص انتقال بین‌حافظه‌ای داخلی↔SD و بررسی `Σ size × 1.05 ≤ usableSpace` روی `IO`) + تست JVM.
  - افزودن `sendPathsToCategory(paths, categoryPath)` در `FeedController` ← یک batch در `UndoController.doEnqueue` ← یک دور Undo واحد + بازگردانی کامل گروه در `undoFeedLast` + تست در فایل جدید `FeedBatchSendTest.kt`.
- [ ] **S12 — رابط انتخاب بازه‌ای در فید و گرید:**
  - ساخت `ui/feed/FeedRangeBanner.kt` (بنر زنده هنگام فعال بودن لنگر شروع) و `ui/feed/FeedRangeSheet.kt` (سه گزینه بازه‌ای + دیالوگ تأیید «X فایل (Y MB) به دسته Z منتقل شود؟» + هشدار بالای ۲۰۰ فایل).
  - پیمایش تمیز Pager بعد از ارسال بازه‌ای به اولین فایل بعد از بازه.
  - افزودن «انتخاب تا اینجا» در حالت انتخاب چندتایی نمای گرید (`SortScreen`) + رشته‌های `en`/`fa`.
- [ ] **S13 — ژورنال Undo ماندگار (`data/undo/UndoJournal.kt` + اتصال به `UndoController`):**
  - ساخت `UndoJournal.kt` روی `AtomicJsonStore` (`filesDir/undo_journal.json`، آخرین ۲۰ دور / ۷ روز: `{roundId, time, moves:[{src,dst}], createdDirs:[]}`) + `UndoJournalTest.kt`.
  - بارگذاری در شروع برنامه و تزریق به `UndoCoordinator` (رد کردن شفاف فایل‌هایی که دیگر در `dst` نیستند).
- [ ] **S14 — انتشار نسخه `v1.6.0`:**
  - افزایش `versionCode` / `versionName = "1.6.0"`، تکمیل `CHANGELOG.md` (با بخش «نیاز به تأیید روی دستگاه»)، تأیید سبز بودن `Build APK` + `Release APK`، و اجرای چک‌لیست دستگاه **الف‑۱**.

---

### فاز ۲ — `v1.7.0`: زیرساخت `FileProbe` و شناسایی/انتقال فایل‌های خراب

- [ ] **S15 — مدل‌ها و کش واحد پروب (`media/probe/ProbeModels.kt` + `ProbeCache.kt`):**
  - تعریف `IntegrityStatus` (`OK`, `DEFINITELY_CORRUPT`, `SUSPECT`, `WRONG_EXTENSION`, `UNSUPPORTED`)، `ProbeDepth` (`QUICK`, `DEEP`) و `ProbeResult(kind, width?, height?, durationMs?, integrity, reasonKey, probeVersion)`.
  - ساخت `ProbeCache.kt` در `cacheDir/probe/` با کلید `canonicalPath|size|mtime|probeVersion|depth` + `ProbeCacheTest.kt`.
- [ ] **S16 — Walkerهای خالص JVM (گام ۱): `Sniffer.kt` + `JpegWalker.kt` + `PngWalker.kt` + تست:**
  - `Sniffer.kt`: ۰ بایت، ۴KB ابتدایی تمام‌صفر، تشخیص HTML/JSON/متن در فایل باینری، و تشخیص `WRONG_EXTENSION` (مثلاً PNG/WebP با پسوند `.jpg` ← سالم + یادداشت!).
  - `JpegWalker.kt`: پیمایش قطعه‌ها؛ **حمایت از Motion Photo / MPF** (داده بعد از `FF D9` هرگز به‌تنهایی «قطعاً خراب» نیست).
  - `PngWalker.kt`: امضای PNG و پیمایش چانک‌ها تا `IEND`.
  - تست واحد JVM (`ImageWalkersTest.kt`).
- [ ] **S17 — Walkerهای خالص JVM (گام ۲): `Mp4AtomWalker.kt` + `RiffWalker.kt` + `ZipTailReader.kt` + تست:**
  - `Mp4AtomWalker.kt`: پیمایش اتم‌های سطح بالا (پشتیبانی `size == 1` ۶۴ بیتی و `size == 0` تا انتها) و تشخیص نبود `moov` یا اتم بزرگ‌تر از فایل.
  - `RiffWalker.kt`: بررسی ساختار WAV/WebP.
  - `ZipTailReader.kt`: بررسی EOCD و Central Directory برای `zip/docx/xlsx/pptx/epub/apk`.
  - تست واحد JVM (`ContainerWalkersTest.kt`).
- [ ] **S18 — پروب‌های اندروید و هسته `FileProbe.kt` + تست کامل:**
  - پیاده‌سازی `ImageProbe.kt` (`inJustDecodeBounds` + `ImageDecoder`/`OnPartialImageListener` در `DEEP`)، `VideoProbe.kt` (`MediaExtractor`/`MediaMetadataRetriever`؛ نبود کدک فقط `SUSPECT` نه `DEFINITELY_CORRUPT`)، `AudioProbe.kt`، `PdfProbe.kt` (`%PDF-`/`%%EOF`/`PdfRenderer`؛ **PDF رمزدار هرگز خراب نیست**) و `FileProbe.kt`.
  - نوشتن `FileIntegrityCheckerTest.kt` پوشش‌دهنده تمام سناریوهای جدول قواعد.
- [ ] **S19 — اسکنر موازی و لیست نادیده (`IntegrityScanner.kt` + `IntegrityIgnoreStore.kt`):**
  - `IntegrityScanner.kt`: اجرا روی `Dispatchers.IO` با `Semaphore(2)`، پیشرفت زنده، لغو فوری، رد فایل‌های در حال دانلود (`.crdownload/.part/.tmp/.download/.partial` و تغییر `< ۲ دقیقه`)، مکث در `ON_STOP`/باتری `< ۱۵٪`/گرما.
  - `data/integrity/IntegrityIgnoreStore.kt` روی `AtomicJsonStore` (`filesDir/integrity_ignore.json` با کلید `path|size|mtime`) + تست JVM.
- [ ] **S20 — صفحه مرور و انتقال فایل‌های خراب (`ui/integrity/CorruptFilesScreen.kt`):**
  - انتخاب «سریع (پیشنهادی) / عمیق» ← پیشرفت و لغو ← صفحه مرور با دو تب **«قطعاً خراب (N)»** (پیش‌فرض تیک‌خورده) و **«مشکوک (M)»** (پیش‌فرض بدون تیک).
  - نمایش تامبنیل، حجم، دلیل دقیق، دکمه **«سالم است، نادیده بگیر»**، انتخاب دسته مقصد (یا ساخت دسته «فایل‌های خراب»)، و انتقال از طریق همان مسیر ایمن گروهی فاز ۱ (تأیید + پیش‌بررسی فضا + Undo واحد) + رشته‌های `en`/`fa`.
- [ ] **S21 — نقاط ورود و کارت خطای فید:**
  - افزودن دکمه «یافتن فایل‌های خراب» در `HomeSetupScreen`، منوی `SortScreen` و `FeedToolsSheet`.
  - در `FeedScreen`: وقتی پخش/نمایش فایلی واقعاً شکست خورد، نمایش دکمه سریع «ارسال به دسته» و «نادیده بگیر» روی همان کارت خطا.
- [ ] **S22 — انتشار نسخه `v1.7.0`:**
  - افزایش `versionCode` / `versionName = "1.7.0"`، `CHANGELOG.md`، CI سبز، و اجرای مجموعه نمونه اجباری **پیوست الف‑۲**.

---

### فاز ۳ — `v1.8.0`: مرتب‌سازی پیشرفته، زیرپوشه خودکار تاریخ و فیلتر کیفیت

- [ ] **S23 — موتور مرتب‌سازی پیشرفته (`ui/feed/FeedSortEngine.kt` + کش `size/mtime`):**
  - `enum FeedSortMode { NAME, TYPE, NEWEST, OLDEST, LARGEST, SMALLEST, RANDOM }`.
  - خواندن `size`/`mtime` فقط هنگام انتخاب حالت تاریخ/حجم (روی `IO`) و ذخیره آن در `ScanCache` (ارتقای نسخه کش).
  - ترتیب پایدار (تساوی با نام طبیعی) + تست JVM (`FeedSortEngineTest.kt`).
- [ ] **S24 — اتصال مرتب‌سازی به فید و گرید:**
  - ذخیره `sortMode` و `randomSeed` در `FolderSessionStore` (ثبات ترتیب `RANDOM` پس از بستن برنامه + دکمه «بُر زدن مجدد»)، حفظ لنگر Pager روی فایل جاری هنگام تغییر مرتب‌سازی، و UI انتخاب مرتب‌سازی در `FeedToolsSheet` و گرید + رشته‌های `en`/`fa`.
- [ ] **S25 — موتور زیرپوشه خودکار تاریخ (`fs/DateSubfolderResolver.kt` + تست):**
  - فرمت‌ها: `OFF`, `YYYY`, `YYYY_MM` (`2026-12`), `YYYY_SLASH_MM` (`2026/2026-12`), `YYYY_MM_DD`.
  - ترتیب منبع تاریخ (منطقه زمانی محلی): ۱) EXIF `DateTimeOriginal` عکس ← ۲) متادیتای تاریخ ویدیو/صوت ← ۳) تاریخ داخل نام فایل (`IMG_20240101_...`، `PXL_...`، واتس‌اپ `IMG-20240101-WA...`) ← ۴) `lastModified`؛ رد تاریخ `< ۱۹۹۰` یا `> فردا` ← fallback به `unknown-date`.
  - نوشتن `DateSubfolderResolverTest.kt`.
- [ ] **S26 — اتصال زیرپوشه تاریخ به انتقال، Undo (`createdDirs`) و تنظیمات:**
  - محاسبه زیرپوشه تاریخ روی `IO` فقط برای فایل‌های در حال ارسال، ثبت `createdDirs` در `UndoController` و `UndoJournal`.
  - در Undo: حذف **فقط** پوشه‌های موجود در `createdDirs` که اکنون خالی‌اند (قاعده R4) + تست JVM (پوشه از‌قبل‌موجود خالی باید بماند!).
  - افزودن تنظیم کلی + override به‌ازای هر دسته در UI تنظیمات/دیالوگ دسته + رشته‌های `en`/`fa`.
- [ ] **S27 — موتور فیلتر کیفیت، حجم و تاریخ (`ui/feed/FeedQualityFilter.kt` + تست):**
  - منطق خالص فیلتر ترکیبی سوار بر `FileProbe`/`ProbeCache`: حجم (min/max)، رزولوشن تصویر (`inJustDecodeBounds`)، مدت ویدیو، و بازه تاریخ.
  - نوشتن `FeedQualityFilterTest.kt`.
- [ ] **S28 — رابط کاربری فیلتر (`ui/feed/FeedFilterSheet.kt`):**
  - شیت تمیز با چیپ‌های آماده (`< ۱۰۰KB`، `< ۱MB`، `> ۱۰MB`، `> ۵۰MB`، `> ۲۰۰MB`؛ عکس کم‌کیفیت `< ۴۸۰p`؛ ویدیو `< ۵ث`/`< ۳۰ث`/`> ۵د`؛ امروز/۷ روز/۳۰ روز/دلخواه).
  - نمایش بنر تدریجی هنگام تکمیل `FileProbe`، چیپ فیلتر فعال بالای فید + دکمه یک‌ضربه‌ای «پاک کردن همه فیلترها»، ذخیره در نشست پوشه + رشته‌های `en`/`fa`.
- [ ] **S29 — انتشار نسخه `v1.8.0`:**
  - افزایش `versionCode` / `versionName = "1.8.0"`، `CHANGELOG.md`، CI سبز، و اجرای چک‌لیست دستگاه **الف‑۳**.

---

### فاز ۴ — `v1.9.0`: ماژولارسازی کامل بقیه فایل‌های بزرگ UI + پولیش نهایی

- [ ] **S30 — ماژولارسازی `StoragePickerScreen.kt` (گام ۱ از ۲):**
  - استخراج داشبورد حافظه‌ها و کارت‌های حجم به `ui/picker/StorageDashboard.kt` + ثبت مسیر SAF (`OpenDocumentTree`) در `recentPickerPaths` + کاهش baseline.
- [ ] **S31 — ماژولارسازی `StoragePickerScreen.kt` (گام ۲ از ۲):**
  - استخراج مرورگر پوشه/فایل، نوار مسیر (Breadcrumb) و دیالوگ‌ها به `ui/picker/FolderBrowserView.kt` و `ui/picker/PickerDialogs.kt` + نمایش حجم فایل‌های بدون پسوند شناخته‌شده + کاهش baseline.
- [ ] **S32 — ماژولارسازی `SortScreen.kt`:**
  - استخراج نمای گرید و نوار دسته‌ها به `ui/grid/SortGridContent.kt` و `ui/grid/CategoryBar.kt` (بدون تغییر رفتار) + کاهش baseline.
- [ ] **S33 — ماژولارسازی `PreviewDialog.kt`:**
  - استخراج پنل‌های پیش‌نمایش (`Image`/`Video`/`Audio`/`Pdf`/`Text`) به پکیج `ui/preview/` (بدون تغییر رفتار) + کاهش baseline.
- [ ] **S34 — صفحه تنظیمات یکپارچه + دسترس‌پذیری + عیب‌یابی:**
  - ساخت `ui/settings/SettingsScreen.kt` (جمع کردن همه تنظیمات در یک جای واحد؛ `FeedToolsSheet` فقط میان‌بر باشد).
  - افزودن `contentDescription` دو زبانه و لمس `>= 48dp` برای همه دکمه‌های آیکونی؛ غنی‌سازی گزارش «درباره» با آمار اسکن/probe و تعداد خام `listFiles()` در برابر فیلترشده + دکمه کپی.
- [ ] **S35 — بنچمارک کارایی، بازبینی R8 و انتشار نسخه `v1.9.0`:**
  - تست کارایی روی پوشه شلوغ (باز شدن از کش `< ۱ث`، ارسال گروهی بدون لگ)، بازبینی `proguard-rules.pro` روی APK ریلیز، `CHANGELOG.md`، انتشار **`v1.9.0`** و اجرای **پیوست الف‑۴**.

---

## ۳) موارد خارج از محدوده (فعلاً پیاده نشوند)
- ⏸️ یافتن فایل‌های تکراری (Duplicate Finder).
- 🚫 سطل زباله داخلی / حذف خودکار ۳۰ روزه (کاربر می‌تواند دسته معمولی «حذف‌شده‌ها» بسازد).
- 🚫 هر قابلیت ابری، شبکه‌ای، آپلود فایل یا تلمتری.

---

## پیوست الف — چک‌لیست تست روی گوشی واقعی

- **الف‑۱ (پس از `S14` — `v1.6.0`):** بستن کامل و باز کردن ← فید روی همان فایل؛ «مرور شد» + Undo؛ «از اول تا اینجا» روی ۴۰ فایل + یک Undo؛ لنگر معکوس؛ انتقال به SD با فضای ناکافی ← خطای شفاف؛ kill پس از انتقال ← کارکرد Undo ماندگار.
- **الف‑۲ (پس از `S22` — `v1.7.0`) — مجموعه نمونه اجباری:** Motion Photo سامسونگ/پیکسل؛ PNG با `.jpg`؛ HTML با `.jpg`؛ MP4 بریده در ۷۰٪؛ MP4 سالم با `moov` در انتها؛ فایل ۰ بایت؛ PDF رمزدار؛ HEIC؛ ZIP/DOCX سالم و بریده؛ فایل در حال دانلود ← فقط فایل‌های بریده/۰ بایت/HTML/ZIP خراب «قطعاً خراب» باشند؛ بقیه سالم/پشتیبانی‌نشده/ردشده.
- **الف‑۳ (پس از `S29` — `v1.8.0`):** هر ۷ مرتب‌سازی؛ ثبات `RANDOM` بعد از بستن/باز کردن؛ مرتب‌سازی حجم بدون فریز؛ زیرپوشه تاریخ + Undo با پوشه از‌قبل‌موجود خالی (بماند) و ساخته‌شده (پاک شود)؛ فیلترهای حجم/رزولوشن/مدت/تاریخ.
- **الف‑۴ (دودآزمون APK ریلیز R8 — پس از `S35`):** پخش ویدیو/صوت، GIF متحرک، تامبنیل ZIP/7z/PDF، تغییر زبان و ۶ تم، آواتارها، سرویس انتقال با اعلان، فونت ۱٫۳× و TalkBack، گزارش «درباره».
