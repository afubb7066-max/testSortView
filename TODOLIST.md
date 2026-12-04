# TODOLIST — نقشه اجرایی گام‌به‌گام (SortView Android — نسخه ۴ نهایی)

> **راهنمای اجباری برای هوش مصنوعی / توسعه‌دهنده:**
> این فایل تنها مرجع رسمی اجرای کارها روی مخزن `afubb7066-max/testSortView` است.
> **سیاست محصولی قطعی (Android-First):** نسخه اندروید مستقل از دسکتاپ ویندوز است؛ هیچ قیدی برای سازگاری `config.json` با دسکتاپ وجود ندارد. فقط ارتقای ایمن کاربران فعلی اندروید (`v1.5.x`) و لایسنس GPL-3.0 / اشاره به پروژه مرجع حفظ شود.

---

## ۰) مشخصات فنی واقعی مخزن (به‌روزشده با آخرین وضعیت `main`)

- **شاخه `main` (مبنا):** کامیت `0e5f697` (مرج PR #1 تا PR #10) — در `build.gradle.kts` نسخه **`1.6.2`** (`versionCode = 23`)، `PROBE_VERSION = 2`، کل ۲۰۷ تست JVM سبز ✅
- **وضعیت رلیزهای گیت‌هاب:**
  - `v1.6.1` (`c0cec63`): APK امضاشده (~۴.۲ مگابایت) دارد، ولی از کد قدیمی‌تر ساخته شده (`versionName = 1.5.3 / versionCode = 22`) و ۱۴ مثبت کاذب قبلی را دارد — **برای تست قابلیت فایل خراب استفاده نشود**.
  - `v1.6.0`: بدون APK (ساختش پیش از PR #9 شکست خورده بود — بهتر است پاک شود).
  - `v1.6.2` (`0e5f697`): هنوز تگ/رلیز ندارد؛ پس از رفع باگ `ZipWalker.kt` و `ON_START` باید مستقیماً با **`v1.6.3`** (`versionCode = 24`) منتشر شود.
- **زنجیره ابزار:** AGP `8.7.3` | Kotlin `2.0.21` | Gradle `8.10.2` | JDK `17`
- **SDK:** `minSdk = 26` | `targetSdk = 35` | `compileSdk = 35`
- **دسترسی به فایل‌ها:** دسترسی مستقیم `java.io.File` با `MANAGE_EXTERNAL_STORAGE` (مسیر اصلی برای داخلی، کارت SD و USB OTG از طریق `StorageVolumes.kt`) + پشتیبان SAF (`OpenDocumentTree` ← تبدیل به مسیر واقعی در `TreeUriResolver.kt`).
- **معماری فعلی:** `SortViewModel.kt` (۶۲۹ خط، Facade) + ۵ کنترلر در `ui/controller/` (`AppSettings`, `CategoryController`, `FeedController`, `ScanController`, `UndoController`, `Ports`) + زیرسیستم `media/probe/` (۱۰ فایل) + `data/integrity/` (۱ فایل) + `ui/integrity/` (۴ فایل).

---

## ۰.۵) خلاصه وضعیت زنده کارها (کامل / دارای مشکل باز / انجام‌نشده)

### ✅ کارهای کامل‌شده و تأییدشده (۱۰ گام)
- **فاز ۰:** `S01` (نگهبان حجم فایل و baseline در CI)، `S02` (`AtomicJsonStore` + ۱۰ تست).
- **فاز ۲ (هسته Probe و اسکنر — تأییدشده روی ۷۵ نمونه واقعی در حالت Quick بدون مثبت کاذب):**
  - `S19` (`ProbeModels.kt` با `PROBE_VERSION = 2` + `ProbeSource.kt`)
  - `S20` (`ProbeCache.kt` روی `AtomicJsonStore`)
  - `S21` (`Sniffer.kt` — شامل اصلاح `v1.6.2`: استثنای `svg` از قاعده HTML-در-باینری و جست‌وجوی `%PDF-` در ۱۰۲۴ بایت اول)
  - `S22` (`ImageWalkers.kt`: `JpegWalker` با پشتیبانی Motion Photo + `PngWalker` با Deep CRC)
  - `S23` (`ContainerWalkers.kt`: `RiffWalker` با WAV pipe/`size=0` + `Mp4AtomWalker` با تریلر انتهایی/سامسونگ `SEFH…SEFT` + `PdfStructureWalker` با جست‌وجوی `%PDF-` در ۱۰۲۴ بایت اول)
  - `S25` (`AndroidProbes.kt` با `PlatformProbeDelegate` و رعایت قانون R7)
  - `S26` (`FileProbe.kt` هماهنگ‌کننده یکپارچه + تست‌های JVM در `WalkersAndSnifferTest` / `FileProbeAndScannerTest` / `ZipAndRegressionProbeTest`)
  - `S27` (`IntegrityIgnoreStore.kt` + `IntegrityScanner.kt` با `Semaphore(2)` و تعویق `.part`/فایل‌های `< ۲ دقیقه`)

### ⚠️ کارهای پیاده‌سازی‌شده ولی هنوز دارای باگ یا نقص باز (اولویت اصلاح برای `v1.6.3`)
1. **`S24` — `ZipWalker.kt` (باگ ریگرسیون در حالت Deep):**
   - حالت **Quick** کاملاً سالم است (۰ مثبت کاذب روی ZIP با صفر/داده انتهایی، پیشوند SFX، ZIP خالی ۲۲ بایتی و بریده‌شده ۶۰٪).
   - **باگ باز در `verifyDeepZip`:** داخل `stream.use { input -> ... }` عبارت `return@use ProbeResult(SUSPECT, ZIP_BOMB_LIMIT)` فقط از `stream.use` داخلی خارج می‌شود نه از `zf.use` بیرونی؛ نتیجه دور ریخته می‌شود، جریان نیمه‌خوانده به چک CRC می‌رسد و فایل سالم (مثل `zip_highratio.zip` یا ZIP سالم ۳۰۰MB) به‌اشتباه **`DEFINITELY_CORRUPT`** می‌شود.
   - **کار لازم برای بسته شدن:** برچسب‌گذاری `zf.use zipUse@{ ... }` (یا متغیر `verdict`)، تزریق‌پذیر کردن `MAX_DEEP_UNCOMPRESSED_BYTES` و `MAX_DEEP_RATIO` برای تست، و افزودن تست‌های JVM (ZIP ۵MB صفر ← `SUSPECT`، سقف حجم تزریقی ← `SUSPECT`، تغییر ۱ بایت داده ← `DEFINITELY_CORRUPT`، رمزدار/bzip2/LZMA ← `UNSUPPORTED`).
2. **`S29` — `CorruptFilesScreen.kt` (نقص چرخه عمر `ON_STOP` / `ON_START`):**
   - رابط اسکن سریع/عمیق، نوار پیشرفت، دو تب «قطعاً خراب» و «مشکوک»، فیلتر نوع، دکمه «سالم است» و پیش‌انتخاب محدود به عکس/ویدیو پیاده‌سازی شده‌اند.
   - **نقص باز:** در `ON_STOP` اسکن خودکار `scanner.pause()` می‌شود، اما در `ON_START` اگر مکث ناشی از چرخه عمر بوده باشد `scanner.resume()` فراخوانی نمی‌شود.
3. **`S30` — انتقال و نقاط ورود فایل‌های خراب (نیمه‌کامل):**
   - **انجام‌شده:** `CorruptMoveSheet.kt` (شیت آواتارهای دایره‌ای + ساخت سریع دسته «فایل‌های خراب» + دیالوگ تأیید + Snackbar با Undo)، متد `SortViewModel.movePathsToCategory` (روی `UndoController.doEnqueue`) و دکمه ورود در `HomeSetupScreen.kt` / `MainActivity.kt`.
   - **باقی‌مانده:** اتصال به ژورنال Undo مقاوم در برابر Crash (`S15`)، نقطه ورود از `FeedToolsSheet` (`S10`) و نمای گرید، کارت خطای سریع در `FeedScreen`، و نشانگر نتایج Quick Scan خودکار (`S28`).
4. **رلیز و تست دستگاه واقعی (`[DEVICE]`):**
   - هنوز APK اصلاح‌شده منتشر نشده (باید پس از رفع موارد ۱ و ۲ با **`v1.6.3` / `versionCode = 24`** تگ و `Release APK` ساخته شود و `v1.6.0` خالی پاک شود).
   - بخش دکودرهای اندروید (`BitmapFactory` / `ImageDecoder` / `MediaExtractor` / `PdfRenderer`) و UI هنوز روی گوشی واقعی تست نشده‌اند.

### ❌ کارهای هنوز انجام‌نشده (۳۴ گام کامل + بخش باقی‌مانده `S30`)
- **فاز ۰ (۱ گام):** `S03` (قوانین Android Auto Backup).
- **فاز ۱ — `v1.6.0` (۱۵ گام، هیچ‌کدام شروع نشده):** `S04` تا `S18` (ماژولارسازی `FeedScreen`/`SortScreen`، نشست پوشه + Resume، «مرور شد» + `FeedToolsSheet`، ژورنال Undo مقاوم در برابر Crash، انتخاب بازه‌ای در فید و گرید + ارسال گروهی و بررسی فضا).
- **فاز ۲ — باقی‌مانده (۲ گام + بخش باقی‌مانده `S30`):** `S28` (مکث روی باتری `< ۱۵٪` و گرما + Quick Scan خودکار پس‌زمینه)، باقی‌مانده `S30`، و `S31` (انتشار نهایی فاز ۲ + چک `[DEVICE]`).
- **فاز ۳ — `v1.8.0` (۸ گام، شروع نشده):** `S32` تا `S39` (مرتب‌سازی ۷ حالته + `FileMeta`، استخراج و زیرپوشه خودکار تاریخ، فیلتر کیفیت/حجم/تاریخ).
- **فاز ۴ — `v1.9.0` (۸ گام، شروع نشده):** `S40` تا `S47` (تکمیل ماژولارسازی `FeedScreen`/`StoragePickerScreen`/`SortScreen`/`PreviewDialog`، تنظیمات یکپارچه، دسترس‌پذیری و بنچمارک).

---

## ۱) قوانین اجرای هوش مصنوعی (الزامی برای تمام گام‌ها)

1. **فقط یک گام در هر نوبت:** در هر پیام **دقیقاً یک گام (`Sxx`)** را کامل کن، PR بزن و **بایست**. جلوتر رفتن یا ترکیب دو گام ممنوع است.
2. **ابتدا سورس را بخوان:** پیش از کدنویسی هر گام، فایل‌های مرتبط را کامل بخوان؛ هرگز بر اساس حدس یا کامنت‌های قدیمی کد نزن.
3. **محدوده دقیق:** فقط فایل‌های مجاز همان گام را ایجاد یا ویرایش کن؛ کد را کامل بنویس (بدون فایل نیمه‌کاره یا import گم‌شده).
4. **دستور تأیید ثابت هر گام:**
   ```bash
   bash scripts/check-file-sizes.sh && cd android && gradle testDebugUnitTest && gradle assembleDebug
   ```
   تا زمانی که تست‌ها و CI سبز نشده‌اند، گام بعدی را شروع نکن و تیک `[x]` نزن.
5. **تفکیک تست دستگاه واقعی:** موارد دارای برچسب **`[DEVICE]`** کار کاربر روی گوشی واقعی هستند؛ هوش مصنوعی هرگز آن‌ها را بدون تأیید کاربر تمام‌شده اعلام نکند.
6. **اگر حین اجرا به مشکل معماری برخوردی:** گزارش کن و راه‌حل پیشنهاد بده؛ بدون اجازه محدوده گام‌های بعدی را عوض نکن.

---

## ۲) خط قرمزهای معماری و ایمنی

- **[R1] سقف حجم فایل:** فایل `.kt` جدید حداکثر **۴۰۰ خط** (ترجیحاً ۲۰۰–۳۵۰ خط). `SortViewModel.kt` فقط Facade نازک است.
- **[R2] عدم رشد فایل‌های بزرگ UI:** `FeedScreen.kt` (۱۵۸۹)، `StoragePickerScreen.kt` (۱۴۹۴)، `SortScreen.kt` (۱۲۰۰)، `PreviewDialog.kt` (۸۰۰) **نباید بزرگ‌تر شوند**. پیش از افزودن قابلیت جدید به هر صفحه بزرگ، مسئولیت مرتبط از آن استخراج شود.
- **[R3] ایمنی مطلق فایل‌ها:** هرگز فایل کاربر را خودکار حذف یا رونویسی نکن. تمام جابه‌جایی‌ها از `TransferEngine` + `UndoController` + `UndoJournal` عبور می‌کنند.
- **[R4] ایمنی پوشه در Undo:** فقط پوشه‌های ساخته‌شده در همان عملیات (`createdDirs`) که اکنون خالی‌اند هنگام Undo حذف شوند؛ هیچ پوشه از‌قبل‌موجودی هرگز پاک نشود.
- **[R5] بدون لگ روی Main Thread و اسکن عادی:** هیچ `stat` / `length()` / `lastModified()` / `BitmapFactory` / `MediaMetadataRetriever` / `ExifInterface` روی Main Thread یا وسط اسکن عادی پوشه اجرا نشود.
- **[R6] ذخیره‌ساز یکپارچه:** همه فایل‌های JSON جدید روی `AtomicJsonStore` (`schemaVersion` + نوشتن اتمی `tmp+fsync+rename` + قفل همزمانی + `*.corrupt`) ساخته شوند.
- **[R7] قواعد ضد مثبت‌کاذب در تشخیص خرابی:**
  - شکست دیکدر (`BitmapFactory` / `ImageDecoder` / `MediaExtractor` / `MediaMetadataRetriever`) **به‌تنهایی هرگز `DEFINITELY_CORRUPT` نیست** (فقط `SUSPECT` یا `UNSUPPORTED`).
  - عکس **Motion Photo / MPF** (داده ویدیو بعد از `FF D9`) سالم است، نه خراب.
  - فایل با پسوند اشتباه (مثلاً PNG یا WebP با `.jpg`) ← **`WRONG_EXTENSION`** (سالم + یادداشت)، نه خراب.
  - **PDF رمزدار** و **HEIC** بدون دیکدر سازگار ← **`UNSUPPORTED`**، هرگز خراب نیستند.
  - **فایل ۰ بایتی** و **۴KB ابتدایی تمام‌صفر (`0x00`)**: فقط برای فرمت‌های شناخته‌شده با ساختار/امضای اجباری (تصویر/ویدیو/صوت/PDF/ZIP) ← `DEFINITELY_CORRUPT`؛ برای پسوند ناشناخته یا فایل‌های نشانگر مثل `.nomedia` ← `UNSUPPORTED` یا `SUSPECT`.
  - **PNG با CRC نامعتبر** در حالت Deep ← `SUSPECT` (نه قطعی).
  - **فایل‌های در حال دانلود/نوشتن** (`.part/.crdownload/.tmp/.download/.partial` یا تغییریافته کمتر از ۲ دقیقه پیش): اسکن آن‌ها به تعویق بیفتد (نه خراب، نه نادیده‌گرفتن دائمی).
  - **تغییر فایل حین Probe:** پس از پایان Probe دوباره `size/mtime` چک شود؛ اگر عوض شده بود نتیجه کش نشود.
  - **محافظ Zip Bomb در حالت Deep:** سقف صریح برای حجم بازشده، تعداد ورودی‌ها، نسبت فشرده‌سازی و زمان هر فایل.
- **[R8] دو زبان + ۶ تم + RTL + عمودی:** همه متون جدید در `values/strings.xml` و `values-fa/strings.xml`، سازگار با ۶ تم و RTL؛ ریل فید با `LayoutDirection.Ltr` و جهت صفحه قفل روی `portrait`.

---

## ۳) نقشه گام‌به‌گام (۴۷ گام اتمیک — `S01` تا `S47`)

### فاز ۰ — تثبیت زیرساخت پایه (`S01`–`S03`)

- [x] **S01 — مرج نگهبان حجم فایل در CI (`P0.2`)**
  - **پیش‌نیاز:** ندارد (شاخه `p0-2-file-size-guard` در `5f5c0d5` آماده است).
  - **فایل‌ها:** `scripts/check-file-sizes.sh`، `config/file-size-baseline.txt`، `.github/workflows/build-apk.yml`.
  - **کار:** باز کردن PR برای `p0-2-file-size-guard`، مستثنی کردن `*/build/*` و `*/.gradle/*` در `find` و حذف `\r` از `lines` (اصلاح ریز)، سبز شدن CI و مرج در `main`.

- [x] **S02 — مرج ذخیره‌ساز اتمی (`P0.3`)**
  - **پیش‌نیاز:** `S01` (شاخه `p0-3-atomic-json-store` در `404d78a` آماده است).
  - **فایل‌ها:** `data/store/AtomicJsonStore.kt`، `AtomicJsonStoreTest.kt`.
  - **کار:** باز کردن PR برای `p0-3-atomic-json-store`، تأیید سبز شدن CI (شامل ۱۰ تست جدید و نگهبان حجم فایل) و مرج در `main`.

- [ ] **S03 — قوانین Android Auto Backup**
  - **پیش‌نیاز:** `S02`.
  - **فایل‌ها:** `AndroidManifest.xml`، `res/xml/data_extraction_rules.xml` (API 31+)، `res/xml/backup_rules.xml` (API ≤30).
  - **کار:** حذف `sessions/`، `reviewed/`، `undo_journal.json` و `cache/` از Auto Backup (تنظیمات اصلی و آواتارها بمانند).
  - **پذیرش:** بیلد دیباگ و تست‌ها سبز.

---

### فاز ۱ — `v1.6.0`: ماژولارسازی پیش‌نیاز + نشست + مرورشده + Undo مقاوم در برابر Crash + انتخاب بازه‌ای (`S04`–`S18`)

- [ ] **S04 — ماژولارسازی `FeedScreen.kt` (گام ۱): استخراج شیت ارسال**
  - **پیش‌نیاز:** `S01`.
  - **فایل‌ها:** `ui/feed/FeedSendSheet.kt` (جدید)، `ui/FeedScreen.kt`، `config/file-size-baseline.txt`.
  - **کار:** انتقال شیت ارسال دسته‌ها (آواتارهای دایره‌ای + افزودن سریع دسته) بدون تغییر رفتار و کاهش baseline `FeedScreen.kt`.

- [ ] **S05 — ماژولارسازی `FeedScreen.kt` (گام ۲): استخراج تنظیمات و راهنمای سوایپ**
  - **پیش‌نیاز:** `S04`.
  - **فایل‌ها:** `ui/feed/FeedSettingsDialog.kt` (جدید)، `ui/FeedScreen.kt`، `config/file-size-baseline.txt`.
  - **کار:** انتقال دیالوگ تنظیمات فید و راهنمای سوایپ بدون تغییر رفتار و کاهش baseline `FeedScreen.kt`.

- [ ] **S06 — ماژولارسازی پیش‌نیاز `SortScreen.kt`: استخراج Grid و Selection**
  - **پیش‌نیاز:** `S01` *(پیش از افزودن انتخاب بازه‌ای در گرید انجام می‌شود تا `SortScreen` رشد نکند)*.
  - **فایل‌ها:** `ui/grid/SortGridContent.kt`، `ui/grid/GridSelectionController.kt` (جدید)، `ui/SortScreen.kt`، `config/file-size-baseline.txt`.
  - **کار:** استخراج نمای گرید و منطق انتخاب چندتایی از `SortScreen.kt` بدون تغییر رفتار + کاهش baseline.

- [ ] **S07 — ذخیره‌ساز نشست هر پوشه (`FolderSessionStore`)**
  - **پیش‌نیاز:** `S02`.
  - **فایل‌ها:** `data/session/FolderSessionStore.kt`، `FolderSessionStoreTest.kt`.
  - **کار:** فایل جدا برای هر پوشه روی `AtomicJsonStore`: `filesDir/sessions/<sha256(volumeId + canonicalPath)>.json` (کلید شامل شناسه پایدار حافظه برای مقاومت در برابر تغییر Mount کارت SD)، سقف ۳۰ پوشه با LRU. فیلدها: `folderPath`, `volumeId`, `lastOpened`, `lastViewedPath`, `lastViewedIndex`, `randomSeed`, `sortMode`, `activeFilter`. *(لیست `reviewed` اینجا ذخیره نمی‌شود!)*
  - **تست:** ذخیره/خواندن، LRU، فایل خراب، تغییر مسیر/حافظه.

- [ ] **S08 — اتصال ذخیره و بازیابی موقعیت فید (Resume)**
  - **پیش‌نیاز:** `S07`.
  - **فایل‌ها:** `ui/controller/FeedController.kt` (یا `FeedSessionCoordinator.kt`)، `ui/FeedScreen.kt`، `MainActivity.kt`، تست JVM.
  - **کار:** ذخیره `lastViewedPath`/`lastViewedIndex` هنگام تغییر صفحه با debounce ~۵۰۰ms + `flush()` اجباری در `ON_STOP`؛ هنگام باز کردن پوشه (از `ScanCache` یا اسکن عادی) رفتن مستقیم `VerticalPager` روی `lastViewedPath` (وگرنه `lastViewedIndex` کلمپ‌شده).

- [ ] **S09 — ذخیره‌ساز مستقل «مرور شد» (`ReviewedStore`) + منطق**
  - **پیش‌نیاز:** `S02`، `S07`.
  - **فایل‌ها:** `data/session/ReviewedStore.kt`، `ReviewedStoreTest.kt`.
  - **کار:** ذخیره جداگانه از نشست در `filesDir/reviewed/<folderKey>.txt` یا قالب فشرده با نوشتن دسته‌ای/debounced (تا با هر ضربه «مرور شد» مگابایت‌ها JSON بازنویسی نشود) + سقف قابل تنظیم بر اساس بنچمارک + متدهای `mark`, `unmark`, `isReviewed`, `pruneMissing(presentPaths)`, `clear`.
  - **تست:** افزودن/حذف/Undo، فیلتر O(1)، پاکسازی پس از اسکن کامل، تست سرعت روی ۲۰٬۰۰۰ ورودی.

- [ ] **S10 — رابط «مرور شد» + منوی یکپارچه `FeedToolsSheet`**
  - **پیش‌نیاز:** `S05`، `S09`.
  - **فایل‌ها:** `ui/feed/FeedToolsSheet.kt` (جدید)، `ui/FeedScreen.kt`، `strings.xml` (`en`/`fa`).
  - **کار:** دکمه «مرور شد» در ریل فید (حداکثر ۵ دکمه در ریل: ارسال، Undo، صدا، «مرور شد»، «ابزارها») + Snackbar بازگردانی؛ `FeedToolsSheet` شامل شمارنده مرورشده‌ها، سوییچ «نمایش مرورشده‌ها»، «پاک کردن مرورشده‌ها» (با تأیید) و جایگاه مرتب‌سازی/فیلتر/بازه/فایل‌های خراب.

- [ ] **S11 — ژورنال Undo مقاوم در برابر Crash (گام ۱): مدل و ماشین وضعیت**
  - **پیش‌نیاز:** `S02` *(پیش از انتقال گروهی ساخته می‌شود تا انتقال گروهی از روز اول رویش سوار شود)*.
  - **فایل‌ها:** `data/undo/UndoJournalModels.kt`، `data/undo/UndoJournalStore.kt`، `UndoJournalStoreTest.kt`.
  - **کار:** تعریف `JournalRound(roundId, createdAt, createdDirs, entries)` و وضعیت مستقل هر فایل:
    - مسیر Copy: `PREPARED → COPYING → VERIFIED → SOURCE_REMOVED → COMMITTED` (یا `FAILED`)
    - مسیر Rename هم‌حافظه: `PREPARED → RENAMED → COMMITTED` (یا `FAILED`)
    - ذخیره روی `AtomicJsonStore` در `filesDir/undo_journal.json` (آخرین ۲۰ دور / ۷ روز) با تست JVM.

- [ ] **S12 — ژورنال Undo (گام ۲): ثبت Write-Ahead و اتصال به `TransferEngine`**
  - **پیش‌نیاز:** `S11`.
  - **فایل‌ها:** `fs/TransferEngine.kt` (از طریق یک callback/listener کوچک)، `ui/controller/UndoController.kt`، تست JVM.
  - **کار:** ثبت ورودی `PREPARED` **پیش از شروع عملیات** و به‌روزرسانی وضعیت هر فایل در مراحل کپی/تأیید/حذف مبدأ/تکمیل (بدون افزایش baseline `TransferEngine.kt` — منطق ژورنال در `UndoJournalCoordinator.kt` جدید).

- [ ] **S13 — ژورنال Undo (گام ۳): بازیابی پس از Crash + اعتبارسنجی پیش از Undo**
  - **پیش‌نیاز:** `S12`.
  - **فایل‌ها:** `data/undo/UndoRecovery.kt`، `UndoRecoveryTest.kt`.
  - **کار:**
    - در شروع برنامه: بررسی دورهای نیمه‌تمام (مثلاً اگر فایل در `COPYING` قطع شده ← پاکسازی فایل نیمه‌کپی مقصد و حفظ مبدأ؛ اگر `VERIFIED`/`SOURCE_REMOVED` ← نهایی‌سازی امن).
    - پیش از Undo: اعتبارسنجی مقصد (`size`/`mtime` تغییر نکرده باشد تا ویرایش بعدی کاربر خراب نشود؛ فایل حذف‌شده با پیام شفاف رد شود؛ برخورد نام هنگام برگشت نام یکتا بگیرد؛ در قطع دسترسی SD عملیات بدون آسیب متوقف شود) + پاکسازی ایمن فقط `createdDirs` خالی.
    - **تست JVM:** شبیه‌سازی قطع ناگهانی در هر وضعیت ماشین حالت + تغییر مقصد + برخورد نام.

- [ ] **S14 — منطق خالص انتخاب بازه‌ای + `FeedUndoStack` گروهی**
  - **پیش‌نیاز:** `S11`.
  - **فایل‌ها:** `ui/feed/FeedRangeSelector.kt`، `FeedRangeSelectorTest.kt`، `data/FeedUndoStack.kt`، `FeedUndoStackTest.kt`.
  - **کار:**
    - `FeedRangeSelector`: سه حالت («از اول تا اینجا» `0..current`، «از اینجا تا آخر» `current..last`، «لنگر A→B» `min..max`) با **Snapshot مسیرها** هنگام شروع لنگر (قانون شفاف: اگر کاربر وسط انتخاب مرتب‌سازی یا فیلتر را عوض کرد، انتخاب بازه لغو و با بنر اطلاع داده شود).
    - ارتقای `FeedUndoStack` به `ArrayDeque<List<String>>` (تکی = لیست ۱ عضوی؛ بازه = یک ورودی واحد).

- [ ] **S15 — بررسی فضا (وابسته به روش انتقال) + ارسال گروهی با گزارش نتیجه هر فایل**
  - **پیش‌نیاز:** `S13`، `S14`.
  - **فایل‌ها:** `fs/TransferSpaceCheck.kt`، `ui/controller/FeedBatchSender.kt`، `TransferSpaceCheckTest.kt`، `FeedBatchSendTest.kt`.
  - **کار:**
    - `TransferSpaceCheck`: تشخیص هم‌حافظه (Rename ← بدون نیاز به فضای اضافه) در برابر بین‌حافظه‌ای (Copy ← بررسی فضای آزاد مقصد + حاشیه امن روی `IO` و مدیریت خطای پر شدن دیسک حین انتقال).
    - `sendPathsToCategory(paths, dst)`: یک batch روی `UndoController` + ژورنال؛ ثبت نتیجه مستقل برای هر فایل (مثلاً «۴۸ از ۵۰ فایل منتقل شد، ۲ مورد ناموفق») و Undo یکپارچه برای کل فایل‌های موفق.

- [ ] **S16 — رابط انتخاب بازه‌ای در فید**
  - **پیش‌نیاز:** `S10`، `S15`.
  - **فایل‌ها:** `ui/feed/FeedRangeBanner.kt`، `ui/feed/FeedRangeSheet.kt`، `strings.xml` (`en`/`fa`).
  - **کار:** بنر زنده بالای فید در حالت لنگر، شیت سه عمل بازه‌ای، دیالوگ تأیید با شمار دقیق + نام/آواتار دسته + حجم تقریبی (و هشدار اضافه بالای ۲۰۰ فایل)، و رفتن تمیز Pager به فایل بعدی پس از انتقال.

- [ ] **S17 — انتخاب بازه‌ای در نمای گرید**
  - **پیش‌نیاز:** `S06`، `S15`.
  - **فایل‌ها:** `ui/grid/GridSelectionController.kt`، `ui/grid/SortGridContent.kt`، تست JVM.
  - **کار:** افزودن «انتخاب تا اینجا» بین آخرین فایل تیک‌خورده و آیتم جدید مستقیماً داخل ماژول استخراج‌شده `ui/grid/` + اتصال به همان ارسال گروهی.

- [ ] **S18 — انتشار نسخه `v1.6.0`**
  - **پیش‌نیاز:** `S04`–`S17`.
  - **کار:** افزایش `versionCode` / `versionName = "1.6.0"`، تکمیل `CHANGELOG.md`، سبز بودن `Build APK` + `Release APK`.
  - **`[DEVICE]`:** اجرای پیوست الف‑۱ توسط کاربر روی گوشی واقعی.

---

### فاز ۲ — `v1.7.0`: زیرسیستم `FileProbe` و شناسایی خودکار/انتقال فایل‌های خراب (`S19`–`S31`)

#### جدول رسمی پوشش فرمت‌ها در `FileProbe`
| دسته | فرمت‌ها | Quick Scan | Deep Scan |
|---|---|---|---|
| تصاویر بومی | `jpg/jpeg`, `png`, `webp`, `bmp`, `gif` | Magic + Walker (`Jpeg`/`Png`/`Riff`) + `inJustDecodeBounds` | دیکد کامل (`ImageDecoder` API 28+) + CRC چانک‌های PNG (`SUSPECT`) |
| تصاویر خاص | `heic/heif`, `raw/dng`, `svg` | Magic + بررسی ۰ بایت؛ نبود دیکدر ← `UNSUPPORTED` | همان (هرگز مثبت کاذب) |
| ویدیو | `mp4`, `m4v`, `mov`, `3gp`, `mkv`, `webm` | `Mp4AtomWalker` (`moov` + ۳۲/۶۴ بیت) + بررسی کانتینر | پیمایش sampleها با `MediaExtractor.advance()` |
| ویدیو قدیمی | `avi`, `wmv`, `flv`, `rmvb` | ۰ بایت / HTML؛ نبود دیکدر ← `UNSUPPORTED` | `UNSUPPORTED` |
| صوت | `mp3`, `m4a`, `aac`, `ogg`, `wav`, `flac` | `RiffWalker`/هدر + بررسی کانتینر | بررسی کامل ترک/مدت (`SUSPECT` در نبود کدک) |
| اسناد | `pdf` | `%PDF-` + `%%EOF` + `PdfRenderer` (رمزدار ← `UNSUPPORTED`) | شمارش/رندر امن صفحه اول |
| آرشیو ZIP | `zip`, `docx`, `xlsx`, `pptx`, `epub`, `apk` | `ZipTailReader` (EOCD + Central Directory) | CRC و بررسی داخلی با محافظ Zip Bomb |
| آرشیو دیگر | `rar`, `7z`, `tar`, `gz` | **فقط شناسایی نوع + ۰ بایت** (خارج از بررسی سلامت عمیق) | فقط شناسایی نوع |

- [x] **S19 — مدل‌های Probe و رابط خواندن امن (`ProbeModels` + `ProbeSource`)**
  - **پیش‌نیاز:** `S02`.
  - **فایل‌های واقعی:** `media/probe/ProbeModels.kt` (`PROBE_VERSION = 2`)، `media/probe/ProbeSource.kt`.
  - **وضعیت:** کامل و سبز ✅ — `IntegrityStatus` ۵ حالته، `ProbeDepth`، `ProbeResult` و `ProbeSource` (`FileProbeSource` + `ByteArrayProbeSource`).

- [x] **S20 — کش واحد Probe (`ProbeCache`)**
  - **پیش‌نیاز:** `S19`.
  - **فایل‌های واقعی:** `media/probe/ProbeCache.kt`، تست در `FileProbeAndScannerTest.kt` و `ZipAndRegressionProbeTest.kt`.
  - **وضعیت:** کامل و سبز ✅ — کش دیسکی روی `AtomicJsonStore` با کلید `SHA-256(volumeId|canonicalPath|size|mtime|probeVersion|depth)`، بازیابی از JSON خراب، ابطال خودکار با `PROBE_VERSION = 2` و کنترل تغییر فایل پیش از ذخیره.

- [x] **S21 — تشخیص امضا و پسوند اشتباه (`Sniffer`)**
  - **پیش‌نیاز:** `S19`.
  - **فایل‌های واقعی:** `media/probe/Sniffer.kt`، تست در `WalkersAndSnifferTest.kt` و `ZipAndRegressionProbeTest.kt`.
  - **وضعیت:** کامل و سبز ✅ (با اصلاحات `v1.6.2`) — تشخیص Magic Bytes، HTML/JSON در پسوندهای باینری (`KNOWN_STRUCTURED_EXTS` فقط؛ `svg` مستثنا و `UNSUPPORTED`)، جست‌وجوی `%PDF-` در ۱۰۲۴ بایت اول، قوانین ۰ بایت / ۴KB تمام‌صفر (`.nomedia` و پسوند ناشناخته ← `UNSUPPORTED`) و `WRONG_EXTENSION`.

- [x] **S22 — Walkerهای تصویر (`JpegWalker` + `PngWalker`)**
  - **پیش‌نیاز:** `S19`.
  - **فایل‌های واقعی:** `media/probe/ImageWalkers.kt`، تست در `WalkersAndSnifferTest.kt`.
  - **وضعیت:** کامل و سبز ✅ — `JpegWalker` با پشتیبانی Motion Photo / MPF؛ `PngWalker` با بررسی امضا، چانک‌ها و `IEND` در Quick و CRC چانک‌ها در Deep (`SUSPECT`). *(محدودیت شناخته‌شده ساختاری: GIF بریده و خراب‌شدن ۱ بایت وسط JPEG فقط توسط دیکدر اندروید در Deep کشف می‌شوند ← `SUSPECT`.)*

- [x] **S23 — Walkerهای کانتینر (`RiffWalker` + `Mp4AtomWalker` + `PdfStructureWalker`)**
  - **پیش‌نیاز:** `S19`.
  - **فایل‌های واقعی:** `media/probe/ContainerWalkers.kt`، تست در `WalkersAndSnifferTest.kt` و `ZipAndRegressionProbeTest.kt`.
  - **وضعیت:** کامل و سبز ✅ (با اصلاحات `v1.6.2`) — `RiffWalker` (WAV pipe `0xFFFFFFFF` / `size=0` ← `OK`، WAV/WebP بریده ← `DEFINITELY_CORRUPT`)؛ `Mp4AtomWalker` (۳۲/۶۴ بیت، `moov` ابتدا/انتها، Fragmented، تحمل تریلر انتهایی/سامسونگ `SEFH…SEFT` پس از `moov`، حفظ تشخیص بریدگی `mdat`/`moov`/`moof`)؛ `PdfStructureWalker` (`%PDF-` در ۱۰۲۴ بایت اول + `%%EOF` ← `SUSPECT` در نبود).

- [ ] **S24 — بررسی‌کننده ZIP و محافظ Zip Bomb (`ZipTailReader` + `verifyDeepZip`) — ⚠️ دارای باگ باز در حالت Deep**
  - **پیش‌نیاز:** `S19`.
  - **فایل‌های واقعی:** `media/probe/ZipWalker.kt`، تست در `WalkersAndSnifferTest.kt` و `ZipAndRegressionProbeTest.kt`.
  - **انجام‌شده:** Quick کامل و ۰ مثبت کاذب (پشتیبانی صفر/داده انتهایی، پیشوند SFX با `prefix = eocdOffset - (cdOffset + cdSize)`، ZIP خالی ۲۲ بایتی، بریده‌شده ۶۰٪ ← قطعی، ناسازگاری CD ← `SUSPECT`)؛ Deep روی `commons-compress` با رد کردن ورودی‌های رمزدار PKWARE/AES و روش‌های `bzip2`/`LZMA`/`Deflate64`.
  - **⚠️ باگ باقی‌مانده (هدف `v1.6.3`):** داخل `stream.use { input -> ... }` عبارت `return@use ProbeResult(SUSPECT, ZIP_BOMB_LIMIT)` فقط از `stream.use` داخلی خارج می‌شود نه از `zf.use` بیرونی؛ نتیجه دور ریخته می‌شود و جریان نیمه‌خوانده به بررسی CRC می‌رسد ← فایل سالم با نسبت فشرده‌سازی بالا (`zip_highratio.zip`) یا حجم > ۲۵۶MB اشتباهاً `DEFINITELY_CORRUPT` می‌شود. باید `zf.use zipUse@{ ... }` برچسب‌گذاری شود، سقف‌ها برای تست قابل تزریق شوند و تست‌های JVM مربوط به `ZIP_BOMB_LIMIT` اضافه شوند.

- [x] **S25 — پروب‌های اندرویدی (`DefaultAndroidProbeDelegate`)**
  - **پیش‌نیاز:** `S21`–`S24`.
  - **فایل‌های واقعی:** `media/probe/AndroidProbes.kt`، تست تصمیم‌گیری در `FileProbeAndScannerTest.kt`.
  - **وضعیت:** پیاده‌سازی و تست JVM کامل ✅ (`BitmapFactory`/`ImageDecoder`/`MediaExtractor`/`MediaMetadataRetriever`/`PdfRenderer` با رعایت R7: شکست دیکدر فقط `SUSPECT`، PDF رمزدار و HEIC ← `UNSUPPORTED`). *(نیازمند تست `[DEVICE]` روی گوشی واقعی.)*

- [x] **S26 — هماهنگ‌کننده یکپارچه (`FileProbe`)**
  - **پیش‌نیاز:** `S20`، `S25`.
  - **فایل‌های واقعی:** `media/probe/FileProbe.kt`، تست در `WalkersAndSnifferTest.kt`، `FileProbeAndScannerTest.kt` و `ZipAndRegressionProbeTest.kt`.
  - **وضعیت:** کامل و سبز ✅ — اتصال `Sniffer` + Walkerها + پروب‌های اندرویدی + `ProbeCache` + بررسی مجدد `size/mtime` پیش از ذخیره کش.

- [x] **S27 — لیست نادیده و هسته اسکنر (`IntegrityIgnoreStore` + `IntegrityScanner`)**
  - **پیش‌نیاز:** `S02`، `S26`.
  - **فایل‌های واقعی:** `data/integrity/IntegrityIgnoreStore.kt`، `media/probe/IntegrityScanner.kt`، تست در `FileProbeAndScannerTest.kt`.
  - **وضعیت:** کامل و سبز ✅ — `IntegrityIgnoreStore` روی `AtomicJsonStore` (`canonicalPath|size|mtime`)؛ `IntegrityScanner` با `Semaphore(2)`، پیشرفت زنده، Pause/Resume، لغو فوری، و تعویق فایل‌های در حال دانلود (`.part/.crdownload/.tmp/.download/.partial` یا تغییر `< ۲ دقیقه`).

- [ ] **S28 — چرخه عمر اسکنر + Quick Scan خودکار پس‌زمینه**
  - **پیش‌نیاز:** `S27`.
  - **فایل‌ها:** `media/probe/AutoIntegrityMonitor.kt`، تنظیم در `android_prefs.json`، تست JVM.
  - **کار (انجام‌نشده):**
    - مکث/ادامه خودکار روی باتری `< ۱۵٪` (بدون شارژ) و گرمای دستگاه (`ThermalStatus >= MODERATE`).
    - **Quick Scan خودکار:** پس از پایان اسکن معمولی پوشه، یک Quick Scan سبک مستقل در پس‌زمینه آغاز می‌شود (فید منتظرش نمی‌ماند)، از `ProbeCache` استفاده می‌کند، نتایج تدریجی منتشر می‌شوند، و کلید روشن/خاموش در تنظیمات دارد (Deep فقط دستی است).

- [ ] **S29 — رابط نتایج فایل‌های خراب (شروع اسکن، پیشرفت و لیست نتایج) — ⚠️ نقص باز در چرخه عمر**
  - **پیش‌نیاز:** `S27`.
  - **فایل‌های واقعی:** `ui/integrity/CorruptFilesScreen.kt`، `ui/integrity/CorruptFilesComponents.kt`، `ui/integrity/IntegrityStrings.kt`، `strings.xml` (`en`/`fa`).
  - **انجام‌شده:** انتخاب سریع/عمیق، نوار پیشرفت، Pause/Cancel، دو تب «قطعاً خراب» و «مشکوک»، پیش‌انتخاب خودکار فقط برای عکس و ویدیو (سند/آرشیو/صوت و تب مشکوک دستی)، فیلتر نوع، دلیل دقیق زیر هر فایل، دکمه «سالم است» روی `Dispatchers.IO`، و مکث خودکار در `ON_STOP`.
  - **⚠️ نقص باقی‌مانده (هدف `v1.6.3`):** در `ON_START` اگر مکث توسط چرخه عمر (`ON_STOP`) انجام شده باشد باید `scanner.resume()` فراخوانی شود (الان فقط `pause()` دارد).

- [ ] **S30 — رابط انتقال فایل‌های خراب + نقاط ورود و کارت خطای فید — ⚠️ نیمه‌کامل**
  - **پیش‌نیاز:** `S15`، `S29`.
  - **فایل‌های فعلی:** `ui/integrity/CorruptMoveSheet.kt`، `ui/HomeSetupScreen.kt`، `MainActivity.kt`، `ui/SortViewModel.kt`.
  - **انجام‌شده:** شیت انتخاب دسته با آواتارهای دایره‌ای + ساخت سریع دسته «فایل‌های خراب» + دیالوگ تأیید + Snackbar دارای «واگرد (Undo)» متصل به `SortViewModel.movePathsToCategory` ← `UndoController.doEnqueue` + دکمه ورود در `HomeSetupScreen`.
  - **انجام‌نشده:** اتصال به انتقال گروهی مقاوم در برابر Crash (`S15`)، نقاط ورود در `FeedToolsSheet` (`S10`) و گرید، کارت خطای سریع در `FeedScreen` («ارسال به دسته» / «نادیده بگیر»)، و نشانگر نتایج Quick Scan خودکار (`S28`).

- [ ] **S31 — انتشار نسخه `v1.7.0` (و رلیز اصلاحی میانی `v1.6.3`)**
  - **پیش‌نیاز:** برای رلیز اصلاحی فوری `v1.6.3` ← تکمیل اصلاح `S24` و `S29` + تگ `v1.6.3` (`versionCode = 24`) + تأیید `Release APK`؛ برای `v1.7.0` ← تکمیل `S28` و `S30`.
  - **کار:** به‌روزرسانی `versionCode`/`versionName`، `CHANGELOG.md`، پاکسازی رلیز خالی `v1.6.0`، سبز بودن `Build APK` + `Release APK`.
  - **`[DEVICE]`:** اجرای مجموعه نمونه اجباری پیوست الف‑۲ (و `SortView_integrity_samples.zip`) روی گوشی واقعی.

---

### فاز ۳ — `v1.8.0`: مرتب‌سازی پیشرفته، زیرپوشه خودکار تاریخ و فیلتر کیفیت (`S32`–`S39`)

- [ ] **S32 — موتور مرتب‌سازی ۷ حالته + کش `FileMeta` (`size`/`mtime`)**
  - **پیش‌نیاز:** `S07`.
  - **فایل‌ها:** `ui/feed/FeedSortEngine.kt`، `scan/FileMeta.kt`، `scan/ScanCache.kt` (ارتقای نسخه کش)، `FeedSortEngineTest.kt`.
  - **کار:** `enum FeedSortMode { NAME, TYPE, NEWEST, OLDEST, LARGEST, SMALLEST, RANDOM }`. خواندن `size`/`mtime` فقط هنگام نیاز (روی `IO`) و کش در `ScanCache`. برای `RANDOM` ترتیب قطعی با **`hash(seed + stableFileId)`** (کاملاً مستقل از ترتیب اولیه ورودی) و تساوی با نام طبیعی.

- [ ] **S33 — اتصال مرتب‌سازی به فید و گرید + حفظ فایل جاری**
  - **پیش‌نیاز:** `S32`.
  - **فایل‌ها:** `ui/feed/FeedSortSheet.kt`، اتصال در `ScanController`/`FeedScreen`/`SortGridContent`، `strings.xml` (`en`/`fa`).
  - **کار:** ذخیره `sortMode` و `randomSeed` در `FolderSessionStore`، دکمه «بُر زدن مجدد»، حفظ لنگر Pager روی همان فایل فعلی هنگام تغییر مرتب‌سازی.

- [ ] **S34 — استخراج‌کننده تاریخ فایل (`DateExtractor`)**
  - **پیش‌نیاز:** `S01`.
  - **فایل‌ها:** `fs/DateExtractor.kt`، `DateExtractorTest.kt`.
  - **کار:** استخراج تاریخ (منطقه زمانی محلی) با منابع مجزا و قابل تست: ۱) تاریخ نام فایل (`IMG_20240101_...`، `PXL_...`، واتس‌اپ `IMG-20240101-WA...`)، ۲) EXIF `DateTimeOriginal` عکس، ۳) `METADATA_KEY_DATE` ویدیو/صوت، ۴) `lastModified`؛ رد تاریخ `< ۱۹۹۰` یا `> فردا`.

- [ ] **S35 — حل‌کننده زیرپوشه تاریخ (`DateSubfolderResolver`)**
  - **پیش‌نیاز:** `S34`.
  - **فایل‌ها:** `fs/DateSubfolderResolver.kt`، `DateSubfolderResolverTest.kt`.
  - **کار:** اولویت‌بندی منابع (EXIF ← متادیتا ← نام فایل ← `lastModified` ← `unknown-date`)، فرمت‌های `OFF`/`YYYY`/`YYYY_MM`/`YYYY_SLASH_MM`/`YYYY_MM_DD`، مدل تنظیم کلی و اختصاصی هر دسته.

- [ ] **S36 — اتصال زیرپوشه تاریخ به انتقال، `UndoJournal` و UI تنظیمات**
  - **پیش‌نیاز:** `S13`، `S35`.
  - **فایل‌ها:** `ui/controller/UndoController.kt` / `FeedBatchSender.kt`، UI انتخاب فرمت (کلی و به‌ازای هر دسته)، تست JVM.
  - **کار:** ساخت زیرپوشه روی `IO` فقط برای فایل‌های در حال ارسال، ثبت در `createdDirs` ژورنال Undo، تست صریح اینکه در Undo پوشه از‌قبل‌موجودِ خالی **می‌ماند** و پوشه ساخته‌شده خالی **پاک می‌شود** (R4).

- [ ] **S37 — موتور فیلتر کیفیت، حجم و تاریخ (`FeedQualityFilter`)**
  - **پیش‌نیاز:** `S26`، `S32`.
  - **فایل‌ها:** `ui/feed/FeedQualityFilter.kt`، `FeedQualityFilterTest.kt`.
  - **کار:** جداسازی درست منابع: **حجم و تاریخ تغییر فایل از `FileMeta`/`ScanCache`** (بدون وابستگی به Probe!)؛ **رزولوشن و مدت ویدیو از `ProbeCache`**؛ مشخص بودن صریح منبع تاریخ (تاریخ تغییر فایل یا تاریخ ثبت رسانه)؛ سیاست شفاف مقادیر نامشخص حین تکمیل Probe.

- [ ] **S38 — رابط کاربری فیلتر (`FeedFilterSheet`) + ذخیره در نشست**
  - **پیش‌نیاز:** `S10`، `S37`.
  - **فایل‌ها:** `ui/feed/FeedFilterSheet.kt`، `strings.xml` (`en`/`fa`).
  - **کار:** چیپ‌های آماده حجم (`<100KB`, `<1MB`, `>10MB`, `>50MB`, `>200MB`)، رزولوشن، مدت ویدیو (`<5s`, `<30s`, `>5m`) و بازه تاریخ؛ بنر تدریجی هنگام تکمیل Probe؛ چیپ فیلتر فعال بالای فید + «پاک کردن همه فیلترها»؛ ذخیره در `FolderSessionStore`.

- [ ] **S39 — انتشار نسخه `v1.8.0`**
  - **پیش‌نیاز:** `S32`–`S38`.
  - **کار:** افزایش `versionCode` / `versionName = "1.8.0"`، `CHANGELOG.md`، CI سبز.
  - **`[DEVICE]`:** اجرای پیوست الف‑۳ روی گوشی واقعی.

---

### فاز ۴ — `v1.9.0`: تکمیل ماژولارسازی UI، تنظیمات یکپارچه و پولیش نهایی (`S40`–`S47`)

- [ ] **S40 — بازبینی و تکمیل ماژولارسازی `FeedScreen.kt`**
  - **پیش‌نیاز:** `S18`.
  - **کار:** استخراج مسئولیت‌های باقی‌مانده سنگین (کارت رسانه/کنترل پخش/ژست‌ها) به `ui/feed/` و کاهش baseline بدون تغییر رفتار.

- [ ] **S41 — ماژولارسازی `StoragePickerScreen.kt` (گام ۱): داشبورد حافظه‌ها + SAF در اخیرها**
  - **پیش‌نیاز:** `S01`.
  - **کار:** استخراج داشبورد حافظه‌ها به `ui/picker/StorageDashboard.kt` + ثبت مسیر انتخاب‌شده از فایل‌منیجر سیستم (SAF) در `recentPickerPaths` + کاهش baseline.

- [ ] **S42 — ماژولارسازی `StoragePickerScreen.kt` (گام ۲): مرورگر، Breadcrumb و دیالوگ‌ها**
  - **پیش‌نیاز:** `S41`.
  - **کار:** استخراج به `ui/picker/FolderBrowserView.kt` و `ui/picker/PickerDialogs.kt` + نمایش حجم فایل‌های بدون پسوند شناخته‌شده + کاهش baseline.

- [ ] **S43 — تکمیل ماژولارسازی `SortScreen.kt`: استخراج `CategoryBar`**
  - **پیش‌نیاز:** `S06`.
  - **کار:** استخراج نوار و منوی دسته‌ها به `ui/grid/CategoryBar.kt` + کاهش baseline.

- [ ] **S44 — ماژولارسازی `PreviewDialog.kt` (گام ۱): پوسته + تصویر + ویدیو/صوت**
  - **پیش‌نیاز:** `S01`.
  - **کار:** استخراج پوسته مشترک، `ImagePreviewPane.kt` و `MediaPreviewPane.kt` به `ui/preview/` بدون تغییر رفتار + کاهش baseline.

- [ ] **S45 — ماژولارسازی `PreviewDialog.kt` (گام ۲): PDF و متن**
  - **پیش‌نیاز:** `S44`.
  - **کار:** استخراج `PdfPreviewPane.kt` و `TextPreviewPane.kt` به `ui/preview/` + کاهش baseline.

- [ ] **S46 — صفحه تنظیمات یکپارچه، دسترس‌پذیری و عیب‌یابی**
  - **پیش‌نیاز:** `S38`، `S40`.
  - **کار:** `ui/settings/SettingsScreen.kt` واحد (تجمیع تنظیمات بدون تکرار)، `contentDescription` دو زبانه و لمس `>= 48dp`، غنی‌سازی گزارش «درباره» با آمار اسکن/probe و شمار خام `listFiles()` در برابر فیلترشده + کپی گزارش.

- [ ] **S47 — بنچمارک کارایی، بازبینی R8 و انتشار نسخه `v1.9.0`**
  - **پیش‌نیاز:** `S40`–`S46`.
  - **کار:** بنچمارک ۲۰٬۰۰۰ فایل (باز شدن از کش `< ۱ث`، ارسال گروهی روان)، بازبینی `proguard-rules.pro` روی APK ریلیز، `CHANGELOG.md`، انتشار **`v1.9.0`**.
  - **`[DEVICE]`:** اجرای پیوست الف‑۴ روی APK ریلیز امضاشده.

---

## ۴) خارج از محدوده / اولویت پایین (فعلاً اجرا نشوند)
- ⏸️ یافتن فایل‌های تکراری (Duplicate Finder).
- 🚫 سطل زباله داخلی / حذف خودکار ۳۰ روزه (کاربر دسته معمولی «حذف‌شده‌ها» می‌سازد).
- 🚫 قابلیت‌های ابری، شبکه‌ای، آپلود فایل یا تلمتری.
- 🚫 بررسی عمیق سلامت RAR و 7z (فعلاً فقط شناسایی نوع).
- 📝 به‌روزرسانی `README.md` (اختیاری و خارج از مسیر اصلی توسعه قابلیت‌ها).

---

## پیوست الف — چک‌لیست تست روی گوشی واقعی (`[DEVICE]`)

- **الف‑۱ (`v1.6.0` — پس از `S18`):** بستن کامل و باز کردن ← ادامه روی همان فایل؛ «مرور شد» + Undo؛ «از اول تا اینجا» روی ۴۰ فایل + یک Undo؛ لنگر معکوس؛ انتقال به SD با فضای ناکافی ← خطای شفاف؛ قطع ناگهانی برنامه حین انتقال و پس از انتقال ← بازیابی و کارکرد Undo ماندگار بدون از بین رفتن فایل.
- **الف‑۲ (`v1.7.0` — پس از `S31`) — مجموعه نمونه اجباری:** Motion Photo سامسونگ/پیکسل؛ PNG با `.jpg`؛ HTML با `.jpg`؛ MP4 بریده در ۷۰٪؛ MP4 سالم با `moov` در انتها و Fragmented؛ فایل ۰ بایت رسانه‌ای + `.nomedia`؛ PDF رمزدار؛ HEIC؛ ZIP/DOCX سالم و بریده؛ فایل در حال دانلود ← فقط بریده/۰ بایت رسانه‌ای/HTML/ZIP خراب «قطعاً خراب» باشند؛ Quick Scan خودکار بدون کند کردن فید.
- **الف‑۳ (`v1.8.0` — پس از `S39`):** هر ۷ مرتب‌سازی؛ ثبات `RANDOM` بعد از بستن/باز کردن؛ مرتب‌سازی حجم بدون فریز؛ زیرپوشه تاریخ + Undo با پوشه از‌قبل‌موجود خالی (بماند) و ساخته‌شده (پاک شود)؛ فیلترهای حجم/رزولوشن/مدت/تاریخ.
- **الف‑۴ (دودآزمون APK ریلیز R8 — پس از `S47`):** پخش ویدیو/صوت، GIF متحرک، تامبنیل ZIP/7z/PDF، تغییر زبان و ۶ تم، آواتارها، سرویس انتقال با اعلان، فونت ۱٫۳× و TalkBack، گزارش «درباره».
