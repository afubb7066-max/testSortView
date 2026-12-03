# TODOLIST — نقشه اجرایی گام‌به‌گام (SortView Android — نسخه ۴ نهایی)

> **راهنمای اجباری برای هوش مصنوعی / توسعه‌دهنده:**
> این فایل تنها مرجع رسمی اجرای کارها روی مخزن `afubb7066-max/testSortView` است.
> **سیاست محصولی قطعی (Android-First):** نسخه اندروید مستقل از دسکتاپ ویندوز است؛ هیچ قیدی برای سازگاری `config.json` با دسکتاپ وجود ندارد. فقط ارتقای ایمن کاربران فعلی اندروید (`v1.5.x`) و لایسنس GPL-3.0 / اشاره به پروژه مرجع حفظ شود.

---

## ۰) مشخصات فنی واقعی مخزن (استخراج‌شده از سورس)

- **شاخه `main` (مبنا):** کامیت `017b490` — نسخه **`v1.5.3`** (`versionCode = 22`)، کل ۱۷۶ تست JVM سبز ✅
- **زنجیره ابزار:** AGP `8.7.3` | Kotlin `2.0.21` | Gradle `8.10.2` | JDK `17`
- **SDK:** `minSdk = 26` | `targetSdk = 35` | `compileSdk = 35`
- **دسترسی به فایل‌ها:** دسترسی مستقیم `java.io.File` با `MANAGE_EXTERNAL_STORAGE` (مسیر اصلی برای داخلی، کارت SD و USB OTG از طریق `StorageVolumes.kt`) + پشتیبان SAF (`OpenDocumentTree` ← تبدیل به مسیر واقعی در `TreeUriResolver.kt`).
- **معماری فعلی:** `SortViewModel.kt` (۶۳۰ خط، Facade) + ۵ کنترلر در `ui/controller/` (`AppSettings`, `CategoryController`, `FeedController`, `ScanController`, `UndoController`, `Ports`).
- **شاخه‌های آماده PR/مرج (هنوز در `main` نیستند):**
  - `p0-2-file-size-guard` (`5f5c0d5`) ← گام **`S01`**
  - `p0-3-atomic-json-store` (`404d78a`) ← گام **`S02`**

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

- [ ] **S01 — مرج نگهبان حجم فایل در CI (`P0.2`)**
  - **پیش‌نیاز:** ندارد (شاخه `p0-2-file-size-guard` در `5f5c0d5` آماده است).
  - **فایل‌ها:** `scripts/check-file-sizes.sh`، `config/file-size-baseline.txt`، `.github/workflows/build-apk.yml`.
  - **کار:** باز کردن PR برای `p0-2-file-size-guard`، مستثنی کردن `*/build/*` و `*/.gradle/*` در `find` و حذف `\r` از `lines` (اصلاح ریز)، سبز شدن CI و مرج در `main`.

- [ ] **S02 — مرج ذخیره‌ساز اتمی (`P0.3`)**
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

- [ ] **S19 — مدل‌های Probe و رابط خواندن امن (`ProbeModels` + `ProbeSource`)**
  - **پیش‌نیاز:** `S02`.
  - **فایل‌ها:** `media/probe/ProbeModels.kt`، `media/probe/ProbeSource.kt`، `ProbeSourceTest.kt`.
  - **کار:** تعریف `IntegrityStatus` (`OK`, `DEFINITELY_CORRUPT`, `SUSPECT`, `WRONG_EXTENSION`, `UNSUPPORTED`), `ProbeDepth` (`QUICK`, `DEEP`), `ProbeResult(kind, width?, height?, durationMs?, integrity, reasonKey, probeVersion)` و رابط `ProbeSource(length, readAt(offset, buf, len))` با پیاده‌سازی `FileProbeSource` و `ByteArrayProbeSource` (برای تست سریع JVM و آمادگی SAF). *(حجم و تاریخ در `FileMeta`/`ScanCache` می‌مانند، نه داخل `ProbeResult`.)*

- [ ] **S20 — کش واحد Probe (`ProbeCache`)**
  - **پیش‌نیاز:** `S19`.
  - **فایل‌ها:** `media/probe/ProbeCache.kt`، `ProbeCacheTest.kt`.
  - **کار:** کش دیسکی در `cacheDir/probe/` با کلید `volumeId|canonicalPath|size|mtime|probeVersion|depth`، انقضا/حذف LRU، و اعتبارسنجی مجدد `size/mtime` پیش از ذخیره (تغییر فایل حین اسکن کش را آلوده نکند).

- [ ] **S21 — تشخیص امضا و پسوند اشتباه (`Sniffer`)**
  - **پیش‌نیاز:** `S19`.
  - **فایل‌ها:** `media/probe/Sniffer.kt`، `SnifferTest.kt`.
  - **کار:** تشخیص Magic Bytes، HTML/JSON/متن درون پسوند باینری، قوانین ۰ بایت و ۴KB تمام‌صفر (طبق R7: فقط برای فرمت شناخته‌شده = `DEFINITELY_CORRUPT`)، و تشخیص `WRONG_EXTENSION` (مثلاً PNG با `.jpg` ← سالم).

- [ ] **S22 — Walkerهای تصویر (`JpegWalker` + `PngWalker`)**
  - **پیش‌نیاز:** `S19`.
  - **فایل‌ها:** `media/probe/JpegWalker.kt`، `media/probe/PngWalker.kt`، `ImageWalkersTest.kt`.
  - **کار:** `JpegWalker` با پشتیبانی کامل از **Motion Photo / MPF** (داده بعد از `FF D9` سالم است)؛ `PngWalker` با بررسی امضا، چانک‌ها و `IEND` در Quick + بررسی CRC چانک‌ها در Deep (`SUSPECT`).

- [ ] **S23 — Walkerهای کانتینر (`RiffWalker` + `Mp4AtomWalker`)**
  - **پیش‌نیاز:** `S19`.
  - **فایل‌ها:** `media/probe/RiffWalker.kt`، `media/probe/Mp4AtomWalker.kt`، `ContainerWalkersTest.kt`.
  - **کار:** `RiffWalker` برای WebP و WAV؛ `Mp4AtomWalker` با پشتیبانی اتم‌های ۳۲ و ۶۴ بیتی (`size==1` و `size==0`)، تست `moov` در ابتدا و انتها، فایل بریده‌شده، و MP4 Fragmented سالم.

- [ ] **S24 — بررسی‌کننده ZIP و محافظ Zip Bomb (`ZipTailReader` + `ZipDeepVerifier`)**
  - **پیش‌نیاز:** `S19`.
  - **فایل‌ها:** `media/probe/ZipTailReader.kt`، `ZipTailReaderTest.kt`.
  - **کار:** بررسی EOCD و Central Directory در Quick؛ بررسی CRC ورودی‌ها در Deep همراه با سقف‌های امنیتی (حداکثر حجم بازشده، تعداد ورودی، نسبت فشرده‌سازی و timeout).

- [ ] **S25 — پروب‌های اندرویدی (`ImageProbe`, `VideoProbe`, `AudioProbe`, `PdfProbe`)**
  - **پیش‌نیاز:** `S21`–`S24`.
  - **فایل‌ها:** `media/probe/ImageProbe.kt`، `VideoProbe.kt`، `AudioProbe.kt`، `PdfProbe.kt` + تست JVM برای قوانین تصمیم‌گیری.
  - **کار:** پیاده‌سازی پروب هر دسته با رعایت کامل R7 (شکست دیکدر به‌تنهایی `SUSPECT` نه `DEFINITELY_CORRUPT`؛ PDF رمزدار و HEIC بدون دیکدر ← `UNSUPPORTED`).

- [ ] **S26 — هماهنگ‌کننده یکپارچه (`FileProbe` + `FileIntegrityChecker`)**
  - **پیش‌نیاز:** `S20`، `S25`.
  - **فایل‌ها:** `media/probe/FileProbe.kt`، `FileIntegrityCheckerTest.kt`.
  - **کار:** اتصال `Sniffer` + Walkerها + پروب‌ها + `ProbeCache` + بررسی مجدد `size/mtime` پس از Probe؛ تست جامع کل جدول فرمت‌ها (شامل تمام نمونه‌های پیوست الف‑۲).

- [ ] **S27 — لیست نادیده و هسته اسکنر (`IntegrityIgnoreStore` + `IntegrityScanner`)**
  - **پیش‌نیاز:** `S02`، `S26`.
  - **فایل‌ها:** `data/integrity/IntegrityIgnoreStore.kt`، `media/probe/IntegrityScanner.kt`، `IntegrityScannerTest.kt`.
  - **کار:** `IntegrityIgnoreStore` روی `AtomicJsonStore` (`path|size|mtime`)؛ `IntegrityScanner` با `Semaphore(2)`، پیشرفت زنده، لغو فوری، اسکن افزایشی (فقط فایل‌های تغییرکرده/جدید)، و به تعویق انداختن فایل‌های در حال دانلود (`.part/.crdownload/.tmp/.download/.partial` یا تغییر `< ۲ دقیقه`).

- [ ] **S28 — چرخه عمر اسکنر + Quick Scan خودکار پس‌زمینه**
  - **پیش‌نیاز:** `S27`.
  - **فایل‌ها:** `media/probe/AutoIntegrityMonitor.kt`، تنظیم در `android_prefs.json`، تست JVM.
  - **کار:**
    - مکث/ادامه خودکار در `ON_STOP`، باتری `< ۱۵٪` (بدون شارژ) و گرمای دستگاه (`ThermalStatus >= MODERATE`).
    - **Quick Scan خودکار:** پس از پایان اسکن معمولی پوشه، یک Quick Scan سبک مستقل در پس‌زمینه آغاز می‌شود (فید منتظرش نمی‌ماند)، از `ProbeCache` استفاده می‌کند، نتایج تدریجی منتشر می‌شوند، و کلید روشن/خاموش در تنظیمات دارد (Deep فقط دستی است).

- [ ] **S29 — رابط نتایج فایل‌های خراب (گام ۱: شروع اسکن، پیشرفت و لیست نتایج)**
  - **پیش‌نیاز:** `S28`.
  - **فایل‌ها:** `ui/integrity/CorruptFilesScreen.kt`، `ui/integrity/CorruptResultRow.kt`، `strings.xml` (`en`/`fa`).
  - **کار:** انتخاب «سریع (پیشنهادی) / عمیق»، نوار پیشرفت و دکمه لغو، دو تب «قطعاً خراب (N)» (پیش‌فرض تیک‌خورده) و «مشکوک (M)» (پیش‌فرض بدون تیک)، فیلتر بر اساس نوع (عکس/ویدیو/صوت/سند/آرشیو)، دلیل دقیق زیر هر فایل و دکمه «سالم است، نادیده بگیر».

- [ ] **S30 — رابط انتقال فایل‌های خراب + نقاط ورود و کارت خطای فید**
  - **پیش‌نیاز:** `S15`، `S29`.
  - **فایل‌ها:** `ui/integrity/CorruptMoveFlow.kt`، `ui/HomeSetupScreen.kt`، `ui/feed/FeedToolsSheet.kt`، `ui/FeedScreen.kt`.
  - **کار:** انتخاب دسته مقصد (آواتار دایره‌ای + «ساخت دسته جدید»)، اتصال به انتقال گروهی مقاوم در برابر Crash (`S15`) + دکمه‌های ورود در Setup/گرید/ابزارها + کارت خطای سریع در `FeedScreen` («ارسال به دسته» / «نادیده بگیر») + نمایش نشانگر نتایج Quick Scan خودکار.

- [ ] **S31 — انتشار نسخه `v1.7.0`**
  - **پیش‌نیاز:** `S19`–`S30`.
  - **کار:** افزایش `versionCode` / `versionName = "1.7.0"`، `CHANGELOG.md`، CI سبز.
  - **`[DEVICE]`:** اجرای مجموعه نمونه اجباری پیوست الف‑۲ روی گوشی واقعی.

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
