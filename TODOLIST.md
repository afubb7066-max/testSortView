# TODOLIST — نقشهٔ اجرایی SortView Android

> **محدوده و منبع حقیقت:** این فهرست برای مخزن توسعه/آزمون اندروید `afubb7066-max/testSortView` است. نسخه‌گذاری و انتشار این پورت از برنامهٔ دسکتاپ جداست؛ مخزن دسکتاپ `mohammadjafari-dev/SortView`، برنامهٔ Windows/Python با تگ `v1.10.3` است و نسخهٔ اندروید را تعیین نمی‌کند. Android را با `v1.10.4` روی مخزن دسکتاپ منتشر نکنید. PRها و تگ‌های مخزن دیگر نیز محدودیت نسخه‌گذاری این مخزن نیستند.
>
> **وضعیت نسخه:** tagهای `v1.7.0` و `v1.7.1` هر دو به commit `3719ada` با `versionName 1.6.5` / `versionCode 24` اشاره می‌کنند؛ runهای `48166927835` و `48176245409` پیش از build شکست خوردند و Releaseها APK asset ندارند. هیچ‌کدام جابه‌جا یا دوباره استفاده نمی‌شوند. آخرین Release پایدار امضاشده `v1.7.8` / `versionCode 32` است؛ پیش‌انتشار آزمایشی امضاشدهٔ `v1.7.9` / `versionCode 33` موجود است؛ metadata سورس جاری `versionName 1.7.10` / `versionCode 34` است و تگ آزمون `v1.7.10` پس از موفقیت CI ساخته می‌شود. پذیرش گوشی و گیت Android 15 باز است. snapshot عمومی آینده طبق برنامهٔ کاربر `v1.0.0` خواهد بود؛ مقصد Android جداگانه انتخاب می‌شود. جزئیات: [`docs/VERSIONING.md`](docs/VERSIONING.md).
>
> **قرارداد داده:** جدایی خط نسخه‌گذاری به‌معنی تغییر خودکار قراردادهای داده نیست. قراردادهای فعلیِ وارد/صادر و تنظیمات در [`ROADMAP.md`](ROADMAP.md) §4 آمده‌اند؛ آن‌ها را با tagهای دسکتاپ اشتباه نگیرید.
>
> **وضعیت معماری:** هفت ماژول Gradle، کنترلرهای JVM، آداپتورهای اندرویدی در `:app`، گارد حجم فایل و گارد مرز ماژول‌ها در شاخهٔ جاری وجود دارند. مرجع ساختار [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) است.
>
> **ممیزی جاری سورس/CI:** [`docs/audits/CURRENT-CODE-AUDIT-FA.md`](docs/audits/CURRENT-CODE-AUDIT-FA.md) snapshot مبنای S12 در commit `fc1b944e9bc74cfef79092d03472238455441cd7` و CI موفق (run `47797479860`) است؛ شمارها/وضعیت این snapshot پیش از تغییرات S12b ثبت شده‌اند و هنوز بازبینی نهایی S12b نشده‌اند.

## 🔺 وضعیت جاری و backlog

- [x] **S48 — پیاده‌سازی و پوشش JVM:** پروب ویدیوی Quick/Deep سیاست صریح دارد؛ codec پشتیبانی‌نشده/ناموجود نتیجهٔ سالم قطعی نمی‌دهد؛ موارد نامطمئن `SUSPECT` می‌مانند؛ انتخاب خودکار فقط رسانهٔ `DEFINITELY_CORRUPT` را برمی‌گزیند. `PROBE_VERSION = 8` نتیجه‌های کش قدیمی را رد می‌کند و تست‌های رگرسیون در CI ادغام‌شده سبز بوده‌اند.
- [ ] **`[DEVICE]` — پذیرش S48:** نمونهٔ ویدیوی گزارش‌شده یا گوشی واقعی هنوز بررسی نشده است. تا آزمون کاربر، بهبود دقت میدانی اعلام نشود؛ فریم سیاه یا بی‌صدایی به‌تنهایی `DEFINITELY_CORRUPT` نیست.
- [x] **انتشار S48:** APK امضاشده با tag `v1.7.2` و `versionCode 26` در Release run `48187649790` منتشر شد؛ آزمون دستگاهی مستقل همچنان باز است و از CI نتیجه‌گیری نمی‌شود.
- [ ] **Backlog — اسکن پوشهٔ بزرگ:** تازگی/اعتبارسنجی مطمئن ScanCache و جلوگیری از اسکن‌های بی‌دلیل در پوشه‌های بزرگ؛ بازیابی موقعیت Pager per-folder در S08 پیاده‌سازی شده است.
- [ ] **Backlog — «بازکردن با»:** فهرست‌کردن برنامه‌های سازگار نصب‌شده و اجازهٔ انتخاب مقصد بازکردن.
- [ ] **Backlog — مقصد ساخت دسته:** ممیزی مسیرهای ساخت سریع دسته و درخواست مقصد از کاربر هرجا که مسیر فعلی پیش‌فرضِ ناخواسته می‌سازد.
- [ ] **Backlog — ایمنی/دوام عملیات فایل:** S11/S12/S12b ژورنال را به `TransferEngine` وصل کرده‌اند؛ S12b ثبت `PREPARED` را batch، پیشرفت عادی را in-memory و checkpointهای پیش از حذف مبدأ/`COMMITTED` را durable کرده است. بازیابی پس از crash و اعتبارسنجی پیش از Undo در S13 پیاده‌سازی و در CI اعتبارسنجی شده‌اند؛ checkbox آن فقط به‌دلیل گیت دستگاهی Android 15 در S12b باز است و `UndoCoordinator` همچنان stack درون‌حافظه‌ای است. `TransferService` اکنون callback `onTimeout` برای Android 15 دارد، اما چرخهٔ واقعی باید روی دستگاه بررسی شود. بنچمارک ۲٬۰۰۰ فایل و رگرسیون ۵۰۰ فایل اضافه شده؛ بااین‌حال پیش‌بررسی فضای آزاد، back-pressure صف و سقف‌گذاری batchهای بزرگ‌تر از این سنجه هنوز لازم‌اند و `completedBacklog` فقط ۱۰۲۴ نتیجهٔ بدون collector را نگه می‌دارد. حلقهٔ enqueue همچنان برای هر منبع `Paths.samePath` را همگام محاسبه می‌کند.
- [ ] **Backlog — crash/collision حین انتقال:** copy هنوز مستقیم به نام نهایی می‌نویسد. S13 markerهای file-keyدار برای copy/rename/Undo و reconciliation در bootstrap را پیاده‌سازی کرده؛ partial فقط وقتی source و مالکیت marker قابل‌تأیید باشد پاک می‌شود و ابهام‌ها حفظ می‌شوند. کامپایل/JVM مستقل و CI روی `cf7bc3e` سبز است؛ S13 بااین‌حال تا بسته‌شدن گیت دستگاهی S12b باز می‌ماند. مسیر hardlink/rename/Undo در برابر writer بیرونی قفل بین‌پردازه‌ای ندارد؛ برابری طول/mtime، برابری محتوا یا source mutation هم‌زمان را ثابت نمی‌کند. failure-injection برای process kill، collision و race و اعتبارسنجی کامل باقی است.
- [ ] **Backlog — حریم خصوصی backup:** `crash_log.txt` و `integrity_ignore.json` حاوی مسیرهای محلی‌اند و در قواعد cloud/device backup یا `EXPECTED_EXCLUDES` نیامده‌اند. تصمیم بگیرید کدام داده محلی بماند؛ در صورت حذف، XMLها و guard را هماهنگ کنید. `config.json` و `android_prefs.json` هم مسیر پوشه دارند و فعلاً در backup می‌مانند.
- [ ] **Backlog — دوام prefs/config:** `AndroidPrefs` read/merge/write جدا از هم است و Feed/Picker jobهای هم‌زمان می‌سازند؛ `AppConfigStore` نیز temp ثابت و writeهای هم‌زمان دارد و fallback rename ابتدا نسخهٔ سالم را حذف می‌کند. خطاها بلعیده می‌شوند، recovery/corruption policy ناسازگار است و آزمون real-store برای interleaving، failed replacement و IO نداریم.
- [ ] **Backlog — I/O روی UI:** بررسی `File.isFile/isDirectory`، canonical path، `canWrite` و کشف volume از `openPreview`، Feed send، انتخاب source/category، destination validation و SAF tree-URI folder resolver به main thread می‌رسند؛ import مجموعهٔ دسته از SAF جداگانه به IO منتقل شده است. `UndoController.doEnqueue` نیز برای هر فایل `Paths.samePath` را در حلقهٔ batch انجام می‌دهد. مسیرهای stat باقی‌مانده را به IO منتقل و با StrictMode/SD/FUSE و selection بزرگ بررسی کنید.
- [ ] **Backlog — scan/cache:** recursive walker نام‌های عام `Android/` و `cache/` را حذف می‌کند، symlink guard ندارد؛ resume فقط fingerprint نام‌های ریشه را می‌سنجد و ScanCache پوشه‌های خالی/filtered و type swap را نمی‌بیند. کلیدهای path+size+mtime بازنویسی هم‌اندازه با timestamp مشابه را تشخیص نمی‌دهند. سیاست، invalidation/freshness و benchmark ۲۰هزار فایل نیاز به تصمیم/تست دارند.
- [ ] **Backlog — SAF و provider:** TreeUriResolver پس از canonicalization root confinement ندارد و IDهای `..` را رد نمی‌کند؛ READ/WRITE persistent grantها آزاد نمی‌شوند، هرچند مسیر بعدی با File است. All-files permission همچنان gate است و SAF fallback واقعی برای Play نیست. `FileProvider` root/external path باز دارد؛ هر share تازه باید محدود و بازبینی شود.
- [x] **Backlog — import مجموعهٔ دسته با سقف:** import از SAF با خواندن bounded و parse/اعتبارسنجی روی IO پیاده‌سازی شد؛ سقف‌ها ۱ MiB و ۱۰٬۰۰۰ ورودی خام `categories` (پیش از normalization) هستند و عبور از هر سقف خطا می‌دهد. تست JVM حد دقیق/بیش‌ازحد byte و entry، تست controller برای dispatcher IO و حفظ تغییر دسته‌ها حین خواندن، و تست adapter در Robolectric با `ContentResolver` ثبت‌شده اضافه شدند؛ CI مربوط به PR #40 (run `47697758741`) سبز است. **محدودیت باقی‌مانده:** این تست Robolectric یک DocumentsProvider واقعی یا گوشی/emulator نیست؛ بررسی system picker/provider واقعی در backlog آزمون Android باقی می‌ماند. سقف فعلاً فقط برای import است؛ save/export متناظر محدود نشده و خروجی‌های بسیار بزرگ ممکن است دوباره وارد نشوند. هیچ OOM/ANR واقعی مشاهده یا ادعا نشده.
- [ ] **Backlog — تست انتقال و Android:** S12b افزوده‌های JVM برای ۵۰۰ انتقال واقعی، بنچمارک journal دور ۲٬۰۰۰ فایل با بودجهٔ `<5s`/`<20,000,000 bytes`، خطای checkpoint `VERIFIED` پیش از حذف مبدأ و cancellation حین dispatch دارد؛ تست ۳۰۰ موردی قبلی نیز حفظ شده است. شاخهٔ cross-volume copy `/dev/shm` همچنان در صورت وجود filesystem جدا اجرا می‌شود. failure injection برای read/write واقعی، disk full، cancel حین کپی، source mutation، process kill/crash، collision بیرونی و fallback کپی Undo هنوز لازم است. callback `TransferService.onTimeout` منطق JVM دارد، اما Android 15 واقعی، permission/SAF، پخش/PDF/preview و SD همچنان integration یا checklist دستگاهی می‌خواهند.
- [ ] **Backlog — تست و کیفیت CI:** عملکرد/بازیابی اسکن و آزمون گوشی؛ اجرای Android Lint در مسیرهای CI عادی، guard حجم در Release workflow و سیاست dependency review. Actionهای build/release به نسخه‌های Node 24 ارتقا یافته‌اند؛ این کار آزمون دستگاهی را جایگزین نمی‌کند. ۹ آزمون Compose/Robolectric (۷ UI + ۲ SAF adapter) آزمون دستگاهی نیستند و coverage percentage ادعا نشده است.
- [ ] **Backlog — انتشار Play:** `MANAGE_EXTERNAL_STORAGE` اکنون gate اصلی است؛ پیش از انتشار Google Play باید امکان و دامنهٔ دسترسی را با SAF مبتنی بر ContentResolver بازطراحی/ارزیابی کرد. `TreeUriResolver` فعلی fallback دسترسی نیست و مقصد عمومی هنوز تعیین نشده است.
- [x] **تصحیح گزارش شمار تست:** گزارش مستقلِ قدیمی به‌صورت دیداری بازبینی شد؛ جدول و پیوست آن ۲۹۳ مورد را نشان می‌دهند. این عدد مربوط به snapshot همان ممیزی است، نه شمار فعلی.

### بدهی‌های انتشار/نسخه‌گذاری

- [x] **`S00` — گارد tag/نسخه و مسیر unsigned/signed:** گارد تطبیق tag با `versionName` و الزام امضای tag، به‌همراه مسیر APK آزمایشی unsigned با ورودی `unsigned_artifact`، در workflow اجرایی و آینهٔ مستند پیاده‌سازی و با CI تأیید شد. اجرای دستی روی شاخه GitHub Release نمی‌سازد.
- [x] **`S31a` — انتشار S48:** Release امضاشدهٔ `v1.7.2`/`versionCode 26` و خلاصهٔ `CHANGELOG.md` تکمیل شد (run `48187649790`). پذیرش `[DEVICE]` همچنان باز است؛ انتشار به معنی تأیید گوشی نیست.
- **انتشار عمومی آینده:** snapshot تمیز Android با نام برنامه‌ریزی‌شدهٔ `v1.0.0` را خود کاربر پس از آماده‌شدن منتشر می‌کند؛ مقصد دقیق هنوز جداگانه انتخاب می‌شود و مخزن دسکتاپ دست‌نخورده می‌ماند.

---

## ۰) مشخصات فنی واقعی مخزن (بازبینی‌شده از سورس شاخهٔ جاری)

- **مبنای نسخه:** آخرین Release پایدار امضاشده `v1.7.8` / `versionCode 32` است؛ پیش‌انتشار آزمایشی امضاشدهٔ `v1.7.9` / `versionCode 33` موجود است؛ metadata سورس جاری `versionName = "1.7.10"` و `versionCode = 34` است و تگ آزمون `v1.7.10` پس از موفقیت CI ساخته می‌شود. tagهای نامنطبق `v1.7.0` و `v1.7.1` به commit `3719ada` با metadata `1.6.5/24` و بدون APK asset اشاره دارند؛ هر دو دست‌نخورده می‌مانند. tagهای تاریخی `v1.6.2`–`v1.6.4` نیز دست‌نخورده می‌مانند.
- **زنجیره ابزار:** AGP `8.7.3` | Kotlin `2.0.21` | Gradle `8.10.2` | JDK `17`.
- **SDK:** `minSdk = 26` | `targetSdk = 35` | `compileSdk = 35`.
- **دسترسی به فایل‌ها:** دسترسی مستقیم `java.io.File` با `MANAGE_EXTERNAL_STORAGE` و پشتیبان SAF از طریق `TreeUriResolver.kt`؛ Android adapters، `StorageVolumes.kt` و URI resolution در `:app` باقی می‌مانند.
- **ماژول‌ها:** هفت ماژول (`:app`, `:core:model`, `:core:probe`, `:core:scan`, `:core:transfer`, `:core:controller`, `:data:store`). `SortViewModel.kt` یک facade اندرویدی ۲۹۶ خطی است؛ کنترلرها و پورت‌های پلتفرم‌خنثی در `:core:controller` هستند، و آداپتورهای Bitmap/SAF در `:app`.
- **نگهبان اندازه و آزمون‌ها (snapshot ممیزی کد `fc1b944`):** ۱۲۳ فایل Kotlin اصلی در هفت ماژول runtime، به‌علاوهٔ ۱ فایل در `buildSrc`؛ ۵۵ فایل Kotlin زیر `src/test` (۵۳ فایل دارای annotation آزمون و ۲ فایل helper) و ۳۶۱ annotation از نوع `@Test`. همهٔ فایل‌های Kotlin حداکثر ۴۰۰ خط‌اند و `config/file-size-baseline.txt` استثناء ندارد. ۹ آزمون Robolectric/Compose در `src/test` هستند: ۷ آزمون Compose UI و ۲ آزمون adapter با `ShadowContentResolver`. پوشهٔ `androidTest` نداریم؛ این آزمون‌ها روی JVM اجرا می‌شوند، نه دستگاه واقعی. CI گارد حجم، قواعد backup، build دیباگ و JVM unit tests را اجرا می‌کند؛ `scripts/check-module-boundaries.sh` گارد مرز ماژول‌ها را برای اجرای محلی فراهم می‌کند. CI فعلاً Android Lint یا گزارش coverage اجرا نمی‌کند؛ جزئیات و تفکیک تست‌ها در [ممیزی جاری](docs/audits/CURRENT-CODE-AUDIT-FA.md) آمده‌اند.
---

## ۰.۵) خلاصهٔ وضعیت جاری

- **تکمیل‌شده در سورس:** `S00`، `S01`، `S02`، `S03`، `S03b`، `S04`، `S05`، `S06`، `S07`، `S08`، `S09`، `S10`، `S11`، `S12`، `S19`–`S28`، `S29a`، `S29b`، `S30`، `S32`، `S33`، `S34`، `S35`، `S36` و پیاده‌سازی S48. `S28` و `S30` در PR #66 تأیید شدند؛ `S32` در PR #67 با run [48678404153](https://github.com/afubb7066-max/testSortView/actions/runs/48678404153)، اتصال S33 با run [48683187856](https://github.com/afubb7066-max/testSortView/actions/runs/48683187856)؛ S34 در PR #68 با run [48686371144](https://github.com/afubb7066-max/testSortView/actions/runs/48686371144)، S35 در PR #69 با run [48687772571](https://github.com/afubb7066-max/testSortView/actions/runs/48687772571)، و S36 در PR #71 با run [48694703645](https://github.com/afubb7066-max/testSortView/actions/runs/48694703645) در build، JVM tests و آپلود APK سبز شدند. PR #67 با merge commit `af251391` و PR #68 با merge commit `ef2d82b` ادغام شدند؛ CI مربوط به PRهای #69 و #71 سبز است؛ گیت دستگاهی و انتشار `S31b` نیز همچنان باز است. مرتب‌سازی فید و گرید به session/ScanController وصل شده و هر دو مسیر anchor فایل جاری را هنگام بازمرتب‌سازی حفظ می‌کنند. پیاده‌سازی `S12b` در سورس هست، اما گیت Android 15 باز است؛ پیاده‌سازی S13 و اعتبارسنجی مستقل/CI آن سبز است، ولی checkbox S13 تا بسته‌شدن همان گیت دستگاهی باز می‌ماند. جزئیات هر مورد در بخش‌های زیر آمده‌اند.
- **S04–S05:** شیت ارسال در `ui/feed/FeedSendSheet.kt` و دیالوگ‌های تنظیمات/راهنما در `ui/feed/FeedDialogs.kt` جدا شده‌اند؛ آزمون Compose موجود شیت را با ۳۰ دسته می‌پیماید. فایل `FeedSettingsDialog.kt` مستقلِ طرح اولیه ساخته نشده؛ وضعیت واقعی در [ممیزی جاری](docs/audits/CURRENT-CODE-AUDIT-FA.md) ثبت شده است.
- **S48:** تست‌های JVM و CI سبز بوده‌اند؛ دستگاه/نمونهٔ واقعی هنوز بررسی نشده و هیچ بهبود دقت میدانی ادعا نمی‌شود. Release امضاشدهٔ `v1.7.2` منتشر شده، اما گیت `[DEVICE]` همچنان باز است.
- **نسخه/انتشار:** Release امضاشدهٔ `v1.7.8` / `versionCode 32` پس از PR #64 منتشر شد. تگ مطابق metadata یعنی `v1.7.9` / `versionCode 33` در همین مخزنِ آزمایشی به‌صورت پیش‌انتشار برای تست گوشی ساخته شد: [صفحهٔ Release](https://github.com/afubb7066-max/testSortView/releases/tag/v1.7.9)، APK امضاشدهٔ `SortView-v1.7.9-release.apk` و CI run [48828353935](https://github.com/afubb7066-max/testSortView/actions/runs/48828353935) سبز هستند. پذیرش دستگاهی فاز ۱ همچنان باز است؛ این پیش‌انتشار تستی، انتشار نهایی مخزن اصلی یا S39 (`v1.9.0`) نیست. metadata سورس بعدی `1.7.10` / `versionCode 34` است؛ تگ آزمون آن پس از موفقیت CI ساخته می‌شود. tagهای نامنطبق `v1.7.0` و `v1.7.1` هر دو روی commit `3719ada` با metadata `1.6.5/24` هستند و بدون APK asset باقی می‌مانند؛ حفظ شوند و تکرار نشوند.
- **پشتیبان‌گیری:** پس از کشف و حذف domain نامعتبر `cache`، گارد `scripts/check-backup-rules.py` اضافه شد؛ `cacheDir` طبق پیش‌فرض Android بیرون از backup است و `filesDir/cache/` صریحاً حذف می‌شود. Debug run `47579624143` و unsigned Release/R8 run `47579624123` برای نسخهٔ اصلاح‌شده سبز شدند؛ Release عمومی `v1.7.2` بعدتر با run `48187649790` ساخته شد. پذیرش دستگاهی جداگانه باز است.
- **معماری:** هفت ماژول و گاردهای حجم/مرز در مخزن هستند؛ CI فعلی باید برای هر تغییر تازه سبز بماند. ارجاع‌های تاریخی به شناسهٔ بازبینی یا PR، گیت انتشار اندروید نیستند.
- **موارد باز در نقشهٔ محصول:** گیت‌های `[DEVICE]`، به‌ویژه Android 15، و معیار گوشی واقعی فاز ۱ در `ROADMAP.md` هنوز اجرا نشده‌اند. انتشار S18 با `v1.7.2` تکمیل شد؛ اصلاح تکمیلی مقصد دسته در سورس `1.7.3/27` است. پیاده‌سازی‌های `S04`–`S17b` کامل‌اند. `S28` و `S30` پس از merge شدن PR #66 و CI سبز (run [48673609005](https://github.com/afubb7066-max/testSortView/actions/runs/48673609005)) تکمیل شدند؛ `S31b` هنوز به آزمون دستگاهی پیوست الف‑۲ و انتشار `v1.8.0` نیاز دارد. موارد بعدی: فاز ۳ (`S37`–`S39`) و فاز ۴ (`S40`–`S47`). `S41` و `S42` بخشی در کد پیاده شده‌اند اما معیارهای باقی‌مانده‌شان هنوز باز است؛ شرح دقیق در [ممیزی جاری](docs/audits/CURRENT-CODE-AUDIT-FA.md) آمده است.

---

## ۱) قواعد توسعه و اعتبارسنجی

1. توسعه را در همین مخزن/شاخهٔ اندروید ادامه بده؛ برای هر تغییر کدی، خودکار PR بساز، CI را بررسی کن و در صورت سبز و قابل‌ادغام بودن merge کن، مگر کاربر خلافش را بخواهد. تغییرهای مرتبط را می‌توان در یک PR منسجم جمع کرد.
2. پیش از تغییر، سورس و قرارداد ماژول را بخوان؛ هر مسئولیت را در ماژول مناسب نگه دار و از رشد فایل‌های بزرگ UI جلوگیری کن.
3. پس از تغییر، اجرا کن: `bash scripts/check-file-sizes.sh`, `bash scripts/check-module-boundaries.sh`, `git diff --check` و در CI، `testDebugUnitTest` + `assembleDebug`.
4. checkboxهای کد/تست را فقط پس از موفقیت اعتبارسنجی علامت بزن. موارد `[DEVICE]` کاربرند؛ آن‌ها را انجام‌شده اعلام نکن تا کاربر واقعاً آزمون کند.
5. tag یا GitHub Release را فقط با درخواست صریح کاربر و پس از تطبیق metadata/CI بساز؛ هرگز چیزی به مخزن دسکتاپ منتشر نکن. برنامهٔ snapshot عمومی Android با نام `v1.0.0` و مقصد جداگانه، مستقل از Releaseهای این مخزن توسعه/آزمون باقی می‌ماند.
6. اگر تغییر نیازمند تصمیم محصولیِ مهم یا مقصد نامشخص است، آن بخش را مستند و از انتشار/تغییر تاریخچه خودداری کن؛ کار توسعهٔ نامرتبط را متوقف نکن.

---

## ۲) خط قرمزهای معماری و ایمنی

- **[R1] سقف حجم فایل:** فایل `.kt` جدید حداکثر **۴۰۰ خط** (ترجیحاً ۲۰۰–۳۵۰ خط). `SortViewModel.kt` فقط Facade نازک است.
- **[R2] عدم رشد فایل‌های بزرگ UI (اندازهٔ جاری در snapshot ممیزی):** `FeedScreen.kt` (۳۹۸)، `StoragePickerScreen.kt` (۳۲۷)، `SortScreen.kt` (۲۹۴)، `PreviewDialog.kt` (۱۲۳) **نباید بزرگ‌تر شوند**. پیش از افزودن قابلیت جدید به هر صفحه بزرگ، مسئولیت مرتبط از آن استخراج شود؛ اثرهای Pager در `ui/feed/FeedPagerEffects.kt` جدا شده‌اند تا صفحه زیر سقف بماند.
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

- [x] **S00 — گارد Release tag/metadata و signed/unsigned**
  - **فایل‌ها:** `.github/workflows/release-apk.yml`, `docs/release-apk.yml`, `android/app/build.gradle.kts`.
  - **کار و تأیید:** tag باید دقیقاً برابر `v<versionName>` باشد و tag انتشار هر چهار Secret امضا را لازم دارد؛ `workflow_dispatch` روی شاخه با `unsigned_artifact=true` APK unsigned می‌سازد و GitHub Release منتشر نمی‌کند؛ Gradle keystore خالی را مانند مقدار unset می‌شناسد. preflight با `bash -n` و سناریوهای unsigned/signed/tag آزموده شد؛ run `47568983390` تست JVM، ساخت APK، raster check و آپلود artifact را گذراند و امضا و انتشار Release را skip کرد. CI ساخت Debug برای commit نهایی `34430d3` نیز در run `47569025154` سبز شد. هیچ tag یا Release تازه‌ای ساخته نشد.

- [x] **S01 — نگهبان حجم فایل در CI (`P0.2`)**
  - **فایل‌ها:** `scripts/check-file-sizes.sh`، `config/file-size-baseline.txt`، `.github/workflows/build-apk.yml`.
  - **انجام شد:** اسکریپت نگهبان ۴۰۰ خطی در CI است؛ پس از تقسیم فایل‌های بزرگ، baseline اکنون بدون هیچ ورودی استثناء باقی مانده است.

- [x] **S02 — ذخیره‌ساز اتمی (`P0.3`)**
  - **فایل‌ها:** `data/store/AtomicJsonStore.kt`، `AtomicJsonStoreTest.kt`.
  - **انجام شد (مرج در `main`):** پایه ذخیره‌ساز اتمی JSON (`schemaVersion`، `tmp+fsync+rename`، قفل `ReentrantLock` و بازیابی `*.corrupt`) همراه با ۱۰ تست واحد JVM پیاده‌سازی و با CI سبز در `main` مرج شد.

- [x] **S03 — قوانین Android Auto Backup**
  - **پیش‌نیاز/سیاست انتشار:** `S02` برقرار است؛ گارد پیش از پذیرش دستگاهی پیاده شد. tag یا Release همچنان به `[DEVICE]` و تصمیم کاربر وابسته است.
  - **فایل‌ها:** `AndroidManifest.xml`، `res/xml/data_extraction_rules.xml` (API 31+)، `res/xml/backup_rules.xml` (API ≤30)، `scripts/check-backup-rules.py`.
  - **انجام شد:** `sessions/`، `reviewed/`، `undo_journal.json` و `filesDir/cache/` در قواعد پشتیبان حذف‌اند؛ Android `cacheDir` را به‌طور پیش‌فرض حذف می‌کند. تنظیمات، مجموعه‌دسته‌ها و آواتارها باقی می‌مانند؛ API 31+ هر دو مسیر cloud backup و device transfer را پوشش می‌دهد.
  - **اعتبارسنجی:** Release lint یک بار domain نامعتبر `cache` را پیدا کرد؛ پس از اصلاح، گارد policy در run `47579624143` پاس شد و unsigned Release/R8 در run `47579624123` build، raster verification و artifact را با موفقیت گذراند. `Verify signature` و انتشار GitHub Release عمداً skip شدند. آزمون دستگاهی، tag یا Release عمومی انجام نشده است.

- [x] **S03b — زیرساخت تست UI با Compose / Robolectric + سه تست رگرسیون واقعی**
  - **پیش‌نیاز:** `S01`.
  - **فایل‌ها:** `android/app/build.gradle.kts` (وابستگی‌های `ui-test-junit4` و `robolectric`) و `android/app/src/test/.../ui/ComposeUiRegressionTest.kt`.
  - **انجام شد:** تست JVM روی سطح مرورگر واقعیِ استفاده‌شده در `StoragePickerScreen` همهٔ ۳۰ ردیف را با پیمایش بررسی می‌کند؛ هر چهار دکمهٔ ریل از نظر هدف `48dp × 48dp`، Role و توضیح دسترس‌پذیری بررسی می‌شوند؛ و هر ۳۰ دستهٔ `FeedSendSheet` باید قابل پیمایش و نمایش باشند. CI برای خطاهای کامپایل Kotlin نیز annotationهای تشخیصی منتشر می‌کند.
  - **اعتبارسنجی:** Debug APK و `testDebugUnitTest` در CI run `47582578424` موفق شدند؛ این‌ها آزمون‌های JVM/Robolectric هستند، نه آزمون گوشی. پذیرش دستگاهی همچنان جداگانه باز است.

---

### زیرسیستم تشخیص فایل خراب و انتشارهای تاریخی `v1.6.2`–`v1.6.4` (`S19`–`S31b`)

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
  - **وضعیت:** کامل و در CI پوشش داده شده ✅ — `PROBE_VERSION = 8` است و تست، رد کردن نتیجه‌های نسخهٔ ۷ و قدیمی‌تر را پوشش می‌دهد. کلید شامل `SHA-256(volumeId|canonicalPath|size|mtime|probeVersion|depth)` است و تغییر فایل پیش از ذخیره کنترل می‌شود.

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
  - **وضعیت:** پروب‌های Android (`BitmapFactory`/`ImageDecoder`/`MediaExtractor`/`MediaMetadataRetriever`/`PdfRenderer`) و سیاست Deep ویدیوی S48 در JVM/CI سبز هستند. تأیید `[DEVICE]` و نمونهٔ گزارش‌شده همچنان باز است.

- [x] **S26 — هماهنگ‌کننده یکپارچه (`FileProbe`)**
  - **فایل‌ها:** `media/probe/FileProbe.kt`، تست در `WalkersAndSnifferTest.kt`، `FileProbeAndScannerTest.kt` و `ZipAndRegressionProbeTest.kt`.
  - **وضعیت:** کامل و سبز ✅ — اتصال `Sniffer` + Walkerها + پروب‌های اندرویدی + `ProbeCache` + بررسی مجدد `size/mtime` پیش از ذخیره کش.

- [x] **S27 — لیست نادیده و هسته اسکنر (`IntegrityIgnoreStore` + `IntegrityScanner`)**
  - **فایل‌ها:** `data/integrity/IntegrityIgnoreStore.kt`، `media/probe/IntegrityScanner.kt`، تست در `FileProbeAndScannerTest.kt`.
  - **وضعیت:** کامل و سبز ✅ — `IntegrityIgnoreStore` روی `AtomicJsonStore` (`canonicalPath|size|mtime`)؛ `IntegrityScanner` با `Semaphore(2)`، پیشرفت زنده، Pause/Resume، لغو فوری، و تعویق فایل‌های در حال دانلود (`.part/.crdownload/.tmp/.download/.partial` یا تغییر `< ۲ دقیقه`).

- [x] **S29a — رابط نتایج و انتقال پایه فایل‌های خراب (`CorruptFilesScreen` + `CorruptMoveSheet`)**
  - **فایل‌ها:** `ui/integrity/CorruptFilesScreen.kt`، `ui/integrity/CorruptFilesComponents.kt`، `ui/integrity/CorruptMoveSheet.kt`، `ui/integrity/IntegrityStrings.kt`، `ui/HomeSetupScreen.kt`، `MainActivity.kt`، `ui/SortViewModel.kt`، `strings.xml` (`en`/`fa`).
  - **وضعیت:** پیاده‌سازی و CI سبز ✅ — اسکن سریع/عمیق، نوار پیشرفت، Pause/Cancel، دو تب «قطعاً خراب» و «مشکوک»، پیش‌انتخاب خودکار فقط برای تصویر/ویدیوی `DEFINITELY_CORRUPT`، فیلتر نوع، دلیل دقیق، دکمه «سالم است» روی `Dispatchers.IO`، شیت انتقال با آواتارهای دایره‌ای + ساخت سریع دسته + دیالوگ تأیید + Snackbar با Undo، و مکث خودکار در `ON_STOP`.

- [x] **S29b — ادامه خودکار اسکن در `ON_START` داخل `CorruptFilesScreen.kt`**
  - **پیش‌نیاز:** `S29a`.
  - **فایل‌ها:** `ui/integrity/CorruptFilesScreen.kt`.
  - **وضعیت:** کامل و سبز ✅ — با فلگ `pausedByLifecycle`، اگر `ON_STOP` اسکن فعال را مکث کرده باشد در `ON_START` به‌طور خودکار `scanner.resume()` فراخوانی می‌شود (بدون لغو مکث دستی کاربر).

- [x] **S31a — انتشار S48 (`v1.7.2`)**
  - **وضعیت:** Release امضاشده با `versionCode 26` در run `48187649790` ساخته شد؛ تگ‌های تاریخی `v1.6.2`–`v1.6.4` و نامنطبق `v1.7.0`/`v1.7.1` دست‌نخورده ماندند.
  - **پیگیری `[DEVICE]`:** اجرای نمونهٔ واقعی در Quick و Deep؛ بررسی هر دو تب، عدم انتخاب خودکار موارد مشکوک، انتقال و Undo روی گوشی واقعی همچنان انجام نشده و Release جای آن را نمی‌گیرد.
  - **اصلاح تکمیلی مقصد دسته:** در metadata سورس `1.7.3` / `versionCode 27` ثبت شده است؛ مسیر FUSE/All files access در PR پیگیری پوشش داده می‌شود.

---

### فاز ۱ — Release `v1.7.2` (پس از tag نامنطبق `v1.7.1`): ماژولارسازی پیش‌نیاز + نشست + مرورشده + Undo مقاوم در برابر Crash + انتخاب بازه‌ای + `FeedPlayerPool` (`S04`–`S18`)

- [x] **S04 — ماژولارسازی `FeedScreen.kt` (گام ۱): استخراج شیت ارسال**
  - **پیش‌نیاز:** `S01`.
  - **فایل‌ها:** `ui/feed/FeedSendSheet.kt`، `ui/FeedScreen.kt`.
  - **انجام شد:** شیت ارسال دسته‌ها (آواتارها، جست‌وجو و افزودن سریع دسته) از صفحه جدا شده است؛ baseline فایل استثناء نداشت و `FeedScreen.kt` اکنون زیر حد ۴۰۰ خط است.
  - **اعتبارسنجی:** `ComposeUiRegressionTest.feedSendSheetCanScrollToEveryCategory` پیمایش هر ۳۰ دسته را بررسی می‌کند؛ `testDebugUnitTest` و `assembleDebug` در CI مبنای ممیزی سبز شدند.

- [x] **S05 — ماژولارسازی `FeedScreen.kt` (گام ۲): استخراج تنظیمات و راهنمای سوایپ**
  - **پیش‌نیاز:** `S04`.
  - **فایل‌ها:** `ui/feed/FeedDialogs.kt`، `ui/FeedScreen.kt`.
  - **انجام شد:** `FeedSettingsDialog` و `FeedSwipeGuideDialog` به‌همراه دیالوگ اجرایی در `FeedDialogs.kt` قرار دارند؛ فایل مستقل `FeedSettingsDialog.kt` طرح اولیه ساخته نشده است.
  - **اعتبارسنجی:** build دیباگ و JVM tests در CI مبنای ممیزی موفق‌اند؛ `FeedScreen.kt` با ۳۹۸ خط زیر سقف است.

- [x] **S06 — ماژولارسازی پیش‌نیاز `SortScreen.kt`: استخراج Grid و Selection**
  - **پیش‌نیاز:** `S01` *(پیش از افزودن انتخاب بازه‌ای در گرید انجام می‌شود تا `SortScreen` رشد نکند)*.
  - **فایل‌ها:** `ui/grid/SortGridContent.kt`، `ui/grid/GridSelectionController.kt`، `ui/SortScreen.kt`.
  - **انجام شد:** گرید، pull-to-refresh، نوار انتخاب و مسیریابی ژست‌ها به `SortGridContent.kt`/`GridSelectionToolbar` منتقل شدند. گذارهای انتخاب خالص در `GridSelectionController` قرار دارند و `SortViewModel` آن‌ها را صدا می‌زند؛ رفتار tap/long-press، preview، select-all، clear و Back حفظ شد. `SortScreen.kt` از ۳۳۵ به ۲۹۴ خط رسید.
  - **تست رگرسیون:** `GridSelectionControllerTest` گذارهای انتخاب را می‌سنجد؛ `SortGridContentTest` بازکردن preview با tap عادی، callback انتخاب در حالت selection و long-press را بررسی می‌کند.
  - **اعتبارسنجی:** guardهای حجم/مرز/backup محلی سبز شدند و CI مربوط به PR #41 (run [47700380419](https://github.com/afubb7066-max/testSortView/actions/runs/47700380419)) با `assembleDebug` و `testDebugUnitTest` موفق بود. baseline خالی ماند و نیازی به استثنا/ویرایش آن نبود.

- [x] **S07 — ذخیره‌ساز نشست هر پوشه (`FolderSessionStore`)**
  - **پیش‌نیاز:** `S02`.
  - **فایل‌ها:** ماژول `:data:store`، پکیج `data.session` (`FolderSessionStore.kt`، `FolderSessionStoreTest.kt`).
  - **انجام شد:** `FolderSessionStore` در `:data:store` هر نشست را با `AtomicJsonStore` در فایل مستقل `filesDir/sessions/<sha256(volumeId|canonicalPath)>.json` می‌نویسد. کلید شامل `volumeId` و مسیر canonical است؛ هنگام بازشدن پوشه timestamp یکنواخت `lastOpened` به‌روزرسانی و با سقف ۳۰ نشست، قدیمی‌ترین نشست حذف می‌شود. فیلدهای مسیر/حافظه، موقعیت، seed مرتب‌سازی، حالت مرتب‌سازی و فیلتر ذخیره می‌شوند؛ دادهٔ `reviewed` عمداً جدا می‌ماند.
  - **تست رگرسیون:** `FolderSessionStoreTest` round-trip همهٔ فیلدها، canonicalization و جداسازی volume ID، LRU/سقف ۳۰، قرنطینهٔ JSON خراب و رد هویت خالی را بررسی می‌کند.
  - **اعتبارسنجی:** guardهای حجم/مرز/backup محلی سبز شدند و CI مربوط به PR #42 (run [47702908405](https://github.com/afubb7066-max/testSortView/actions/runs/47702908405)) با build و JVM tests موفق بود.

- [x] **S08 — اتصال ذخیره و بازیابی موقعیت فید (Resume)**
  - **پیش‌نیاز:** `S07`.
  - **فایل‌ها:** `core/controller/FeedSessionCoordinator.kt`، `ui/feed/FeedPagerEffects.kt`، `ui/FeedScreen.kt`، `SortViewModel`/wiring، `AppGraph` و تست‌های JVM.
  - **انجام شد:** هنگام bootstrap و هر انتخاب پوشه، نشست همان volume/path باز می‌شود؛ شناسهٔ volume از منطق مشترک `Paths.storageVolumeId` می‌آید. اثرهای Pager پس از آماده‌شدن نشست و فایل‌ها ابتدا `lastViewedPath` را می‌یابند و در نبود آن `lastViewedIndex` را به بازهٔ صفحه‌ها clamp می‌کنند. صفحهٔ settled با debounce برابر ۵۰۰ms ذخیره می‌شود؛ در `ON_STOP` موقعیت settled جاری ابتدا به coordinator داده و `flush()` همگام/اجباری می‌شود؛ خروج از Feed نیز flush می‌کند. `update()` فقط دو فیلد موقعیت را تغییر می‌دهد تا `lastOpened` و فرادادهٔ دیگر نشست بازنویسی نشوند. فهرست چه از ScanCache بیاید و چه از اسکن عادی، همان مسیر بازیابی را طی می‌کند.
  - **تست رگرسیون:** تست JVM پوشش debounce و آخرین موقعیت، flush پیش از بازگشت، حفظ موقعیت هنگام جابه‌جایی میان پوشه‌ها، ترجیح path و clamp ایندکس را دارد؛ `PathsTest` نیز مرز volume داخلی/SD را می‌سنجد.
  - **اعتبارسنجی:** guardهای حجم/مرز/backup محلی سبز شدند؛ CI مربوط به PR #43 (run [47704239971](https://github.com/afubb7066-max/testSortView/actions/runs/47704239971)) با build و JVM tests موفق شد. در محیط محلی Java/Gradle موجود نبود؛ آزمون واقعی گوشی همچنان خارج از پوشش CI است.

- [x] **S09 — ذخیره‌ساز مستقل «مرور شد» (`ReviewedStore`) با اثرانگشت فایل**
  - **پیش‌نیاز:** `S02`، `S07`.
  - **فایل‌ها:** `data/session/ReviewedStore.kt`، `ReviewedStoreTest.kt`.
  - **انجام شد:** store مستقل برای هر `folderKey` زیر `filesDir/reviewed/<folderKey>.tsv`؛ هر ردیف سه فیلد `{path, size, mtime}` دارد و path برای TSV به‌صورت URL-safe Base64 کد می‌شود. `LinkedHashMap` با ترتیب دسترسی O(1) lookup و LRU پایدار بر اساس ترتیب ردیف‌ها فراهم می‌کند؛ سقف پیش‌فرض ۵۰٬۰۰۰ ورودی است. تغییرها پس از debounce برابر ۵۰۰ms به‌صورت دسته‌ای و با جایگزینی اتمی نوشته می‌شوند؛ `flush()` نیز همگام است. `isReviewed` فقط برای صفحهٔ درخواستی اثرانگشت size/mtime را روی IO می‌سنجد و مورد stale را حذف می‌کند؛ `pruneMissing` فقط پس از اسکن کامل باید فراخوانی شود. API شامل `mark`, `unmark` (برای Undo)، `isReviewed`, `pruneMissing`, `clear` و `count` است.
  - **تست رگرسیون:** هشت تست JVM round-trip/Undo، مسیرهای دارای tab/newline، نوشتن debounced بدون flush دستی، تغییر size/mtime، پاکسازی پس از listing کامل، clear، LRU پایدار پس از reopen، سقف ۵۰٬۰۰۰ و ۲۰٬۰۰۰ lookup را می‌سنجند.
  - **اعتبارسنجی:** guardهای حجم/مرز/backup محلی سبز شدند؛ CI مربوط به PR #44، run [47705990781](https://github.com/afubb7066-max/testSortView/actions/runs/47705990781)، با build و JVM tests موفق شد. در محیط محلی Java/Gradle موجود نبود؛ اتصال UI و فیلتر نمایش در S10 انجام شد.

- [x] **S10 — رابط «مرور شد» + منوی یکپارچه `FeedToolsSheet`**
  - **پیش‌نیاز:** `S05`، `S09`.
  - **فایل‌ها:** `ui/feed/FeedToolsSheet.kt`، `ui/feed/FeedRightRail.kt`، `ui/feed/FeedPagerEffects.kt`، `ui/FeedScreen.kt`، coordinator در `:core:controller` و رشته‌های `en`/`fa`.
  - **انجام شد:** نشان‌های per-folder به state و فید وصل‌اند؛ اثرانگشت فقط برای نشان ذخیره‌شدهٔ صفحهٔ settled روی IO بررسی می‌شود و فایل معتبرِ مرورشده، مگر با روشن‌بودن سوییچ نمایش، از فید رد می‌شود. ریل حداکثر پنج عمل دارد (ارسال، Undo، صدا، مرور شد، ابزارها) و Snackbar عمل را بازمی‌گرداند. `FeedToolsSheet` شمارنده، سوییچ نمایش، پاک‌کردن با تأیید و جایگاه مرتب‌سازی/فیلتر/بازه/فایل خراب دارد؛ «Open with» در شیت حفظ شده است.
  - **تست رگرسیون:** Compose/Robolectric دسترس‌پذیری و هدف ۴۸dp هر پنج دکمه، تغییر سوییچ و تأیید پاک‌کردن را می‌سنجد؛ تست‌های JVM coordinator جداسازی پوشه‌ها، toggle/Undo، پاک‌کردن و اعتبارسنجی lazy fingerprint را پوشش می‌دهند؛ `ReviewedStoreTest` snapshot مسیرها را بدون تغییر LRU می‌سنجد.
  - **اعتبارسنجی:** guardهای حجم/مرز/backup و `git diff --check` محلی سبز شدند؛ CI مربوط به PR #45، run [47785661949](https://github.com/afubb7066-max/testSortView/actions/runs/47785661949)، با `assembleDebug` و `testDebugUnitTest` موفق شد. Gradle محلی اجرا نشد چون Java/Gradle Wrapper در محیط نبود.

- [x] **S11 — ژورنال Undo مقاوم در برابر Crash (گام ۱): مدل و ماشین وضعیت**
  - **پیش‌نیاز:** `S02` *(پیش از انتقال گروهی ساخته می‌شود تا انتقال گروهی از روز اول رویش سوار شود)*.
  - **فایل‌ها:** `data/undo/UndoJournalModels.kt`، `data/undo/UndoJournalStore.kt`، `UndoJournalStoreTest.kt`.
  - **انجام شد:** `JournalRound(roundId, createdAt, createdDirs, entries)` و state مستقل هر فایل؛ مسیر Copy (`PREPARED → COPYING → VERIFIED → SOURCE_REMOVED → COMMITTED`, یا `FAILED`) و مسیر Rename هم‌حافظه (`PREPARED → RENAMED → COMMITTED`, یا `FAILED`) با transition guardهای strategy-specific. اثرانگشت‌های `{size, mtime}` مبدأ/مقصد برای S13 ذخیره می‌شوند؛ سقف ۲۰ دور و retention هفت‌روزه است و snapshot خراب طبق قرارداد `AtomicJsonStore` قرنطینه می‌شود. نسخهٔ اولیهٔ S11 برای هر تغییر کل سند `filesDir/undo_journal.json` را می‌نوشت؛ S12b همان فایل را به snapshot دوره‌ای ارتقا داد و hot path را به log پیوست‌شوندهٔ `undo_journal.jsonl` منتقل کرد. در پایان S11 این گام فقط مدل/store را فراهم می‌کرد؛ اتصال به انتقال در S12 انجام شد و recovery همچنان به S13 تعلق دارد.
  - **تست رگرسیون:** شش تست JVM برای transitionهای مجاز/نامجاز و جدایی پیشرفت هر entry، persistence/reopen و `schemaVersion`, duplicate/idempotency، سقف و انقضای retention و قرنطینه/بازنویسی فایل خراب.
  - **اعتبارسنجی:** guardهای حجم/مرز/backup و `git diff --check` محلی سبز شدند؛ CI مربوط به PR #46، run [47787619986](https://github.com/afubb7066-max/testSortView/actions/runs/47787619986)، guardها، `assembleDebug`، `testDebugUnitTest` و آپلود APK را با موفقیت گذراند. Gradle محلی اجرا نشد چون Java و `gradlew` در workspace نبودند.

- [x] **S12 — ژورنال Undo (گام ۲): ثبت Write-Ahead و اتصال به `TransferEngine`**
  - **پیش‌نیاز:** `S11`.
  - **فایل‌ها:** `core/model/TransferJournalPort.kt`، `fs/TransferJournalCheckpoint.kt`، `fs/TransferEngine.kt`، `core/controller/UndoController.kt`، `data/undo/UndoJournalCoordinator.kt` و تست‌های JVM.
  - **انجام شد:** `UndoController` برای هر فایل ticket یکتا می‌سازد؛ همهٔ enqueueهای یک batch باز `roundId` مشترک دارند. در وضعیت فعلی، `TransferEngine` پیش از ورود هر عضو به worker، `PREPARED`های batch را روی IO می‌فرستد؛ `RENAME_PREPARED` برای مسیر Rename و `VERIFIED` برای مسیر Copy پیش از حذف مبدأ، به‌علاوهٔ `COMMITTED` نهایی durable هستند. milestoneهای غیرتخریبی و `FAILED` در حافظه می‌مانند. شکست نوشتن checkpoint اجباری، عملیات را با پیام روشن متوقف می‌کند و مبدأ را حفظ می‌کند؛ پس از تغییر برگشت‌ناپذیر، مقصد نگه داشته می‌شود تا آخرین checkpoint durable برای S13 باقی بماند. `AppGraph` store/coordinator را به transfer و controller وصل می‌کند؛ تغییر کارایی و قالب ذخیره‌سازی در S12b آمده است.
  - **تست رگرسیون:** تست coordinator برای مسیرهای Copy/Rename/fallback/FAILED و persistence؛ تست controller برای ticketهای مستقل در یک round مشترک؛ تست engine برای write-ahead قبل از تغییر filesystem، cross-volume Copy (در صورت mount جداگانهٔ `/dev/shm`) و failure injection در PREPARED و پس از حذف مبدأ.
  - **اعتبارسنجی:** guardهای حجم/مرز/backup و `git diff --check` محلی سبز شدند. Java و `gradlew` محلی موجود نبود؛ CI run [47797479860](https://github.com/afubb7066-max/testSortView/actions/runs/47797479860) روی commit `fc1b944`، `assembleDebug`، `testDebugUnitTest`، guardها و آپلود APK را موفق گذراند. هیچ تغییر نسخه/tag/release انجام نشد.

- [ ] **S12b — کارایی ژورنال Undo + توقف امن `TransferService.onTimeout` در Android 15** *(پیاده‌سازی در PR #47 merge شد؛ اعتبارسنجی هنوز کامل نیست)*
  - **پیش‌نیاز:** `S12`؛ آزمون واقعی Android 15 پیش‌نیاز بستن S12b و checkbox S13 است، نه شروع S14. پیاده‌سازی S13 و CI آن می‌تواند پیش از گیت دستگاهی انجام و ثبت شود.
  - **فایل‌ها:** `UndoJournalStore.kt`/`UndoJournalCoordinator.kt`، `TransferJournalPort.kt`، `TransferEngine.kt`/`TransferFileMover.kt`، `TransferService.kt`، قواعد backup، تست‌های JVM و این فایل.
  - **انجام شد:** ژورنال از بازنویسی کل JSON به log ترتیبی append-only در `undo_journal.jsonl` با snapshot اتمی دوره‌ای در `undo_journal.json` تبدیل شد. هر batch برای هر `roundId`، `PREPARED`ها را با یک append/sync پیش از تحویل workerها ثبت می‌کند؛ `DESTINATION_RESERVED`، `COPYING`، `SOURCE_REMOVED`، `RENAMED` و `FAILED` در حافظه می‌مانند و فقط `RENAME_PREPARED`/`VERIFIED` پیش از حذف مبدأ و `COMMITTED` نهایی per-file durable نوشته می‌شوند. lookup شکست فقط یک entry را می‌خواند؛ دیگر برای هر فایل snapshot کامل round ساخته نمی‌شود. اگر نوشتن safety checkpoint لازم شکست بخورد، عملیات متوقف می‌شود، مبدأ حفظ و پیام محلی‌سازی‌شدهٔ journal-write-failure نمایش داده می‌شود. JSON و JSONL هر دو از cloud/device backup مستثنا هستند.
  - **بودجهٔ کارایی/رگرسیون:** تست JVM یک دور ۲٬۰۰۰ فایلی را با حد صریح `<5,000ms` و `<20,000,000 bytes` می‌سنجد و تعداد appendها را به یک batch `PREPARED` به‌علاوهٔ دو checkpoint durable به‌ازای هر فایل محدود می‌کند. تست انتقال ۵۰۰ فایل با یک enqueue batch و صحت تک‌انتقالی اضافه شد؛ cancellation موجود ۳۰۰ فایل حفظ شده، batch معطل در journal-dispatch به‌عنوان dropped شمرده می‌شود و cancellation در شروع مسیر Copy مقصد ایجادشدهٔ تأییدنشده را پاک می‌کند و مبدأ را نگه می‌دارد. تست coordinator پس از reopen نیز آخرین checkpoint durable پیش از انتقال را در حالت cancellation تأیید می‌کند.
  - **Android 15:** `onTimeout(startId, fgsType)` صف را برای لغو در مرزهای ایمن علامت می‌زند، اعلان foreground را حذف می‌کند و `stopSelf(startId)` را در `finally` فراخوانی می‌کند؛ ترتیب shutdown و مسیر exception تست JVM دارد. آزمون واقعی API 35/دستگاه انجام نشده است.
  - **اعتبارسنجی:** PR/main runهای #295 [47809308474](https://github.com/afubb7066-max/testSortView/actions/runs/47809308474)، #296 [47809334643](https://github.com/afubb7066-max/testSortView/actions/runs/47809334643)، #297 [47812395516](https://github.com/afubb7066-max/testSortView/actions/runs/47812395516) و #298 [47812428958](https://github.com/afubb7066-max/testSortView/actions/runs/47812428958) در `:data:store:compileKotlin` متوقف شدند: `ByteArray.indexOf` در آن کد مسیر شروع نمی‌پذیرفت. حلقهٔ جست‌وجوی دستی در PR #49 این خطای build را رفع کرد؛ runهای #299 [47829741489](https://github.com/afubb7066-max/testSortView/actions/runs/47829741489) و #300 [47830175262](https://github.com/afubb7066-max/testSortView/actions/runs/47830175262) سبز شدند. runهای #301 [47830285340](https://github.com/afubb7066-max/testSortView/actions/runs/47830285340) و #302 [47830306823](https://github.com/afubb7066-max/testSortView/actions/runs/47830306823) build را گذراندند، اما `testDebugUnitTest` به‌دلیل دریافت‌نشدن artifact خارجی `org.robolectric:android-all-instrumented:9-robolectric-4913185-2-i7` در چند تست Robolectric/Compose شکست خورد؛ annotationها خطای resolution را نشان می‌دهند، نه شکست assertion. هیچ شکست benchmark، زمان‌سنجی، IO یا وابسته به اندازهٔ نمایش گزارش نشد؛ بنابراین بودجهٔ benchmark ۲٬۰۰۰ فایل بدون شواهد دست‌نخورده ماند و fetch وابستگی به‌عنوان ریسک زیرساخت CI ثبت می‌شود، نه flaky بودن تست محصول. بعدتر، runهای متوالی #307 [47864190318](https://github.com/afubb7066-max/testSortView/actions/runs/47864190318)، #308 [47864195380](https://github.com/afubb7066-max/testSortView/actions/runs/47864195380) و #309 [47864693802](https://github.com/afubb7066-max/testSortView/actions/runs/47864693802) سبز شدند؛ اجرای دستی `workflow_dispatch` روی `main`، run #310 [47872393311](https://github.com/afubb7066-max/testSortView/actions/runs/47872393311)، نیز روی `cf7bc3e` سبز شد. run #310 guardهای حجم/backup، `assembleDebug`، `testDebugUnitTest` و آپلود APK را گذراند؛ هر دو workflow فعال‌اند و trigger دستی Build APK موجود است. Gradle محلی در این محیط اجرا نشد. آزمون واقعی Android 15 هنوز باقی است و S12b باز می‌ماند؛ S13 نیز تا بسته‌شدن این گیت دستگاهی کامل علامت نمی‌خورد. هیچ نسخه/tag/release تغییر نکرد.

- [ ] **S13 — ژورنال Undo (گام ۳): بازیابی پس از Crash + اعتبارسنجی پیش از Undo**
  - **پیش‌نیاز:** `S12b`؛ این گام تا بسته‌شدن گیت S12b کامل اعلام نمی‌شود.
  - **فایل‌ها:** `data/undo/UndoRecovery.kt`، `UndoRecoveryTest.kt`، `UndoRecoveryStateTest.kt`، `TransferRecoveryMarker.kt`، `UndoRestorer.kt`، `UndoControllerRecoveryEdgeTest.kt` و bootstrap.
  - **پیاده‌سازی:** recovery پیش از attach/اسکن در bootstrap اجرا می‌شود؛ reconciliation از markerهای file-keyدار برای انتقال/Undo استفاده می‌کند، volume را پیش از تفسیر فایل گمشده بررسی می‌کند، مقصد unmarked را نمی‌پذیرد و موارد مبهم را حفظ می‌کند. اعتبارسنجی fingerprint در مسیر واقعی Undo وصل است؛ پاک‌سازی پوشه فقط برای مسیرهای ثبت‌شده در `createdDirs` و وقتی خالی باشند انجام می‌شود.
  - **تست‌ها:** ۱۰ سناریوی `UndoRecoveryTest`، چهار سناریوی `UndoRecoveryStateTest`، دو edge test در `UndoControllerRecoveryEdgeTest` و سه تست marker، به‌علاوهٔ رگرسیون‌های `UndoControllerTest`/`UndoCoordinatorTest`/`PathsTest`؛ در مجموع ۲۳ تست جدید مرتبط با S13.
  - **اعتبارسنجی مستقل (مبنای `cf7bc3e`):** کامپایل هر ۶ ماژول pure با `kotlinc 2.0.21` بدون خطا؛ ۲۹۵/۲۹۵ تست JVM در ۴۴ کلاس؛ guard حجم (صفر استثنا)، مرز ماژول، backup rules و `git diff --check` همگی پاس شدند. این بررسی مستقل به‌تنهایی `:app:assembleDebug`، تست‌های Compose/Robolectric یا دستگاه را پوشش نمی‌داد.
  - **CI:** PR #51 run [47864190318](https://github.com/afubb7066-max/testSortView/actions/runs/47864190318) و اجرای دستی شاخه run [47864195380](https://github.com/afubb7066-max/testSortView/actions/runs/47864195380) سبز شدند؛ post-merge روی `main` run [47864693802](https://github.com/afubb7066-max/testSortView/actions/runs/47864693802) و `workflow_dispatch` دستی روی همان `main` run [47872393311](https://github.com/afubb7066-max/testSortView/actions/runs/47872393311) نیز روی `cf7bc3e` سبز شدند. اجراهای `main` پاس شدن guardهای حجم/backup، `assembleDebug`، کل `testDebugUnitTest` (شامل تست‌های app و Compose/Robolectric) و آپلود APK را تأیید می‌کنند.
  - **گیت باز:** آزمون واقعی `TransferService.onTimeout` روی Android 15 هنوز به کاربر تعلق دارد؛ تا بسته‌شدن گیت S12b، checkbox خود S13 عمداً `[ ]` می‌ماند و آزمون دستگاهی انجام‌شده ادعا نمی‌شود.
  - **معیارهای پیاده‌سازی‌شده:** در startup وضعیت‌های نیمه‌تمام reconcile می‌شوند؛ partial کپی فقط با مالکیت marker تأییدشده پاک می‌شود و مبدأ حفظ می‌شود؛ حالت‌های `VERIFIED`/`SOURCE_REMOVED` امن نهایی می‌شوند. پیش از Undo، fingerprint مقصد بررسی می‌شود، مقصد حذف‌شده پیام روشن می‌دهد، برخورد نام نام یکتا می‌گیرد و volume نامتاح بدون دست‌کاری فایل حفظ می‌شود؛ Undo فقط پوشه‌های خالی ثبت‌شده در `createdDirs` را پاک می‌کند. تست‌های crash/state، تغییر مقصد و برخورد نام در شمار تست‌های بالا پوشش داده شده‌اند.

- [x] **S14 — منطق خالص انتخاب بازه‌ای + `FeedUndoStack` گروهی**
  - **پیش‌نیاز:** `S11`.
  - **فایل‌ها:** `ui/feed/FeedRangeSelector.kt`، `FeedRangeSelectorTest.kt`، `data/FeedUndoStack.kt`، `FeedUndoStackTest.kt`.
  - **انجام شد:** `FeedRangeSelector` سه بازهٔ inclusive از اول تا صفحهٔ فعلی، از فعلی تا آخر، و anchor A→B را با ترتیب اصلی فید تولید می‌کند. هنگام شروع anchor کل فهرست مسیرها snapshot می‌شود؛ تغییر ترتیب/عضویت فهرست نتیجهٔ صریح `Cancelled(FEED_CHANGED)` می‌دهد تا UI آن را لغو و بنر تغییر فهرست را در اتصال S16 نمایش دهد. `FeedUndoStack` اکنون `ArrayDeque<List<String>>` است؛ ارسال تکی یک لیست یک‌عضوی و batch یک عمل Undo واحد است. `FeedController`/ViewModel/FeedScreen نیز برای pop، بازگردانی و unhide کردن همهٔ مسیرهای همان عمل تطبیق یافتند.
  - **تست‌ها:** پنج تست `FeedRangeSelectorTest` برای سه حالت، snapshot، تغییر sort/filter و اندیس نامعتبر؛ پنج تست `FeedUndoStackTest` برای LIFO گروهی، dedupe، حذف عمل گروهی، ارسال مجدد و clear.
  - **اعتبارسنجی:** guard حجم، مرز ماژول، backup rules و `git diff --check` محلی پاس شدند؛ CI مربوط به PR #53، run [47878585467](https://github.com/afubb7066-max/testSortView/actions/runs/47878585467)، `assembleDebug`، `testDebugUnitTest` و آپلود APK را سبز گذراند. Java و Gradle محلی در محیط نبودند؛ بنر و sheet تعاملی در S16 باقی می‌مانند.

- [x] **S15 — بررسی فضا (وابسته به روش انتقال) + ارسال گروهی با گزارش نتیجه هر فایل**
  - **پیش‌نیاز:** `S13`، `S14`.
  - **فایل‌ها:** `fs/TransferSpaceCheck.kt`، `core/controller/FeedBatchSender.kt` و `FeedBatchModels.kt`، `TransferSpaceCheckTest.kt`، `FeedBatchSendTest.kt`.
  - **کار:**
    - `TransferSpaceCheck`: تشخیص هم‌حافظه (Rename ← بدون نیاز به فضای اضافه) در برابر بین‌حافظه‌ای (Copy ← بررسی فضای آزاد مقصد + حاشیه امن روی `IO` و مدیریت خطای پر شدن دیسک حین انتقال).
    - `sendPathsToCategory(paths, dst)`: یک batch روی `UndoController` + ژورنال؛ ثبت نتیجه مستقل برای هر فایل (مثلاً «۴۸ از ۵۰ فایل منتقل شد، ۲ مورد ناموفق») و Undo یکپارچه برای کل فایل‌های موفق.
  - **انجام شد:** preflight، فضای مقصدِ موجود/جدید و تشخیص same-folder روی IO انجام می‌شوند؛ فقط انتقال‌های copy فضای آزاد + حاشیهٔ امن را مصرف می‌کنند. sender و ViewModel گزارش per-file/خلاصهٔ محلی‌سازی‌شده را به Feed متصل کرده‌اند و موفق‌های هر batch یک عمل `FeedUndoStack` می‌سازند؛ تست‌های `TransferSpaceCheckTest` و `FeedBatchSendTest` اضافه شده‌اند. نقطهٔ اتصال UI انتخاب بازه در S16 است.
  - **اعتبارسنجی:** PR [#56](https://github.com/afubb7066-max/testSortView/pull/56)، CI run [48127358480](https://github.com/afubb7066-max/testSortView/actions/runs/48127358480) روی `79c6cb6`، guardهای حجم/backup، `assembleDebug`، تست‌های JVM و آپلود APK را سبز گذراند.
  - **گیت دستگاهی مستقل:** آزمون Android 15 در S12b/S13 همچنان `[DEVICE]` و باز است؛ CI جایگزین آن نیست.

- [x] **S16 — رابط انتخاب بازه‌ای در فید**
  - **پیش‌نیاز:** `S10`، `S15`.
  - **فایل‌ها:** `ui/feed/FeedRangeBanner.kt`، `ui/feed/FeedRangeSheet.kt`، `ui/feed/FeedRangeOverlays.kt`، رشته‌های `en`/`fa`.
  - **انجام شد:** شیت سه‌گزینه‌ای بازهٔ inclusive از ابتدا تا فعلی، از فعلی تا انتها، یا anchor A→B؛ بنر زندهٔ لنگر با پایان/لغو؛ تغییر عضویت یا ترتیب فید لنگر را لغو و پیام می‌دهد. مقصد از فهرست دسته‌ها با آواتار انتخاب می‌شود و تأیید شمار دقیق، نام/آواتار مقصد، حجم تقریبی روی IO و هشدار بالای ۲۰۰ مورد را نشان می‌دهد. ارسال از `FeedBatchSender` همان Undo گروهی و گزارش S15 را به کار می‌گیرد؛ پخش‌کننده‌های مسیرهای انتخابی پیش از ارسال آزاد می‌شوند و Pager پس از پنهان‌کردن گروه به فایل بعدیِ باقی‌مانده می‌رود. خطا/ردشدن فایل‌ها پس از گزارش batch دوباره در فید دیده می‌شوند.
  - **تست‌ها:** `FeedRangeSelectorTest` شامل لغو snapshot و هدف Pager؛ `FeedRangeSheetTest` سه مسیر/تأیید/حجم/هشدار ۲۰۱ فایل؛ `ComposeUiRegressionTest` نقطهٔ ورود ابزارها.
  - **اعتبارسنجی:** PR [#57](https://github.com/afubb7066-max/testSortView/pull/57)، run [48134099363](https://github.com/afubb7066-max/testSortView/actions/runs/48134099363) روی `baa3e57`، guardهای حجم/backup، `assembleDebug`، کل JVM/Compose unit tests و آپلود APK را سبز گذراند.

- [x] **S17 — انتخاب بازه‌ای در نمای گرید**
  - **پیش‌نیاز:** `S06`، `S15`.
  - **فایل‌ها:** `ui/grid/GridSelectionController.kt`، `ui/grid/SortGridContent.kt`، `GridSelectionControllerTest` و تست Compose.
  - **انجام شد:** دکمهٔ «انتخاب تا اینجا» در ماژول استخراج‌شدهٔ `ui/grid/` یک حالت یک‌بارمصرف را فعال می‌کند؛ ضربهٔ بعدی، بازهٔ inclusive بین آخرین فایل تیک‌خورده و مقصد جدید را به ترتیب گرید اضافه می‌کند. لمس دسته یا میان‌بر رقمی همان `FeedBatchSender` فضای‌آگاه و Undo یکپارچه را صدا می‌زند؛ شمارندهٔ اختصاصی فید از ارسال گرید افزایش نمی‌یابد.
  - **تست‌ها:** `GridSelectionControllerTest` برای anchor، جهت معکوس و لغو حالت؛ `SortGridContentTest` برای مسیریابی ضربه؛ `FeedControllerBatchCountTest` برای ارسال مشترک بدون شمارش فید.
  - **اعتبارسنجی:** PR [#57](https://github.com/afubb7066-max/testSortView/pull/57)، run [48134099363](https://github.com/afubb7066-max/testSortView/actions/runs/48134099363) روی `baa3e57`، guardهای حجم/backup، `assembleDebug`، کل JVM/Compose unit tests و آپلود APK را سبز گذراند.
  - **[ ] گزارش کاربر — کارایی/ارسال تکراری «تا اینجا» (کد شفاف‌سازی انجام شد؛ گیت دستگاهی باز):** سورس مسیر گرید S17 را تأیید می‌کند: `SortScreen` → `SortViewModel.sendSelectionToCategory` → `FeedBatchSender`. هنگام `CHECKING_SPACE`/`QUEUING`/`QUEUED`، batch دوم عمداً با وضعیت `SKIPPED` و بدون enqueue رد می‌شد تا Undoها جدا بمانند؛ اما ViewModel گزارش را دور می‌انداخت و UI ساکت می‌ماند. PR #75 این نتیجه را با Snackbar محلی‌سازی‌شده آشکار می‌کند و خلاصهٔ پایان، شمار و نام حداکثر سه فایل ناموفق را نشان می‌دهد (باقی به‌شکل «موارد دیگر»). تست‌های گزارش/پیام و CI run [48820813080](https://github.com/afubb7066-max/testSortView/actions/runs/48820813080) سبز شدند؛ PR با merge commit `ac83467` ادغام شد و CI پس از merge در run [48821249097](https://github.com/afubb7066-max/testSortView/actions/runs/48821249097) نیز build، JVM tests و آپلود APK را گذراند. **هنوز باز:** بازتولید واقعی، تأیید مسیر روی دستگاه و سنجش throughput؛ engine فعلاً دو worker دارد و بدون benchmark دستگاهی تغییر نمی‌کند. پس از پایان کارهای کدی فاز ۱، کاربر این گیت را روی گوشی بررسی می‌کند.

- [x] **S17b — مخزن دو پخش‌کننده ویدیو برای تجربه فوری Reels (`FeedPlayerPool`)**
  - **پیش‌نیاز:** `S05` (و بدون افزایش baseline `FeedScreen.kt`).
  - **فایل‌ها:** `ui/feed/FeedPlayerPool.kt`، اتصال در `ui/FeedScreen.kt` و اجزای player/feed، `FeedPlayerPoolTest.kt`.
  - **انجام شد:** pool تست‌پذیر JVM حداکثر دو slot دارد؛ slot صفحهٔ بعد را بدون `prepare` دوباره هنگام settle به active ارتقا می‌دهد و prefetch کهنه را پاک می‌کند. `rememberFeedPlayerState` رسانهٔ فعلی و رسانهٔ بلافاصله بعدی را مدیریت می‌کند؛ هر دو ExoPlayer در `ON_STOP` و `onDispose` آزاد و هنگام resume بازسازی می‌شوند. `sendCurrent` پیش از `sendPathToCategory`، `releasePath` را فراخوانی می‌کند و settle موجود ۲۰۰ میلی‌ثانیه‌ای controller پیش از enqueue شدن انتقال اجرا می‌شود.
  - **تست‌ها:** پنج تست JVM برای ارتقای prefetch، پاک‌سازی مسیر قدیمی، `releasePath`، آزادسازی چرخهٔ عمر و بازسازی پس از resume.
  - **اعتبارسنجی:** `FeedScreen.kt` اکنون ۳۹۲ خط است (زیر baseline ۳۹۸)؛ guard حجم، مرز ماژول، backup rules و `git diff --check` پاس شدند. CI PR #54، run [47881837318](https://github.com/afubb7066-max/testSortView/actions/runs/47881837318)، `assembleDebug`، `testDebugUnitTest` و آپلود APK را سبز گذراند. Java و Gradle محلی در محیط نبودند؛ آزمون دستگاهی همچنان فقط با کاربر است.

- [x] **S18 — انتشار نسخهٔ `v1.7.2`**
  - **وضعیت:** `versionCode = 26` / `versionName = "1.7.2"`، CI سبز، APK امضاشده و Release با tag مطابق metadata در run `48187649790` تکمیل شدند.
  - **tagهای قبلی:** `v1.7.0` و `v1.7.1` هر دو به commit `3719ada` با metadata `1.6.5/24` اشاره می‌کنند؛ runهای `48166927835` و `48176245409` پیش از build در گارد تطبیق شکست خوردند و Releaseها asset ندارند. هیچ‌کدام جابه‌جا یا دوباره استفاده نمی‌شوند.
  - **پیگیری:** گیت `[DEVICE]` روی گوشی واقعی باز است. فیکس تکمیلی مقصد دسته در `1.7.3/27` ادامه دارد؛ آن را با tag `v1.7.2` بازنویسی نکنید.

---

### تکمیل فاز ۲ — `v1.8.0`: Quick Scan خودکار پس‌زمینه + یکپارچه‌سازی کامل با فید و ژورنال Undo (`S28`، `S30`، `S31b`)

- [x] **S28 — چرخه عمر گرما/باتری اسکنر + Quick Scan خودکار پس‌زمینه**
  - **پیش‌نیاز:** `S27`، `S29b`.
  - **فایل‌ها:** `media/probe/AutoIntegrityMonitor.kt`، تنظیم در `android_prefs.json`، تست JVM.
  - **کار:**
    - مکث/ادامه خودکار روی باتری `< ۱۵٪` (بدون شارژ) و گرمای دستگاه (`ThermalStatus >= MODERATE`).
    - **Quick Scan خودکار پس‌زمینه:** کلید روشن/خاموش در تنظیمات با **پیش‌فرض خاموش (`false`) تا پایان بنچمارک `S47`**. وقتی کاربر روشن کند، پس از پایان اسکن معمولی پوشه یک Quick Scan سبک مستقل در پس‌زمینه آغاز می‌شود (فید منتظرش نمی‌ماند)، از `ProbeCache` استفاده می‌کند و نتایج تدریجی منتشر می‌شوند (Deep همیشه فقط دستی است).
  - **اعتبارسنجی:** پیاده‌سازی و آزمون‌های JVM مربوط به S28 در PR #66 تأیید شدند. CI run [48673609005](https://github.com/afubb7066-max/testSortView/actions/runs/48673609005) گاردها، `assembleDebug`، `testDebugUnitTest` و آپلود APK را با موفقیت گذراند. آزمون دستگاهی واقعی هنوز انجام نشده و از CI نتیجه‌گیری نمی‌شود.

- [x] **S30 — تکمیل نقاط ورود، اتصال به ژورنال Undo و کارت خطای فید**
  - **پیش‌نیاز:** `S10`، `S15`، `S28`، `S29b`.
  - **انجام‌شده قبلی:** `CorruptMoveSheet.kt` و دکمهٔ ورود در `HomeSetupScreen.kt`؛ این مسیر در این شاخه اکنون به `FeedBatchSender` متصل شده است.
  - **پیاده‌سازی:** انتقال گروهی نتایج از `CorruptFilesScreen` و ارسال موردی از کارت Feed از `FeedBatchSender` عبور می‌کنند؛ نتایج موفق یک عمل Undo گروهی در `FeedUndoStack`/`UndoJournal` می‌سازند. منوی ابزارهای گرید به اسکن فایل خراب راه دارد. Feed وضعیت/تعداد نتیجه‌های Auto Quick Scan را نشان می‌دهد و برای مورد خراب/مشکوک جاری کارت «ارسال به دسته»/«نادیده‌گرفتن» دارد؛ Ignore با امضای path/size/mtime پایدار می‌شود و مورد در اسکن جریانی دوباره ظاهر نمی‌شود.
  - **اعتبارسنجی:** CI PR #66، run [48673609005](https://github.com/afubb7066-max/testSortView/actions/runs/48673609005)، `assembleDebug`، `testDebugUnitTest` (شامل آزمون‌های JVM/Compose) و آپلود APK را پاس کرد. آزمون گوشی واقعی و انتشار `v1.8.0` هنوز انجام نشده‌اند؛ نقطهٔ ورود ابزارهای فید در کاندید `1.7.4` نیز به `CorruptFilesScreen` موجود متصل است.

- [ ] **S31b — انتشار نسخه `v1.8.0`**
  - **پیش‌نیاز:** `S28`، `S30` (اکنون در PR #66 پیاده‌سازی و با CI سبز تأیید شده‌اند).
  - **کار:** افزایش `versionCode` / `versionName = "1.8.0"`، `CHANGELOG.md`، CI سبز (`Build APK` + `Release APK`).
  - **`[DEVICE]`:** اجرای پیوست الف‑۲ کامل (شامل Quick Scan خودکار و کارت خطای فید) روی گوشی واقعی؛ هنوز انجام نشده است.
  - **وضعیت:** تا تکمیل آزمون واقعی دستگاهی، نسخه/تگ/Release را تغییر ندادم. CI سبز به‌تنهایی معیار انتشار این نسخه نیست.

---

### فاز ۳ — `v1.9.0`: مرتب‌سازی پیشرفته، زیرپوشه خودکار تاریخ و فیلتر کیفیت (`S32`–`S39`)

- [x] **S32 — موتور مرتب‌سازی ۷ حالته + کش `FileMeta` (`size`/`mtime`)**
  - **پیش‌نیاز:** `S07`.
  - **فایل‌ها:** `ui/feed/FeedSortEngine.kt`، `scan/FileMeta.kt`، `scan/ScanCache.kt` (ارتقای نسخه کش)، `FeedSortEngineTest.kt`.
  - **کار:** `enum FeedSortMode { NAME, TYPE, NEWEST, OLDEST, LARGEST, SMALLEST, RANDOM }`. خواندن `size`/`mtime` فقط هنگام نیاز (روی `IO`) و کش در `ScanCache`. برای `RANDOM` ترتیب قطعی با **`hash(seed + canonicalPath)`** (`stableFileId = canonicalPath`، کاملاً مستقل از ترتیب اولیه ورودی) و تساوی با نام طبیعی.
  - **انجام/اعتبارسنجی:** `FeedSortEngine` هفت حالت را به‌صورت pure مرتب می‌کند؛ `FileMeta` برای خواندن روی IO و ذخیرهٔ تنبل metadata در ScanCache v2 (با سازگاری خواندن v1) به مسیرهای `ScanController` وصل است. Feed و گرید mode/seed مشترک `FolderSession` را استفاده می‌کنند؛ ترتیب گرید نیز فایل اولِ قابل‌مشاهده را هنگام تغییر sort حفظ می‌کند. CI پایهٔ S32 در PR #67، run [48678404153](https://github.com/afubb7066-max/testSortView/actions/runs/48678404153)، سبز بود؛ اتصال‌های Feed/Grid و تست Compose حفظ anchor در S33 نیز با CI سبز run [48683187856](https://github.com/afubb7066-max/testSortView/actions/runs/48683187856) اعتبارسنجی شدند.

- [x] **S33 — اتصال مرتب‌سازی به فید و گرید + حفظ فایل جاری**
  - **پیش‌نیاز:** `S32`.
  - **فایل‌ها:** `ui/feed/FeedSortSheet.kt`، اتصال در `ScanController`/`FeedScreen`/`SortGridContent`، `strings.xml` (`en`/`fa`).
  - **کار:** ذخیره `sortMode` و `randomSeed` در `FolderSessionStore`، دکمه «بُر زدن مجدد»، حفظ لنگر Pager روی همان فایل فعلی هنگام تغییر مرتب‌سازی.
  - **انجام/اعتبارسنجی:** UI و persistence مرتب‌سازی به Feed و `SortGridContent` وصل شدند؛ هر دو از mode/seed پوشه استفاده می‌کنند و anchor فایل جاری هنگام تغییر ترتیب حفظ می‌شود. پنل هفت‌حالته، «Shuffle again»، تست Compose پنل ابزار و تست Compose حفظ anchor گرید اضافه شدند؛ کنترل‌های قدیمی Name/Type در گرید و صفحهٔ راه‌اندازی با انتخاب‌گر هفت‌حالته جایگزین شدند. تست anchor در نقطه‌ای غیر از انتهای محتوا اجرا می‌شود تا clamp طبیعی گرید معیار حفظ موقعیت را مبهم نکند. CI مربوط به PR #67، run [48683187856](https://github.com/afubb7066-max/testSortView/actions/runs/48683187856)، guardها، `assembleDebug`، `testDebugUnitTest` و آپلود APK را سبز کرد.

- [x] **S34 — استخراج‌کننده تاریخ فایل (`DateExtractor`)**
  - **پیش‌نیاز:** `S01`.
  - **فایل‌ها:** `fs/DateExtractor.kt`، `DateExtractorTest.kt`.
  - **کار:** استخراج تاریخ (منطقه زمانی محلی) با منابع مجزا و قابل تست: ۱) تاریخ نام فایل (`IMG_20240101_...`، `PXL_...`، واتس‌اپ `IMG-20240101-WA...`)، ۲) EXIF `DateTimeOriginal` عکس، ۳) `METADATA_KEY_DATE` ویدیو/صوت، ۴) `lastModified`؛ رد تاریخ `< ۱۹۹۰` یا `> فردا`.
  - **انجام/اعتبارسنجی:** `DateExtractor` چهار نامزد تاریخ را جدا نگه می‌دارد تا `S35` ترتیب اولویت را اعمال کند؛ parserهای تاریخ نام، EXIF، ISO/compact metadata و `lastModified` با `Clock`/timezone تزریق‌پذیرند. خواندن metadata اندروید برای `IMAGE` و `VIDEO`/`AUDIO` جداست و `DateMetadataReader` برای تست جایگزین‌پذیر است؛ خواندن فایل باید روی IO انجام شود. تست‌های JVM قالب‌های نام دوربین/WhatsApp، مرز ۱۹۹۰/فردا، تبدیل منطقه زمانی و انتخاب منبع بر اساس MediaGroup را پوشش می‌دهند. guardهای محلی و CI PR #68، run [48685963749](https://github.com/afubb7066-max/testSortView/actions/runs/48685963749)، با build، `testDebugUnitTest` و آپلود APK سبز شدند.

- [x] **S35 — حل‌کننده زیرپوشه تاریخ (`DateSubfolderResolver`) و کلید ذخیره تنظیمات دسته**
  - **پیش‌نیاز:** `S34`.
  - **فایل‌ها:** `fs/DateSubfolderResolver.kt`، `core/model/DateSubfolderFormat.kt`، `data/AndroidPrefs.kt`، `ui/controller/FeedController.kt`، `DateSubfolderResolverTest.kt`.
  - **کار:** اولویت‌بندی منابع (EXIF ← متادیتا ← نام فایل ← `lastModified` ← `unknown-date`)، فرمت‌های `OFF`/`YYYY`/`YYYY_MM`/`YYYY_SLASH_MM`/`YYYY_MM_DD`.
  - **محل ذخیره و جلوگیری از یتیم‌شدن کلید:** ذخیره در `FeedPrefs` (`android_prefs.json`) با فیلدهای `defaultDateSubfolderFormat: String = "OFF"` و `categoryDateSubfolderFormats: Map<String, String> = emptyMap()` با کلید مسیر نرمال‌شده دسته (مشابه `categoryAvatars`)؛ پاکسازی خودکار در `FeedController.forgetCategoryIfPresent(path)` و انتقال کلید هنگام ویرایش مسیر دسته در `CategoryController`.
  - **انجام/اعتبارسنجی:** resolver هر پنج قالب را اعمال می‌کند، اولویت نامزدهای S34 را رعایت می‌کند و برای تاریخ ناموجود `unknown-date` می‌سازد؛ `OFF` زیرپوشه اضافه نمی‌کند. `AndroidPrefs` کلیدهای مسیر و قالب‌ها را نرمال می‌کند، `FeedController` انتخاب کلی/دسته‌ای و وراثت از پیش‌فرض را ذخیره می‌کند، و ویرایش/حذف دسته تنظیم یتیم نمی‌گذارد. CI مربوط به PR #69، run [48687772571](https://github.com/afubb7066-max/testSortView/actions/runs/48687772571)، گاردها، `assembleDebug`، `testDebugUnitTest` و آپلود APK را سبز کرد.

- [x] **S36 — اتصال زیرپوشه تاریخ به انتقال، `UndoJournal` و UI تنظیمات**
  - **پیش‌نیاز:** `S13`، `S35`.
  - **فایل‌ها:** `FeedBatchSender.kt`، `UndoController.kt`، `TransferFileMover.kt`، `UndoJournalCoordinator.kt`، `FeedDateSubfolderSettings.kt` و ترجمه‌های `strings.xml`؛ تست‌های JVM انتقال و Undo.
  - **کار:** ساخت زیرپوشه روی `IO` فقط برای فایل‌های در حال ارسال، ثبت در `createdDirs` ژورنال Undo، تست صریح اینکه در Undo پوشه از‌قبل‌موجودِ خالی **می‌ماند** و پوشه ساخته‌شده خالی **پاک می‌شود** (R4).
  - **انجام/اعتبارسنجی:** مقصد هر فایل از تاریخ رسانه/نام/mtime روی `IO` حل می‌شود، برای مسیر واقعی مقصد همان فایل preflight فضا انجام و درخواست‌ها در یک batch ارسال می‌شوند؛ ارسال گرید هم همین رزولوشن را دارد. transfer worker فقط هنگام جابه‌جایی پوشه‌های غایب را می‌سازد و هر پوشهٔ جدید را در journal همان round ثبت می‌کند؛ Undo عادی و recovery فقط پوشه‌های ثبت‌شده و خالی را پاک می‌کنند. تنظیم کلی و override/وراثت دسته‌ای با ترجمه‌های انگلیسی/فارسی اضافه شد. تست‌ها پوشش می‌دهند: مقصدهای متفاوت یک batch، target-based same-folder check، ساخت lazy و ثبت journal، و Undo که پوشهٔ پیش‌موجود را حفظ و پوشه‌های تاریخ ساخته‌شده را حذف می‌کند. گاردهای محلی و CI مربوط به PR #71، run [48694703645](https://github.com/afubb7066-max/testSortView/actions/runs/48694703645)، شامل `assembleDebug`، `testDebugUnitTest`، گارد اندازه، backup rules و آپلود APK سبز شدند.

- [x] **S37 — موتور فیلتر کیفیت، حجم و تاریخ (`FeedQualityFilter`)**
  - **پیش‌نیاز:** `S26`، `S32`.
  - **فایل‌ها:** `ui/feed/FeedQualityFilter.kt`، `FeedQualityFilterTest.kt`.
  - **کار:** جداسازی درست منابع: **حجم و تاریخ تغییر فایل از `FileMeta`/`ScanCache`** (بدون وابستگی به Probe!)؛ **رزولوشن و مدت ویدیو از `ProbeCache`**؛ مشخص بودن صریح منبع تاریخ (تاریخ تغییر فایل یا تاریخ ثبت رسانه)؛ سیاست شفاف مقادیر نامشخص حین تکمیل Probe.
  - **انجام/اعتبارسنجی:** فیلتر خالص با مرزهای صریح حجم/تاریخ و منبع انتخابی تاریخ (بدون fallback بین mtime و تاریخ رسانه) اضافه شد؛ ابعاد/مدت از نتایج cache با کلید volume/path/size/mtime/depth از طریق lookup adapter خوانده می‌شوند، بدون import مستقیم concrete `ProbeCache` در UI. cache miss حین probe موقتاً در نتایج می‌ماند و شمارندهٔ pending می‌گیرد؛ پس از اتمام، مقدار ناشناخته/نامعتبر fail-closed است. شش تست JVM مرزها، منبع تاریخ، lookup دقیق cache، و رفتار pending/completed را می‌پوشانند. گاردهای محلی و CI مربوط به PR #72، run [48701133430](https://github.com/afubb7066-max/testSortView/actions/runs/48701133430)، شامل `assembleDebug`، `testDebugUnitTest` و آپلود APK سبز شدند.

- [x] **S38 — رابط کاربری فیلتر (`FeedFilterSheet`) + ذخیره در نشست**
  - **پیش‌نیاز:** `S10`، `S37`.
  - **فایل‌ها:** `ui/feed/FeedFilterSheet.kt`، `FeedQualityFilterSelection.kt`، `FeedQualityFilterState.kt`، bridge اپ و `strings.xml` (`en`/`fa`)؛ persistence در `FeedSessionCoordinator`.
  - **کار:** چیپ‌های آماده حجم (`<100KB`, `<1MB`, `>10MB`, `>50MB`, `>200MB`)، رزولوشن، مدت ویدیو (`<5s`, `<30s`, `>5m`) و بازهٔ تاریخ؛ بنر تدریجی هنگام تکمیل Probe؛ چیپ فیلتر فعال بالای فید + «پاک کردن همه فیلترها»؛ ذخیرهٔ انتخاب versioned در `FolderSession.activeFilter`.
  - **انجام/اعتبارسنجی:** شیت فیلتر با چیپ‌های 720p/1080p/4K، بازهٔ تاریخ inclusive و منبع صریح «تغییر فایل/ثبت رسانه» به Tools وصل شد؛ تغییرات از مسیر metadata/Probe در IO و پیش از مرتب‌سازی روی فید اعمال می‌شوند. `FeedQualityProbeCoordinator` اسکن Quick جداگانه‌ای را فقط برای رسانهٔ مرتبط راه می‌اندازد؛ بنر پیشرفت/مکث/خطا تعداد pending را نشان می‌دهد، مقدارهای در حال انتظار موقتاً می‌مانند و miss پس از پایان موفق fail-closed است. انتخاب با codec نسخه‌دار در نشست هر پوشه ذخیره می‌شود و flush نشست منتظر write فیلتر می‌ماند. تست‌های انتخاب/مرزها، Compose برای presetها و بنر/پاک‌سازی، probe cache و round-trip نشست اضافه شدند. guardهای حجم/مرز/backup و XML دو زبان سبز بودند؛ CI مربوط به PR #73، run [48798007289](https://github.com/afubb7066-max/testSortView/actions/runs/48798007289)، `assembleDebug`، `testDebugUnitTest` و آپلود APK را گذراند.

- [ ] **S39 — انتشار نسخه `v1.9.0`**
  - **پیش‌نیاز:** `S32`–`S38`.
  - **کار:** افزایش `versionCode` / `versionName = "1.9.0"`، `CHANGELOG.md`، CI سبز (`Build APK` + `Release APK`).
  - **`[DEVICE]`:** اجرای پیوست الف‑۳ روی گوشی واقعی.

---

### فاز ۴ — `v2.0.0`: تکمیل ماژولارسازی UI، تنظیمات یکپارچه و پولیش نهایی (`S40`–`S47`)

- [x] **S40 — بازبینی و تکمیل ماژولارسازی `FeedScreen.kt`**
  - **پیش‌نیاز:** `S18`.
  - **کار:** استخراج مسئولیت‌های باقی‌مانده سنگین (کارت رسانه/کنترل پخش/ژست‌ها) به `ui/feed/` و کاهش baseline بدون تغییر رفتار.
  - **انجام/اعتبارسنجی:** مسئولیت‌های نمایش صفحه در `FeedPages.kt`، کنترل پخش در `FeedPlayerHost.kt`/`FeedControls.kt` و ژست‌ها در `FeedGestures.kt` متمرکزند؛ ارسال تکی/بازه‌ای و handoff پخش‌کنندهٔ سیستم نیز به `FeedScreenActionHandlers.kt` منتقل شد و مسیریابی رسانه/ویدیوی TS در `FeedMediaRouting.kt` همراه با تست رگرسیون JVM جدا شد. `FeedScreen.kt` از ۴۰۰ به ۳۱۱ خط کاهش یافت؛ رفتار ارسال، Undo، snackbar و ژست‌ها تغییر عمدی نکرد. guardهای حجم/مرز/backup و `git diff --check` سبز شدند؛ PR #74، run [48818127900](https://github.com/afubb7066-max/testSortView/actions/runs/48818127900)، `assembleDebug`، `testDebugUnitTest` و آپلود APK را گذراند.

- [ ] **S41 — ماژولارسازی `StoragePickerScreen.kt` (گام ۱): داشبورد حافظه‌ها + SAF در اخیرها**
  - **پیش‌نیاز:** `S01`.
  - **انجام‌شده در سورس:** داشبورد به `ui/picker/PickerStoragesPage.kt` استخراج شده و مسیرهای انتخاب‌شده از picker داخلی در `recentPickerPaths` ثبت می‌شوند؛ نام فایل واقعی با طرح اولیه (`StorageDashboard.kt`) تفاوت دارد.
  - **کار باقی‌مانده:** مسیر بازگشتی `OpenDocumentTree`/SAF را به ثبت recent وصل کنید، URI/مجوز نامعتبر یا غیرقابل‌تبدیل را امن مدیریت کنید و تست بنویسید. در وضعیت فعلی بعضی callbackهای SAF مستقیماً `applySourceTreeUri` را صدا می‌زنند و وارد `PickerSupport.rememberPickerPath` نمی‌شوند.

- [ ] **S42 — ماژولارسازی `StoragePickerScreen.kt` (گام ۲): مرورگر، Breadcrumb و دیالوگ‌ها**
  - **پیش‌نیاز:** `S41`.
  - **انجام‌شده در سورس:** مرورگر و breadcrumb در `ui/picker/PickerBrowsePage.kt`، chrome در `PickerChrome.kt` و دیالوگ‌ها در `PickerDialogs.kt` هستند؛ نام صفحه با طرح اولیه (`FolderBrowserView.kt`) تفاوت دارد.
  - **کار باقی‌مانده:** `PickerListing` اندازهٔ فایل‌های بدون پسوند شناخته‌شده را فقط در sort از نوع `LARGEST` می‌خواند؛ در sort پیش‌فرض `NAME` اندازه نمایش داده نمی‌شود. خواندن اندازه را روی IO و با تست sortهای مختلف کامل کنید. `StoragePickerScreen.kt` اکنون ۳۲۷ خط است.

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
- **الف‑۱ (گیت پذیرش دستگاهی پس از `v1.7.2` و فیکس مقصد `v1.7.3`):** با All files access فعال، افزودن دسته با مسیر `/storage/emulated/0/Pictures/a`؛ بستن کامل و باز کردن ← ادامه روی همان فایل؛ «مرور شد» + تغییر فایل (ابطال اثرانگشت) + Undo؛ «از اول تا اینجا» روی ۴۰ فایل + یک Undo؛ لنگر معکوس؛ انتقال به SD با فضای ناکافی ← خطای شفاف؛ قطع ناگهانی برنامه حین انتقال و پس از انتقال ← بازیابی و کارکرد Undo ماندگار؛ سوایپ فوری ویدیو با `FeedPlayerPool` و انتقال ویدیوی در حال پخش بدون قفل فایل؛ عملکرد `TransferService.onTimeout` روی اندروید ۱۵.
- **الف‑۲ (`v1.8.0` — پس از `S31b`) — تکمیل مجموعه نمونه و پس‌زمینه:** مجموعه نمونه اجباری (Motion Photo، PNG با `.jpg`، HTML با `.jpg`، MP4 بریده در ۷۰٪، MP4 با `moov` انتها و Fragmented، ۰ بایت رسانه‌ای + `.nomedia`، PDF رمزدار، HEIC، ZIP/DOCX سالم و بریده، فایل در حال دانلود) + فعال کردن Quick Scan خودکار (بدون کند کردن فید) + کارت خطای فید + مکث خودکار روی باتری کم/گرما.
- **الف‑۳ (`v1.9.0` — پس از `S39`):** هر ۷ مرتب‌سازی؛ ثبات `RANDOM` بعد از بستن/باز کردن؛ مرتب‌سازی حجم بدون فریز؛ زیرپوشه تاریخ + ویرایش/حذف دسته (بدون کلید یتیم) + Undo با پوشه از‌قبل‌موجود خالی (بماند) و ساخته‌شده (پاک شود)؛ فیلترهای حجم/رزولوشن/مدت/تاریخ.
- **الف‑۴ (دودآزمون APK ریلیز R8 — پس از `S47`):** پخش ویدیو/صوت، GIF متحرک، تامبنیل ZIP/7z/PDF، تغییر زبان و ۶ تم، آواتارها، سرویس انتقال با اعلان، فونت ۱٫۳× و TalkBack، گزارش «درباره».
