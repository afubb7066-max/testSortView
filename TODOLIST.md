# TODOLIST — نقشه اجرایی گام‌به‌گام (SortView Android — نسخه ۵ نهایی)

> **راهنمای اجباری برای هوش مصنوعی / توسعه‌دهنده:**
> این فایل تنها مرجع رسمی اجرای کارها روی مخزن `afubb7066-max/testSortView` است.
> **سیاست محصولی قطعی (Android-First):** نسخه اندروید مستقل از دسکتاپ ویندوز است؛ هیچ قیدی برای سازگاری `config.json` با دسکتاپ وجود ندارد. فقط ارتقای ایمن کاربران فعلی اندروید (`v1.5.x` / `v1.6.x`) و لایسنس GPL-3.0 / اشاره به پروژه مرجع حفظ شود.
>
> **به‌روزرسانی معماری:** استخراج کنترلرها به `:core:controller`، انتقال تست‌های JVM، آداپتورهای اندرویدی در `:app`، حذف baseline حجم فایل و نگهبان مرز ماژول‌ها در این شاخه پیاده‌سازی شده است؛ تأیید نهایی آن همچنان وابسته به CI سبز و بررسی 85/85 است. مرجع معماری جاری [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) است؛ آمار معماری و مسیرهای قدیمی‌تر این نقشه، تاریخی‌اند.

## 🔺 اولویت اجرایی جاری و backlog تکمیلی

> این اولویت به درخواست کاربر بر صف تاریخی انتشار پایین‌تر مقدم است. CI/JVM برای baseline ادغام‌شدهٔ S48 در PRهای #30 و #31 سبز است؛ تغییرات تکمیلیِ در حال انجام در شاخهٔ فعال هنوز باید دوباره تست و CI شوند. **تأیید روی نمونهٔ اصلی یا گوشی واقعی نیز هنوز انجام نشده**. طبق R7، فریم سیاه یا بی‌صدایی به‌تنهایی هرگز `DEFINITELY_CORRUPT` نیست. شمارهای بخش وضعیت پایین‌تر فقط گام‌های شماره‌دار قدیمی را می‌شمارند و موارد تکمیلی این بخش را در بر نمی‌گیرند.

- [ ] **`S48` (P0) — تشخیص ویدیوهای غیرقابل‌پخش:** بررسی Quick/Deep و رگرسیون برای track گمشده/بدون sample، دیکد ناموفق و ویدیوی کوچک؛ همهٔ ابهام‌ها فقط `SUSPECT` و بدون انتخاب خودکار. کد فعلی نبودن ترک/نمونه را مشکوک می‌کند؛ در Deep فریم‌های پیاپیِ سیاه را مشکوک می‌داند و در صورت نامشخص/ناسازگار بودن قابلیت decoder نتیجه را سالم فرض نمی‌کند. **CI baseline در PRهای #30/#31 سبز است؛ تست/CI تغییر تکمیلی این شاخه هنوز pending است.** علت گزارش ۱۳۱ مورد از حدود ۱۵۰۰ ویدیو و نتیجهٔ روی دستگاه نیز تأیید نشده‌اند. **پذیرش نهایی:** نمونهٔ واقعی یا گوشی؛ بررسی هر دو تب «قطعاً خراب» و «مشکوک» و تأیید نبود انتخاب خودکار برای موارد مشکوک. تا آن زمان بهبود دقت اعلام نشود.
- [ ] **Backlog پس از P0 — تجربهٔ اسکن پوشهٔ بزرگ:** پوشه‌های حدود ۳۵٬۵۰۰ فایل هنگام بازگشت بی‌دلیل دوباره اسکن نشوند؛ کش، بازیابی فایل/موقعیت قبلی پس از خروج و ورود، و ابطال امن کش هنگام تغییر فایل بررسی شود.
- [ ] **Backlog — «بازکردن با»:** برنامه‌های سازگارِ نصب‌شده برای فایل فهرست شوند تا کاربر بتواند برنامهٔ دلخواه را انتخاب کند.
- [ ] **Backlog — مقصد ساخت دسته:** سایر مسیرهای ساخت سریع دسته خارج از مدیریت ممیزی شوند؛ در صورت نبود ورودی مقصد، مسیر مقصد از کاربر پرسیده شود و به مسیر پیش‌فرض اکتفا نشود. (دو مسیر `FeedSendSheet` و `CorruptMoveSheet` که بررسی شدند همین حالا ورودی مقصد دارند.)
- [ ] **Backlog — انتشار/versioning و workflow:** تطبیق tag، `versionName` و `versionCode`، CHANGELOG، release امضاشده و مسیر unsigned پیش از انتشار بررسی و خودکار شوند.
- [ ] **Backlog — ایمنی عملیات فایل:** Undo پایدار پس از crash، timeout سرویس روی Android 15، قواعد backup و پیش‌بررسی فضای مقصد تکمیل و با تست پوشش داده شوند.
- [ ] **Backlog — دوام prefs و ذخیره‌سازی:** به‌روزرسانی اتمی تنظیمات، سیاست `force(true)` و بررسی یکپارچگی/بازیابی پس از نوشتن ممیزی شود؛ فقط شکاف‌های اثبات‌شده اصلاح شوند.
- [ ] **Backlog — تست و کیفیت:** تست UI، سرعت/کش/بازیابی اسکن، باقی‌مانده‌های TODO، همگام‌سازی مستندات، workflow و گاردهای CI ادامه یابند.
- [x] **تصحیح گزارش شمار تست:** PDF دوباره به‌صورت دیداری بررسی شد؛ جدول صفحهٔ ۲ گزارش و پیوست صفحهٔ ۱۰ هر دو ۲۹۳ تست را نشان می‌دهند. عبارت گزارش مستقل در `docs/audits/INDEPENDENT-AUDIT-FA.md` اصلاح شد؛ استخراج متن PDF به‌علت RTL عدد را وارونه نشان می‌داد.

### صف تاریخی انتشار/نسخه‌گذاری (پس از P0؛ نه اولویت جاری)

> موارد `S00` و `S31a` پایین هنوز بدهی انتشارند؛ تا پایان رسیدگی P0 و اعتبارسنجی آن، این صف جلو برده نشود.
>
> 1. **`S00`** — افزودن چک تطابق نام تگ با `versionName` در `.github/workflows/release-apk.yml` *(کامیت جداگانه؛ نیازمند دسترسی `workflows` یا ویرایش دستی توسط صاحب مخزن)*
> 2. **`S31a`** — انتشار هات‌فیکس با APK امضاشده و تست `[DEVICE]` روی نمونه‌های واقعی.
> 3. سپس ادامهٔ گام‌های دیگر طبق اولویت و ممیزی تازه.

### نقشه نسخه‌گذاری (نیازمند بازطراحی پس از S48)
- `v1.6.2` قبلاً به‌عنوان تگ روی کد قدیمی‌ترِ PR #17 استفاده شده است؛ **آن تگ را دوباره استفاده نکنید**. فیکس‌های شاخهٔ جاری با همان نام/شماره قابل انتشار نیستند.
- پس از اعتبارسنجی S48، نسخه و `versionCode` بعدیِ استفاده‌نشده، CHANGELOG و workflow انتشار تعیین شوند؛ زنجیرهٔ قدیمی `v1.7.0` تا `v2.0.0` فقط طرح تاریخی است و باید با وضعیت تگ‌ها دوباره تطبیق داده شود.

---

## ۰) مشخصات فنی واقعی مخزن (بازبینی‌شده از سورس شاخهٔ جاری)

- **مبنای شاخهٔ فعال:** `219699c05cc7c3e3b31a14772feb7c8fd095d2a9` (ادغام PR #31؛ تگ فعلی HEAD برابر `v1.6.4`)؛ نسخهٔ سورس در `android/app/build.gradle.kts` هنوز **`1.6.2`** (`versionCode = 23`) است. بررسی refs نشان داد تگ‌های `v1.6.2` تا `v1.6.4` همگی همین metadata را دارند؛ پیش از انتشار بعدی باید S00 و افزایش versionCode انجام شود.
- **زنجیره ابزار:** AGP `8.7.3` | Kotlin `2.0.21` | Gradle `8.10.2` | JDK `17`.
- **SDK:** `minSdk = 26` | `targetSdk = 35` | `compileSdk = 35`.
- **دسترسی به فایل‌ها:** دسترسی مستقیم `java.io.File` با `MANAGE_EXTERNAL_STORAGE` و پشتیبان SAF از طریق `TreeUriResolver.kt`؛ Android adapters، `StorageVolumes.kt` و URI resolution در `:app` باقی می‌مانند.
- **ماژول‌ها:** هفت ماژول (`:app`, `:core:model`, `:core:probe`, `:core:scan`, `:core:transfer`, `:core:controller`, `:data:store`). `SortViewModel.kt` یک facade اندرویدی ۲۷۰ خطی است؛ کنترلرها و پورت‌های پلتفرم‌خنثی در `:core:controller` هستند، و آداپتورهای Bitmap/SAF در `:app`.
- **نگهبان اندازه:** همهٔ فایل‌های Kotlin حداکثر ۴۰۰ خط هستند؛ `config/file-size-baseline.txt` خالی از استثناءهاست. تست معماریِ اجراشده در CI، نبودن وابستگی‌های Android/AndroidX در `android/core/**` و `android/data/**` را بررسی می‌کند؛ `scripts/check-module-boundaries.sh` همان بررسی را برای اجرای محلی فراهم می‌کند.
---

## ۰.۵) خلاصه وضعیت زنده کارها (کامل / دارای نقص باز / انجام‌نشده)

- **✅ کامل‌شده و تأییدشده در نقشهٔ محصول (۱۴ گام):** `S01`، `S02`، `S19`، `S20`، `S21`، `S22`، `S23`، `S24a`، `S24b` (رفع باگ برچسب `zipUse@` + تزریق `ZipDeepLimits` + ۴ تست `ZipDeepLimitsTest`)، `S25`، `S26`، `S27`، `S29a`، `S29b` (`ON_START` auto-resume).
  - *وضعیت تشخیص فایل خراب:* baseline S48 در PRهای #30 و #31 CI/JVM سبز داشته است؛ تغییر تکمیلی فعلی در شاخه هنوز تست/CI نشده است. کلیپ گزارش‌شدهٔ کاربر روی نمونه/گوشی بازتولید نشده و **بهبود دقت تأیید نشده است**. گیت `[DEVICE]` باز است؛ S48 برای انتشار کامل محسوب نشود.
- **⚠️ بدهی انتشار فیکس (پس از گیت `[DEVICE]` مربوط به S48):** `S00` (نگهبان تگ/نسخه در `release-apk.yml`)، `S31a` (تعیین تگ تازه + افزایش `versionCode` از 23 + تأیید `Release APK` و تست `[DEVICE]`؛ `v1.6.2`، `v1.6.3` و `v1.6.4` استفاده شده‌اند).
- **🛠️ ماژولارسازی کنترلرها (این شاخه):** `:core:controller`، انتقال تست‌های JVM، آداپتورهای Android در `:app`، تقسیم فایل‌های بزرگ، baseline خالی، نگهبان مرز ماژول‌ها و مستند معماری پیاده‌سازی شده‌اند؛ گیت نهایی هنوز CI سبز و بررسی reviewer برابر 85/85 است.
- **❌ هنوز انجام‌نشده در نقشهٔ محصول (۴۰ گام):** `S03`، `S03b`، فاز ۱ (`S04`–`S18` شامل `S12b` و `S17b`)، باقی‌مانده فاز ۲ (`S28`، `S30` نیمه‌کامل، `S31b`)، فاز ۳ (`S32`–`S39`)، فاز ۴ (`S40`–`S47`).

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
- **[R3] ایمنی مطلق فایل‌ها:** هرگز فایل کاربر را خودکار حذف یا رونویسی نکن. تمام جابه‌جایی‌ها از `TransferEngine` + `UndoController` + `UndoJournal` *(پس از `S13`)* عبور می‌کنند.
- **[R4] ایمنی پوشه در Undo:** فقط پوشه‌های ساخته‌شده در همان عملیات (`createdDirs`) که اکنون خالی‌اند هنگام Undo حذف شوند؛ هیچ پوشه از‌قبل‌موجودی هرگز پاک نشود.
- **[R5] بدون لگ روی Main Thread و اسکن عادی:** هیچ `stat` / `length()` / `lastModified()` / `BitmapFactory` / `MediaMetadataRetriever` / `ExifInterface` روی Main Thread یا وسط اسکن عادی پوشه اجرا نشود.
- **[R6] ذخیره‌ساز یکپارچه:** همه فایل‌های JSON جدید روی `AtomicJsonStore` (`schemaVersion` + نوشتن اتمی `tmp+fsync+rename` + قفل همزمانی + `*.corrupt`) ساخته شوند.
- **[R7] قواعد ضد مثبت‌کاذب در تشخیص خرابی:**
  - شکست دیکدر (`BitmapFactory` / `ImageDecoder` / `MediaExtractor` / `MediaMetadataRetriever`) **به‌تنهایی هرگز `DEFINITELY_CORRUPT` نیست** (فقط `SUSPECT` یا `UNSUPPORTED`).
  - عکس **Motion Photo / MPF** (داده ویدیو بعد از `FF D9`) سالم است، نه خراب.
  - ویدیوی **MP4/M4A کامل با تریلر انتهایی** (مانند `SEFH…SEFT` سامسونگ یا تگ/پدینگ پس از `moov`) سالم است؛ فقط بریدگی در `mdat`/`moov`/`moof` قطعی است.
  - **WAV استریم/ضبط‌کننده** (`riffSize == 0` یا `0xFFFFFFFF`) سالم است؛ فقط WAV با اندازه معقولِ بریده‌شده قطعی است.
  - فایل با پسوند اشتباه (مثلاً PNG یا WebP با `.jpg`) ← **`WRONG_EXTENSION`** (سالم + یادداشت)، نه خراب.
  - **PDF رمزدار**، **HEIC** بدون دیکدر سازگار، **SVG** و **ZIP رمزدار/bzip2/LZMA/AES** ← **`UNSUPPORTED`**، هرگز خراب نیستند.
  - **فایل ۰ بایتی** و **۴KB ابتدایی تمام‌صفر (`0x00`)**: فقط برای فرمت‌های شناخته‌شده با ساختار/امضای اجباری ← `DEFINITELY_CORRUPT`؛ برای پسوند ناشناخته، `svg` یا `.nomedia` ← `UNSUPPORTED`.
  - **PNG با CRC نامعتبر** در حالت Deep ← `SUSPECT` (نه قطعی).
  - **فایل‌های در حال دانلود/نوشتن** (`.part/.crdownload/.tmp/.download/.partial` یا تغییریافته کمتر از ۲ دقیقه پیش): اسکن آن‌ها به تعویق بیفتد.
  - **تغییر فایل حین Probe:** پس از پایان Probe دوباره `size/mtime` چک شود؛ اگر عوض شده بود نتیجه کش نشود.
  - **محافظ Zip Bomb در حالت Deep:** سقف صریح برای حجم بازشده، تعداد ورودی‌ها، نسبت فشرده‌سازی و زمان هر فایل ← **`SUSPECT` (`ZIP_BOMB_LIMIT`)**.
- **[R8] دو زبان + ۶ تم + RTL + عمودی:** همه متون جدید در `values/strings.xml` و `values-fa/strings.xml`، سازگار با ۶ تم و RTL؛ ریل فید با `LayoutDirection.Ltr` و جهت صفحه قفل روی `portrait`.

---

## ۳) نقشه گام‌به‌گام (گام‌های اتمیک)

### فاز ۰ — تثبیت زیرساخت پایه و نگهبان‌های CI (`S00`–`S03b`)

- [ ] **S00 — نگهبان برابری نام تگ با `versionName` در `release-apk.yml` (پیش از نسخهٔ بعدی)**
  - **پیش‌نیاز:** ندارد (کامیت جداگانه پیش از تگ بعدی؛ `v1.6.2` قبلاً استفاده شده و نباید دوباره به‌کار رود).
  - **فایل‌ها:** `.github/workflows/release-apk.yml`.
  - **کار:** افزودن یک مرحله در ابتدای جاب `release` (وقتی `github.ref` با `refs/tags/v` شروع می‌شود) که `versionName` را از `android/app/build.gradle.kts` بخواند و اگر `"v$versionName" != "$GITHUB_REF_NAME"` بود، بیلد را با پیام خطای شفاف متوقف کند. *(توجه: ویرایش `.github/workflows/` نیازمند دسترسی `workflows` است؛ اگر اپ گیت‌هاب مجوز نداشت توسط صاحب مخزن مستقیم اعمال شود.)*

- [x] **S01 — نگهبان حجم فایل در CI (`P0.2`)**
  - **فایل‌ها:** `scripts/check-file-sizes.sh`، `config/file-size-baseline.txt`، `.github/workflows/build-apk.yml`.
  - **انجام شد (PR #7؛ به‌روزرسانی در شاخهٔ جاری):** اسکریپت نگهبان ۴۰۰ خطی در CI است؛ پس از تقسیم فایل‌های بزرگ، baseline اکنون بدون هیچ ورودی استثناء باقی مانده است.

- [x] **S02 — ذخیره‌ساز اتمی (`P0.3`)**
  - **فایل‌ها:** `data/store/AtomicJsonStore.kt`، `AtomicJsonStoreTest.kt`.
  - **انجام شد (مرج در `main`):** پایه ذخیره‌ساز اتمی JSON (`schemaVersion`، `tmp+fsync+rename`، قفل `ReentrantLock` و بازیابی `*.corrupt`) همراه با ۱۰ تست واحد JVM پیاده‌سازی و با CI سبز در `main` مرج شد.

- [ ] **S03 — قوانین Android Auto Backup**
  - **پیش‌نیاز:** `S02` و انتشار نسخه‌ای که پس از اعتبارسنجی S48 انتخاب می‌شود.
  - **فایل‌ها:** `AndroidManifest.xml`، `res/xml/data_extraction_rules.xml` (API 31+)، `res/xml/backup_rules.xml` (API ≤30).
  - **کار:** حذف `sessions/`، `reviewed/`، `undo_journal.json` و `cache/` از Auto Backup (تنظیمات اصلی و آواتارها بمانند).
  - **پذیرش:** بیلد دیباگ و تست‌ها سبز.

- [ ] **S03b — زیرساخت تست UI با Compose / Robolectric + سه تست رگرسیون واقعی**
  - **پیش‌نیاز:** `S01`.
  - **فایل‌ها:** `android/app/build.gradle.kts` (افزودن وابستگی‌های `testImplementation` برای `ui-test-junit4` و `robolectric`) + تست‌های UI در `android/app/src/test/.../ui/`.
  - **کار:** راه‌اندازی تست‌های UI روی JVM (قابل اجرا در `testDebugUnitTest` CI بدون امولاتور) با حداقل ۳ تست رگرسیون برای باگ‌های واقعی پروژه:
    1. `StoragePickerScreen`: پوشه‌ای با N آیتم (مثلاً ۳۰ فایل/پوشه) همه N آیتم را بدون قیچی‌شدن لیست نمایش دهد.
    2. ریل کناری `FeedScreen`: هر دکمه ریل هدف لمسی حداقل `48dp × 48dp` داشته باشد و با دسترسی‌پذیری سازگار باشد.
    3. شیت ارسال دسته‌ها (`FeedSendSheet` / `CorruptMoveSheet`): همه دسته‌های تعریف‌شده بدون افتادگی رندر شوند.

---

### زیرسیستم تشخیص فایل خراب و انتشار تاریخی `v1.6.2` (`S19`–`S31b`)

#### جدول رسمی پوشش واقعی فرمت‌ها در `FileProbe` (منطبق با کد فعلی)
| دسته | فرمت‌ها | Quick Scan (کد واقعی) | Deep Scan (کد واقعی) |
|---|---|---|---|
| تصاویر ساختاری | `jpg/jpeg`, `png`, `webp` | Magic + Walker (`JpegWalker` با Motion Photo / `PngWalker` / `RiffWalker`) + `BitmapFactory.inJustDecodeBounds` | دیکد کامل (`ImageDecoder` API 28+ / `BitmapFactory`) + CRC چانک‌های PNG (`SUSPECT`) |
| تصاویر هدرمحور | `gif`, `bmp` | **فقط هدر و طول پایه** (`GIF87a`/`GIF89a` یا هدر `BM` + طول) + `inJustDecodeBounds` | دیکد کامل (`ImageDecoder` ← شکست فقط `SUSPECT`) |
| تصاویر خاص / وکتور | `heic/heif`, `avif`, `raw/dng`, `svg` | `UNSUPPORTED` (`svg` کاملاً مستثنا از قاعده HTML-در-باینری؛ هرگز مثبت کاذب) | `UNSUPPORTED` |
| ویدیو ISO BMFF | `mp4`, `m4v`, `mov`, `3gp` | `Mp4AtomWalker` (`moov` + ۳۲/۶۴ بیت + تحمل تریلر انتهایی پس از `moov`) + `MediaExtractor`/`MediaMetadataRetriever` | پیمایش sampleها با `MediaExtractor.advance()` (سقف ۵۰٬۰۰۰ نمونه / ۱۰ ثانیه) |
| ویدیو EBML | `mkv`, `webm` | **فقط امضای ابتدای فایل (`1A 45 DF A3`)** + `MediaExtractor`/`MediaMetadataRetriever` *(نه `Mp4AtomWalker`)* | پیمایش sampleها با `MediaExtractor.advance()` |
| ویدیو قدیمی | `avi`, `wmv`, `flv`, `rmvb` | ۰ بایت ← `DEFINITELY_CORRUPT`؛ غیر از آن `UNSUPPORTED` | `UNSUPPORTED` |
| صوت ساختاری | `wav`, `m4a` | `wav`: `RiffWalker` (تحمل `riffSize == 0 / 0xFFFFFFFF`)؛ `m4a`: `Mp4AtomWalker` + `MediaExtractor` | **برابر با Quick** (`probeAudio` پارامتر عمق ندارد) |
| صوت امضامحور | `mp3`, `aac`, `ogg`, `flac` | **فقط امضای ابتدای فایل** (`OggS`/`fLaC`/`ID3`/sync؛ نبود sync در mp3 ← `SUSPECT`) + `MediaExtractor` | **برابر با Quick** (`probeAudio` پارامتر عمق ندارد) |
| اسناد | `pdf` | `%PDF-` در ۱۰۲۴ بایت اول + `%%EOF` (`SUSPECT`) + `PdfRenderer` (رمزدار ← `UNSUPPORTED`) | برابر با Quick (باز کردن امن و شمارش صفحه با `PdfRenderer`) |
| آرشیو ZIP | `zip`, `docx`, `xlsx`, `pptx`, `epub`, `apk` | `ZipTailReader` (EOCD با داده انتهایی + `prefix` برای SFX + CD؛ ناسازگاری CD ← `SUSPECT`) | `commons-compress` + `canReadEntryData` + CRC32 + محافظ Zip Bomb (`zipUse@` + `ZipDeepLimits`) |
| آرشیو دیگر | `rar`, `7z`, `tar`, `gz` | **فقط شناسایی نوع + ۰ بایت** (خارج از بررسی سلامت عمیق ← `UNSUPPORTED`) | فقط شناسایی نوع (`UNSUPPORTED`) |

- [x] **S19 — مدل‌های Probe و رابط خواندن امن (`ProbeModels` + `ProbeSource`)**
  - **فایل‌ها:** `media/probe/ProbeModels.kt` (`PROBE_VERSION` فعلی ۸؛ نسخهٔ اولیهٔ این گام ۲ بود)، `media/probe/ProbeSource.kt`.
  - **وضعیت:** کامل و سبز ✅ — `IntegrityStatus` ۵ حالته، `ProbeDepth`، `ProbeResult` و `ProbeSource` (`FileProbeSource` + `ByteArrayProbeSource`).

- [x] **S20 — کش واحد Probe (`ProbeCache`)**
  - **فایل‌ها:** `media/probe/ProbeCache.kt`، تست در `FileProbeAndScannerTest.kt` و `ZipAndRegressionProbeTest.kt`.
  - **وضعیت:** پیاده‌سازی پایه کامل است؛ تغییر فعلی S48 نسخهٔ کش را به `PROBE_VERSION = 8` افزایش می‌دهد و تست، رد کردن نتیجه‌های نسخهٔ ۷ و قدیمی‌تر را پوشش می‌دهد؛ تست/CI این بامپ هنوز pending است. کلید شامل `SHA-256(volumeId|canonicalPath|size|mtime|probeVersion|depth)` است و تغییر فایل پیش از ذخیره کنترل می‌شود.

- [x] **S21 — تشخیص امضا و پسوند اشتباه (`Sniffer`)**
  - **فایل‌ها:** `media/probe/Sniffer.kt`، تست در `WalkersAndSnifferTest.kt` و `ZipAndRegressionProbeTest.kt`.
  - **وضعیت:** کامل و سبز ✅ — تشخیص Magic Bytes، HTML/JSON در پسوندهای باینری (`KNOWN_STRUCTURED_EXTS` فقط؛ `svg` مستثنا و `UNSUPPORTED`)، جست‌وجوی `%PDF-` در ۱۰۲۴ بایت اول، قوانین ۰ بایت / ۴KB تمام‌صفر و `WRONG_EXTENSION`.

- [x] **S22 — Walkerهای تصویر (`JpegWalker` + `PngWalker`)**
  - **فایل‌ها:** `media/probe/ImageWalkers.kt`، تست در `WalkersAndSnifferTest.kt`.
  - **وضعیت:** کامل و سبز ✅ — `JpegWalker` با پشتیبانی Motion Photo / MPF؛ `PngWalker` با بررسی امضا، چانک‌ها و `IEND` در Quick و CRC چانک‌ها در Deep (`SUSPECT`). *(محدودیت شناخته‌شده: GIF بریده و خراب‌شدن ۱ بایت وسط JPEG فقط در دیکد اندروید ← `SUSPECT` کشف می‌شوند.)*

- [x] **S23 — Walkerهای کانتینر (`RiffWalker` + `Mp4AtomWalker` + `PdfStructureWalker`)**
  - **فایل‌ها:** `media/probe/ContainerWalkers.kt`، تست در `WalkersAndSnifferTest.kt` و `ZipAndRegressionProbeTest.kt`.
  - **وضعیت:** کامل و سبز ✅ — `RiffWalker` (WAV pipe `0xFFFFFFFF` / `size=0` ← `OK`، WAV/WebP بریده ← `DEFINITELY_CORRUPT`)؛ `Mp4AtomWalker` (۳۲/۶۴ بیت، `moov` ابتدا/انتها، Fragmented، تحمل تریلر انتهایی/سامسونگ `SEFH…SEFT` پس از `moov`، حفظ تشخیص بریدگی `mdat`/`moov`/`moof`)؛ `PdfStructureWalker` (`%PDF-` در ۱۰۲۴ بایت اول + `%%EOF`).

- [x] **S24a — بررسی‌کننده ZIP پایه (`ZipWalker.kt` — Quick + ساختار Commons Compress)**
  - **فایل‌ها:** `media/probe/ZipWalker.kt`، تست در `WalkersAndSnifferTest.kt` و `ZipAndRegressionProbeTest.kt`.
  - **وضعیت:** کامل و سبز ✅ — Quick با ۰ مثبت کاذب (صفر/داده انتهایی، پیشوند SFX، ZIP خالی ۲۲ بایتی، بریده‌شده ۶۰٪ ← قطعی، ناسازگاری CD ← `SUSPECT`) + رد ایمن ورودی‌های رمزدار PKWARE/AES و روش‌های `bzip2`/`LZMA`/`Deflate64` در Deep.

- [x] **S24b — رفع باگ برچسب `return@use` در `ZipWalker.verifyDeepZip` + تست‌های `ZIP_BOMB`**
  - **پیش‌نیاز:** `S24a`.
  - **فایل‌ها:** `media/probe/ZipWalker.kt` (`ZipDeepLimits` + `zf.use zipUse@{ ... }`)، `ZipDeepLimitsTest.kt`.
  - **وضعیت:** کامل و سبز ✅ — خروجی‌های `SUSPECT(ZIP_BOMB_LIMIT)` از طریق `return@zipUse` مستقیم برمی‌گردند (دیگر به چک CRC نمی‌رسند)، سقف‌های `ZipDeepLimits` تزریق‌پذیر شدند، و ۴ تست JVM (۵MB صفر با نسبت > ۱۰۰، سقف حجم تزریقی، تغییر ۱ بایت در DEFLATED و ZIPهای رمزدار/bzip2/LZMA) پاس شدند.

- [x] **S25 — پروب‌های اندرویدی (`DefaultAndroidProbeDelegate`)**
  - **فایل‌ها:** `media/probe/AndroidProbes.kt`، تست تصمیم‌گیری در `FileProbeAndScannerTest.kt`.
  - **وضعیت:** پیاده‌سازی پایه و تست‌های قبلی موجود است (`BitmapFactory`/`ImageDecoder`/`MediaExtractor`/`MediaMetadataRetriever`/`PdfRenderer` با رعایت R7). baseline S48 در PRهای #30/#31 سبز بوده؛ تغییر تکمیلی فعلی و تأیید `[DEVICE]`/نمونهٔ گزارش‌شده هنوز باز است.

- [x] **S26 — هماهنگ‌کننده یکپارچه (`FileProbe`)**
  - **فایل‌ها:** `media/probe/FileProbe.kt`، تست در `WalkersAndSnifferTest.kt`، `FileProbeAndScannerTest.kt` و `ZipAndRegressionProbeTest.kt`.
  - **وضعیت:** کامل و سبز ✅ — اتصال `Sniffer` + Walkerها + پروب‌های اندرویدی + `ProbeCache` + بررسی مجدد `size/mtime` پیش از ذخیره کش.

- [x] **S27 — لیست نادیده و هسته اسکنر (`IntegrityIgnoreStore` + `IntegrityScanner`)**
  - **فایل‌ها:** `data/integrity/IntegrityIgnoreStore.kt`، `media/probe/IntegrityScanner.kt`، تست در `FileProbeAndScannerTest.kt`.
  - **وضعیت:** کامل و سبز ✅ — `IntegrityIgnoreStore` روی `AtomicJsonStore` (`canonicalPath|size|mtime`)؛ `IntegrityScanner` با `Semaphore(2)`، پیشرفت زنده، Pause/Resume، لغو فوری، و تعویق فایل‌های در حال دانلود (`.part/.crdownload/.tmp/.download/.partial` یا تغییر `< ۲ دقیقه`).

- [x] **S29a — رابط نتایج و انتقال پایه فایل‌های خراب (`CorruptFilesScreen` + `CorruptMoveSheet`)**
  - **فایل‌ها:** `ui/integrity/CorruptFilesScreen.kt`، `ui/integrity/CorruptFilesComponents.kt`، `ui/integrity/CorruptMoveSheet.kt`، `ui/integrity/IntegrityStrings.kt`، `ui/HomeSetupScreen.kt`، `MainActivity.kt`، `ui/SortViewModel.kt`، `strings.xml` (`en`/`fa`).
  - **وضعیت:** پیاده‌سازی و سبز ✅ — اسکن سریع/عمیق، نوار پیشرفت، Pause/Cancel، دو تب «قطعاً خراب» و «مشکوک»، پیش‌انتخاب خودکار فقط برای عکس و ویدیو، فیلتر نوع، دلیل دقیق، دکمه «سالم است» روی `Dispatchers.IO`، شیت انتقال با آواتارهای دایره‌ای + ساخت سریع دسته + دیالوگ تأیید + Snackbar با Undo، و مکث خودکار در `ON_STOP`.

- [x] **S29b — ادامه خودکار اسکن در `ON_START` داخل `CorruptFilesScreen.kt`**
  - **پیش‌نیاز:** `S29a`.
  - **فایل‌ها:** `ui/integrity/CorruptFilesScreen.kt`.
  - **وضعیت:** کامل و سبز ✅ — با فلگ `pausedByLifecycle`، اگر `ON_STOP` اسکن فعال را مکث کرده باشد در `ON_START` به‌طور خودکار `scanner.resume()` فراخوانی می‌شود (بدون لغو مکث دستی کاربر).

- [ ] **S31a — انتشار فیکس تشخیص با نسخهٔ استفاده‌نشده (تأیید APK و تست واقعی فایل خراب)**
  - **پیش‌نیاز:** `S00`، `S24b`، `S29b`، `S48`؛ تگ‌های `v1.6.2`، `v1.6.3` و `v1.6.4` استفاده شده‌اند و نباید جابه‌جا/تکرار شوند. انتشار تا تأیید تست‌های رگرسیون، افزایش `versionCode` و اعتبارسنجی نمونه/دستگاه متوقف بماند.
  - **کار:** پس از بازبینی تگ‌ها، تعیین `versionName`/`versionCode` بعدی، به‌روزرسانی `CHANGELOG.md`، سبز بودن `Build APK`، زدن تگ تازه و تأیید ساخت و امضای APK در `Release APK` (با چک تطابق تگ و `versionName`).
  - **`[DEVICE]`:** اجرای نمونهٔ واقعی در هر دو حالت سریع و عمیق و چک تشخیص، تب‌های قطعی/مشکوک، انتقال و Undo روی گوشی واقعی.

---

### فاز ۱ — `v1.7.0`: ماژولارسازی پیش‌نیاز + نشست + مرورشده + Undo مقاوم در برابر Crash + انتخاب بازه‌ای + `FeedPlayerPool` (`S04`–`S18`)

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

- [ ] **S09 — ذخیره‌ساز مستقل «مرور شد» (`ReviewedStore`) با اثرانگشت فایل**
  - **پیش‌نیاز:** `S02`، `S07`.
  - **فایل‌ها:** `data/session/ReviewedStore.kt`، `ReviewedStoreTest.kt`.
  - **کار:** ذخیره جداگانه از نشست در `filesDir/reviewed/<folderKey>.tsv` با رکورد **`{path, size, mtime}`** و نوشتن دسته‌ای/debounced؛ **بررسی تنبل اثرانگشت** فقط هنگام نمایش همان یک صفحه (روی `IO`، نه حین اسکن عادی — R5) تا اگر فایلی بعداً ویرایش یا جایگزین شد برای همیشه «مرورشده» نماند. **سقف پیش‌فرض: ۵۰٬۰۰۰ ورودی** (حذف LRU قدیمی‌ترین‌ها). متدها: `mark(path, size, mtime)`, `unmark(path)`, `isReviewed(path, size, mtime)`, `pruneMissing(presentPaths)`, `clear`.
  - **تست:** افزودن/حذف/Undo، تغییر `size`/`mtime` ← ابطال خودکار، فیلتر O(1)، پاکسازی پس از اسکن کامل، تست سرعت روی ۲۰٬۰۰۰ ورودی و اعمال سقف ۵۰٬۰۰۰.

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
  - **فایل‌ها:** `fs/TransferEngine.kt` (از طریق یک callback/listener کوچک)، `ui/controller/UndoController.kt`، `data/undo/UndoJournalCoordinator.kt` (جدید)، تست JVM.
  - **کار:** ثبت ورودی `PREPARED` **پیش از شروع عملیات** و به‌روزرسانی وضعیت هر فایل در مراحل کپی/تأیید/حذف مبدأ/تکمیل (بدون افزایش baseline `TransferEngine.kt`).

- [ ] **S12b — پشتیبانی `TransferService.onTimeout` برای اندروید ۱۵ (`dataSync`)**
  - **پیش‌نیاز:** `S12`.
  - **فایل‌ها:** `fs/TransferService.kt`، تست JVM / منطق توقف ایمن.
  - **کار:** پیاده‌سازی `override fun onTimeout(startId: Int, fgsType: Int)` در `TransferService` برای سقف زمانی سرویس `dataSync` در Android 15 (API 35): توقف تمیز صف جاری (بدون بریدن فایل نیمه‌کاره، ثبت ایمن وضعیت در `UndoJournal`)، بستن اعلان و فراخوانی `stopSelf(startId)` پیش از کرش `ForegroundServiceDidNotStopInTimeException`.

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
    - `FeedRangeSelector`: سه حالت («از اول تا اینجا» `0..current`، «از اینجا تا آخر» `current..last`، «لنگر A→B» `min..max`) با **Snapshot مسیرها** هنگام شروع لنگر (اگر کاربر وسط انتخاب مرتب‌سازی یا فیلتر را عوض کرد، انتخاب بازه لغو و با بنر اطلاع داده شود).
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

- [ ] **S17b — مخزن دو پخش‌کننده ویدیو برای تجربه فوری Reels (`FeedPlayerPool`)**
  - **پیش‌نیاز:** `S05` (و بدون افزایش baseline `FeedScreen.kt`).
  - **فایل‌ها:** `ui/feed/FeedPlayerPool.kt` (جدید)، اتصال در `ui/FeedScreen.kt`، تست JVM برای چرخه عمر و آزادسازی.
  - **کار:** مدیریت حداکثر **۲ نمونه `ExoPlayer`** (پخش‌کننده فعال صفحه فعلی + پیش‌بارگذاری آماده صفحه بعدی برای شروع فوری ویدیو در سوایپ)، پاکسازی کامل در `ON_STOP`/`onDispose`، و رعایت دقیق **قانون ۲۰۰ms آزادسازی فایل (`releasePath`) پیش از ارسال/انتقال** تا هیچ فایل ویدیویی حین جابه‌جایی قفل نباشد.

- [ ] **S18 — انتشار نسخه `v1.7.0`**
  - **پیش‌نیاز:** `S03`–`S17b`.
  - **کار:** افزایش `versionCode` / `versionName = "1.7.0"`، تکمیل `CHANGELOG.md`، سبز بودن `Build APK` + `Release APK` (با چک تطابق تگ و `versionName`).
  - **`[DEVICE]`:** اجرای پیوست الف‑۱ توسط کاربر روی گوشی واقعی.

---

### تکمیل فاز ۲ — `v1.8.0`: Quick Scan خودکار پس‌زمینه + یکپارچه‌سازی کامل با فید و ژورنال Undo (`S28`، `S30`، `S31b`)

- [ ] **S28 — چرخه عمر گرما/باتری اسکنر + Quick Scan خودکار پس‌زمینه**
  - **پیش‌نیاز:** `S27`، `S29b`.
  - **فایل‌ها:** `media/probe/AutoIntegrityMonitor.kt`، تنظیم در `android_prefs.json`، تست JVM.
  - **کار:**
    - مکث/ادامه خودکار روی باتری `< ۱۵٪` (بدون شارژ) و گرمای دستگاه (`ThermalStatus >= MODERATE`).
    - **Quick Scan خودکار پس‌زمینه:** کلید روشن/خاموش در تنظیمات با **پیش‌فرض خاموش (`false`) تا پایان بنچمارک `S47`**. وقتی کاربر روشن کند، پس از پایان اسکن معمولی پوشه یک Quick Scan سبک مستقل در پس‌زمینه آغاز می‌شود (فید منتظرش نمی‌ماند)، از `ProbeCache` استفاده می‌کند و نتایج تدریجی منتشر می‌شوند (Deep همیشه فقط دستی است).

- [ ] **S30 — تکمیل نقاط ورود، اتصال به ژورنال Undo و کارت خطای فید**
  - **پیش‌نیاز:** `S10`، `S15`، `S28`، `S29b`.
  - **انجام‌شده قبلی:** `CorruptMoveSheet.kt` + اتصال به `UndoController.doEnqueue` + دکمه ورود در `HomeSetupScreen.kt`.
  - **کار باقی‌مانده:** ارتقای انتقال گروهی فایل‌های خراب به `FeedBatchSender` + `UndoJournal` (`S15`)، افزودن نقطه ورود در `FeedToolsSheet` (`S10`) و نمای گرید، کارت خطای سریع در `FeedScreen` («ارسال به دسته» / «نادیده بگیر») و نشانگر نتایج Quick Scan خودکار (`S28`).

- [ ] **S31b — انتشار نسخه `v1.8.0`**
  - **پیش‌نیاز:** `S28`، `S30`.
  - **کار:** افزایش `versionCode` / `versionName = "1.8.0"`، `CHANGELOG.md`، CI سبز (`Build APK` + `Release APK`).
  - **`[DEVICE]`:** اجرای پیوست الف‑۲ کامل (شامل Quick Scan خودکار و کارت خطای فید) روی گوشی واقعی.

---

### فاز ۳ — `v1.9.0`: مرتب‌سازی پیشرفته، زیرپوشه خودکار تاریخ و فیلتر کیفیت (`S32`–`S39`)

- [ ] **S32 — موتور مرتب‌سازی ۷ حالته + کش `FileMeta` (`size`/`mtime`)**
  - **پیش‌نیاز:** `S07`.
  - **فایل‌ها:** `ui/feed/FeedSortEngine.kt`، `scan/FileMeta.kt`، `scan/ScanCache.kt` (ارتقای نسخه کش)، `FeedSortEngineTest.kt`.
  - **کار:** `enum FeedSortMode { NAME, TYPE, NEWEST, OLDEST, LARGEST, SMALLEST, RANDOM }`. خواندن `size`/`mtime` فقط هنگام نیاز (روی `IO`) و کش در `ScanCache`. برای `RANDOM` ترتیب قطعی با **`hash(seed + canonicalPath)`** (`stableFileId = canonicalPath`، کاملاً مستقل از ترتیب اولیه ورودی) و تساوی با نام طبیعی.

- [ ] **S33 — اتصال مرتب‌سازی به فید و گرید + حفظ فایل جاری**
  - **پیش‌نیاز:** `S32`.
  - **فایل‌ها:** `ui/feed/FeedSortSheet.kt`، اتصال در `ScanController`/`FeedScreen`/`SortGridContent`، `strings.xml` (`en`/`fa`).
  - **کار:** ذخیره `sortMode` و `randomSeed` در `FolderSessionStore`، دکمه «بُر زدن مجدد»، حفظ لنگر Pager روی همان فایل فعلی هنگام تغییر مرتب‌سازی.

- [ ] **S34 — استخراج‌کننده تاریخ فایل (`DateExtractor`)**
  - **پیش‌نیاز:** `S01`.
  - **فایل‌ها:** `fs/DateExtractor.kt`، `DateExtractorTest.kt`.
  - **کار:** استخراج تاریخ (منطقه زمانی محلی) با منابع مجزا و قابل تست: ۱) تاریخ نام فایل (`IMG_20240101_...`، `PXL_...`، واتس‌اپ `IMG-20240101-WA...`)، ۲) EXIF `DateTimeOriginal` عکس، ۳) `METADATA_KEY_DATE` ویدیو/صوت، ۴) `lastModified`؛ رد تاریخ `< ۱۹۹۰` یا `> فردا`.

- [ ] **S35 — حل‌کننده زیرپوشه تاریخ (`DateSubfolderResolver`) و کلید ذخیره تنظیمات دسته**
  - **پیش‌نیاز:** `S34`.
  - **فایل‌ها:** `fs/DateSubfolderResolver.kt`، `data/AndroidPrefs.kt`، `ui/controller/FeedController.kt`، `DateSubfolderResolverTest.kt`.
  - **کار:** اولویت‌بندی منابع (EXIF ← متادیتا ← نام فایل ← `lastModified` ← `unknown-date`)، فرمت‌های `OFF`/`YYYY`/`YYYY_MM`/`YYYY_SLASH_MM`/`YYYY_MM_DD`.
  - **محل ذخیره و جلوگیری از یتیم‌شدن کلید:** ذخیره در `FeedPrefs` (`android_prefs.json`) با فیلدهای `defaultDateSubfolderFormat: String = "OFF"` و `categoryDateSubfolderFormats: Map<String, String> = emptyMap()` با کلید مسیر نرمال‌شده دسته (مشابه `categoryAvatars`)؛ پاکسازی خودکار در `FeedController.forgetCategoryIfPresent(path)` و انتقال کلید هنگام ویرایش مسیر دسته در `CategoryController` (تا هیچ تنظیم یتیمی نماند).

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

- [ ] **S39 — انتشار نسخه `v1.9.0`**
  - **پیش‌نیاز:** `S32`–`S38`.
  - **کار:** افزایش `versionCode` / `versionName = "1.9.0"`، `CHANGELOG.md`، CI سبز (`Build APK` + `Release APK`).
  - **`[DEVICE]`:** اجرای پیوست الف‑۳ روی گوشی واقعی.

---

### فاز ۴ — `v2.0.0`: تکمیل ماژولارسازی UI، تنظیمات یکپارچه و پولیش نهایی (`S40`–`S47`)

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

- [ ] **S47 — بنچمارک کارایی، بازبینی R8 و انتشار نسخه `v2.0.0`**
  - **پیش‌نیاز:** `S40`–`S46`.
  - **کار:** بنچمارک ۲۰٬۰۰۰ فایل (باز شدن از کش `< ۱ث`، ارسال گروهی روان، ارزیابی پیش‌فرض Quick Scan خودکار `S28`)، بازبینی `proguard-rules.pro` روی APK ریلیز، `CHANGELOG.md`، انتشار **`v2.0.0`**.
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

- **الف‑۰ (نسخهٔ بعدیِ تعیین‌شده در `S31a`):** اجرای `SortView_integrity_samples.zip` و نمونهٔ واقعی ویدیوی کوچک/غیرقابل‌پخشِ گزارش‌شده در Quick و Deep؛ بررسی هر دو تب، تمایز definite/suspect و اینکه ویدیوی تاریک/بی‌صدا به‌تنهایی قطعی یا خودکار انتخاب نشود. همچنین MP4 با تریلر، WAV pipe، SVG، PDF پیشونددار، ZIP رمزدار/bzip2/LZMA، مکث `ON_STOP` و ادامهٔ `ON_START`، انتقال و Undo.
- **الف‑۱ (`v1.7.0` — پس از `S18`):** بستن کامل و باز کردن ← ادامه روی همان فایل؛ «مرور شد» + تغییر فایل (ابطال اثرانگشت) + Undo؛ «از اول تا اینجا» روی ۴۰ فایل + یک Undo؛ لنگر معکوس؛ انتقال به SD با فضای ناکافی ← خطای شفاف؛ قطع ناگهانی برنامه حین انتقال و پس از انتقال ← بازیابی و کارکرد Undo ماندگار؛ سوایپ فوری ویدیو با `FeedPlayerPool` و انتقال ویدیوی در حال پخش بدون قفل فایل؛ عملکرد `TransferService.onTimeout` روی اندروید ۱۵.
- **الف‑۲ (`v1.8.0` — پس از `S31b`) — تکمیل مجموعه نمونه و پس‌زمینه:** مجموعه نمونه اجباری (Motion Photo، PNG با `.jpg`، HTML با `.jpg`، MP4 بریده در ۷۰٪، MP4 با `moov` انتها و Fragmented، ۰ بایت رسانه‌ای + `.nomedia`، PDF رمزدار، HEIC، ZIP/DOCX سالم و بریده، فایل در حال دانلود) + فعال کردن Quick Scan خودکار (بدون کند کردن فید) + کارت خطای فید + مکث خودکار روی باتری کم/گرما.
- **الف‑۳ (`v1.9.0` — پس از `S39`):** هر ۷ مرتب‌سازی؛ ثبات `RANDOM` بعد از بستن/باز کردن؛ مرتب‌سازی حجم بدون فریز؛ زیرپوشه تاریخ + ویرایش/حذف دسته (بدون کلید یتیم) + Undo با پوشه از‌قبل‌موجود خالی (بماند) و ساخته‌شده (پاک شود)؛ فیلترهای حجم/رزولوشن/مدت/تاریخ.
- **الف‑۴ (دودآزمون APK ریلیز R8 — پس از `S47`):** پخش ویدیو/صوت، GIF متحرک، تامبنیل ZIP/7z/PDF، تغییر زبان و ۶ تم، آواتارها، سرویس انتقال با اعلان، فونت ۱٫۳× و TalkBack، گزارش «درباره».
