# ممیزی جاری سورس، آزمون و مستندات Android

> **مبنای کد:** `4a5823262a45180d89ef7613d6aaa2d5a0baee06` (شاخهٔ توسعهٔ اندروید، پیش از تغییر مستنداتی این گزارش). شمارها و اندازهٔ فایل‌ها snapshot هستند و با تغییر کد عوض می‌شوند.
>
> **محدوده:** ماژول‌های Android، کد و تست‌های Kotlin، workflowهای ساخت، guardهای مخزن، `README.md`، `ROADMAP.md`، `TODOLIST.md`، `CHANGELOG.md`، `docs/ARCHITECTURE.md`، سیاست نسخه‌گذاری و ممیزی تاریخی. گزارش قدیمی [`INDEPENDENT-AUDIT-FA.md`](INDEPENDENT-AUDIT-FA.md) عمداً دست‌نخورده است؛ آن گزارش snapshot commit `a682931…` است و معیار وضعیت امروز نیست.
>
> **منبع اجرایی backlog:** شرح کامل و ترتیب وابستگی‌های گام‌های S در [`../../TODOLIST.md`](../../TODOLIST.md) می‌ماند. این گزارش یافته‌های ممیزی و شکاف‌های دقیق را به آن متصل می‌کند؛ جایگزین معیار پذیرش هر گام نیست.

## جمع‌بندی

- ساختار فعلی هفت ماژول Gradle دارد: `:app` برای UI و اتصال‌های Android، و شش ماژول JVM برای مدل، Probe، Scan، Transfer، Controller و Store. گارد مرز ماژول‌ها نیز همین جدایی را در سورس کنترل می‌کند.
- در snapshot مبنا **۱۱۰ فایل Kotlin اصلی، ۴۵ فایل Kotlin تست و ۳۱۱ annotation از نوع `@Test`** وجود دارد. آزمون‌های Compose/Robolectric زیر `src/test` اجرا می‌شوند؛ پوشهٔ `androidTest` وجود ندارد، پس CI آزمون دستگاه واقعی یا emulator نیست.
- همهٔ فایل‌های Kotlin زیر سقف ۴۰۰ خط‌اند و baseline اندازه هیچ استثنای مسیری ندارد. نزدیک‌ترین فایل‌های اصلی به سقف: `FeedScreen.kt` با ۳۹۸، `TransferEngine.kt` با ۳۹۷ و `FeedOverlays.kt` با ۳۹۵ خط. این‌ها خطای فعلی نیستند، اما حاشیهٔ تغییر کمی دارند.
- اجرای محلی سه guard در این ممیزی موفق بود: `check-file-sizes.sh`، `check-module-boundaries.sh` و `check-backup-rules.py`. `git diff --check` نیز پاک بود.
- برای همان SHA مبنا، اجرای GitHub Actions با شناسهٔ [47675375694](https://github.com/afubb7066-max/testSortView/actions/runs/47675375694) موفق گزارش شده است: گاردها، `assembleDebug`، `testDebugUnitTest` و آپلود APK. این نتیجه فقط شاهد CI همان کد است؛ **پذیرش روی گوشی و نمونهٔ ویدیوی واقعی را ثابت نمی‌کند**.
- در محیط این ممیزی Java/Gradle و Gradle Wrapper مخزن در دسترس نیست؛ بنابراین تست Gradle دوباره به‌صورت محلی اجرا نشده است. برای تغییر مستندات این PR، CI همان مرجع اجرای build و JVM tests خواهد بود.
- بعد از همگام‌سازی checkboxهای S04/S05 با کد موجود، `TODOLIST.md` در این snapshot **۲۲ مورد انجام‌شده و ۴۳ مورد باز** دارد. گیت‌های دستگاهی/انتشار جدا از CI باز می‌مانند.

## موجودی و ساختار کد

### ماژول‌ها

| ماژول | مسئولیت مشاهده‌شده |
|---|---|
| `:app` | Compose UI، Android lifecycle/SAF، Bitmap/Media3، سرویس و آداپتورهای platform-specific |
| `:core:model` | مدل‌ها و تصمیم‌های خالص وضعیت/UI |
| `:core:probe` | شناسایی و بررسی ساختار فایل‌ها و منطق Probe قابل‌آزمون روی JVM |
| `:core:scan` | فهرست‌کردن/کش اسکن و منطق listing مستقل از Android |
| `:core:transfer` | صف و انتقال فایل با سیاست عدم رونویسی |
| `:core:controller` | کنترلرهای JVM و orchestration بدون وابستگی به `:app` |
| `:data:store` | prefs و ذخیره‌سازها/ماشین حالت‌های داده |

### اندازهٔ فایل‌ها و استخراج UI

- اندازه‌ها با `wc -l` در snapshot مبنا و حد guard برابر ۴۰۰ خط‌اند. فهرست فایل‌های نزدیک به سقف:
  - `FeedScreen.kt` ۳۹۸، `TransferEngine.kt` ۳۹۷، `FeedOverlays.kt` ۳۹۵؛
  - `ScanController.kt` ۳۸۷، `CategoryController.kt` ۳۸۲، `AndroidProbes.kt` ۳۷۹، `FeedController.kt` ۳۷۶؛
  - `CorruptFilesComponents.kt` ۳۶۹، `CorruptFilesScreen.kt` ۳۶۷، `PickerBrowsePage.kt` ۳۶۵، `IntegrityScanner.kt` ۳۶۵، `UndoController.kt` ۳۵۸.
- فایل‌های تست هم زیر همین حد هستند؛ نزدیک‌ترین نمونه‌ها `FeedControllerTest.kt` با ۳۹۷ و `ArchitectureBoundariesTest.kt` با ۳۸۸ خط‌اند. baseline خالی است، پس هر فایل جدید هم مستقیماً زیر سقف guard قرار دارد.
- **S04 انجام شده:** شیت ارسال در `ui/feed/FeedSendSheet.kt` جداست؛ تست Compose/Robolectric پیمایش هر ۳۰ دسته را می‌سنجد.
- **S05 انجام شده با نام‌گذاری متفاوت از طرح اولیه:** `FeedSettingsDialog` و `FeedSwipeGuideDialog` در `ui/feed/FeedDialogs.kt` استخراج شده‌اند؛ فایل مستقل `FeedSettingsDialog.kt` ساخته نشده است. این تغییر در سورس هست و build/JVM suite در CI مبنا سبز بوده است.
- **S06 هنوز انجام نشده:** `SortScreen.kt` خودش `LazyVerticalGrid` و بخش انتخاب را نگه می‌دارد؛ `ui/grid/SortGridContent.kt` و `GridSelectionController.kt` در سورس یافت نشدند. `S43` (استخراج `CategoryBar`) نیز باز است.
- **S40** هنوز backlog استخراج مسئولیت‌های باقی‌ماندهٔ Feed است؛ `FeedScreen.kt` با ۳۹۸ خط فقط دو خط زیر سقف قرار دارد.
- **S41 و S42 بخشی اجرا شده‌اند، اما معیار کاملشان باز است:** صفحهٔ حافظه‌ها در `PickerStoragesPage.kt`، مرورگر و breadcrumb در `PickerBrowsePage.kt`، chrome در `PickerChrome.kt` و دیالوگ‌ها در `PickerDialogs.kt` هستند؛ `StoragePickerScreen.kt` اکنون ۳۲۷ خط است. شکاف‌های دقیق در بخش «کارهای باز» آمده‌اند.

### انتقال فایل و دوام عملیات

- `TransferEngine` برای نام مقصد از رزرو یکتا و `CREATE_NEW` در مسیر کپی استفاده می‌کند؛ مسیر کپی با chunkها می‌نویسد، `force(true)` را best-effort فراخوانی می‌کند، اندازه را پیش از حذف مبدأ می‌سنجد و در خطا مقصد نیمه‌کاره را پاک می‌کند. در نتیجه، **پیش‌بررسی فضای آزاد وجود ندارد**، اما این به‌تنهایی شاهدی بر حذف مبدأ پیش از کپی موفق نیست.
- Undo فعلی در `UndoCoordinator` در حافظه نگه داشته می‌شود (حداکثر ۵۰ دور). `UndoJournal`، بازیابی بعد از crash و اعتبارسنجی ماندگار فایل مقصد هنوز در کد پیاده نشده‌اند.
- `TransferService` از نوع `dataSync` است، ولی `onTimeout(startId, fgsType)` ندارد. مسیر timeout/توقف امن Android 15 باید پیاده‌سازی و آزمایش شود.
- `AndroidPrefs` برای هر `load`/`save` از قفل درون‌پردازه استفاده می‌کند، اما read–merge–write یک تراکنش واحد نیست؛ نوشتن مستقیم با فایل موقت/rename و fallback کپی انجام می‌شود و `AtomicJsonStore` یا `force(true)` را به کار نمی‌گیرد. در `PickerSupport.rememberPickerPath` خواندن و نوشتن دو فراخوانی جدا هستند. این یک مورد سخت‌سازی/آزمون همزمانی است؛ ممیزی فعلی وقوع خرابی داده را ادعا نمی‌کند.
- قواعد backup guard فعلی اجرا شدند و موفق‌اند؛ backup در این snapshot «گاردِ در حال انجام» نیست. Undo journal باید همچنان طبق سیاست موجود از backup کنار گذاشته شود.

## تست‌ها، CI و اعتبار مستندات

### شواهد آزمون

- workflow اصلی `.github/workflows/build-apk.yml` روی push به `main`، pull request و اجرای دستی فعال است؛ JDK 17 و Gradle 8.10.2 می‌گیرد، guard حجم و backup را اجرا می‌کند، سپس `assembleDebug` و `testDebugUnitTest` را اجرا و APK را به‌صورت artifact بارگذاری می‌کند.
- workflow انتشار `.github/workflows/release-apk.yml` guard پشتیبان‌گیری، JVM tests، `assembleRelease` و بررسی PNGهای launcher را اجرا می‌کند، اما `check-file-sizes.sh` را اجرا نمی‌کند. guard حجم در Build APK/PR فعال است و اکنون سبز است؛ برای هم‌ترازی، اجرای همان guard در workflow انتشار کار باقی‌ماندهٔ کم‌ریسکی است.
- CI مستنداتی PR #37 و اجرای پس از merge در `main` هر دو موفق شدند (runهای [47676032529](https://github.com/afubb7066-max/testSortView/actions/runs/47676032529) و [47676139089](https://github.com/afubb7066-max/testSortView/actions/runs/47676139089)). اجرای پس از merge اخطارهای deprecation داد: چند Action نسخهٔ `v4` هنوز Node.js 20 را هدف می‌گیرند و `actions/setup-java@v4` دیگر به‌روزرسانی نمی‌شود. فعلاً build سبز است؛ مهاجرت کنترل‌شدهٔ نسخه‌های Action در هر دو workflow انتشار و Build، کار نگه‌داری باز است.
- در `ComposeUiRegressionTest.kt` سه آزمون Robolectric/Compose مشخص وجود دارد: پیمایش ۳۰ ردیف مرورگر، semantics و هدف ۴۸dp برای چهار دکمهٔ Feed rail، و پیمایش هر ۳۰ دسته در شیت ارسال. این‌ها آزمون JVM هستند، نه instrumentation/device tests.
- در snapshot جاری هیچ `androidTest` directory وجود ندارد. بنابراین معیارهای گوشی واقعیِ `ROADMAP.md` و پیوست‌های `[DEVICE]` در TODO هنوز وظیفهٔ کاربر/آزمون دستگاه‌اند.
- جست‌وجوی `TODO`/`FIXME`/`XXX`/`HACK` در فایل‌های Kotlin/Java این snapshot نتیجه‌ای نداشت. این فقط جست‌وجوی annotationهای متنی است و جای مرور backlog رسمی را نمی‌گیرد.

### مستندات

- `README.md`، `CHANGELOG.md` و `docs/VERSIONING.md` کاندید توسعهٔ Android را `versionName 1.6.5` / `versionCode 24` و آخرین tag را `v1.6.4` معرفی می‌کنند؛ می‌گویند این کاندید هنوز منتشر نشده و آزمون دستگاهی نشده است. این وضعیت با backlog جاری سازگار است.
- `TODOLIST.md` پیش از این ممیزی شمار قدیمی ۳۰۸ تست/۴۲ فایل را داشت و checkboxهای S04/S05 نیز با اجزای موجود در سورس همگام نبودند. همین PR شمار و وضعیت S04/S05 را اصلاح می‌کند؛ جزئیات S41/S42 همچنان به‌عنوان کار نیمه‌تمام علامت می‌مانند.
- `ROADMAP.md` هنوز ۶ معیار پذیرش/انتشار باز دارد؛ آن‌ها را نباید از سبز بودن CI نتیجه گرفت.
- `INDEPENDENT-AUDIT-FA.md` آرشیوی و مقید به SHA تاریخی `a682931…` است. نگه‌داشتن اعداد تاریخی آن اشکال ندارد، به شرط آنکه به‌عنوان وضعیت فعلی نقل نشود.

## کارهای باز و ترتیب پیشنهادی

### گیت‌های دستگاهی و انتشار

1. **`[DEVICE]` برای S48:** نمونهٔ ویدیوی گزارش‌شده یا گوشی واقعی در Quick و Deep بررسی نشده است؛ تا انجام آزمون، بهبود دقت میدانی تأییدشده نیست.
2. **انتشار S48 / S31a:** تصمیم کاربر، آزمون واقعی و سپس CI/نسخه‌بندی انتشار لازم است. `1.6.5 / 24` کاندید است؛ هیچ tag یا Release تازه‌ای از این ممیزی ساخته نمی‌شود.
3. **انتشار نسخه‌های بعدی:** `S18`، `S31b`، `S39` و `S47` وابسته به گام‌های محصول و آزمون دستگاهی خود هستند.

### ایمنی و دوام — کارهای با بیشترین اهمیت فنی

| مورد باز | شاهد در کد مبنا | اقدام باقیمانده | ردیابی |
|---|---|---|---|
| Undo پس از crash | `UndoCoordinator` درون‌حافظه‌ای؛ `UndoJournal` پیدا نشد | مدل/ماشین حالت write-ahead، اتصال به هر مرحلهٔ Transfer، recovery و تست قطع در هر وضعیت؛ اعتبارسنجی مقصد و پاکسازی فقط `createdDirs` خالی | `S11`–`S13` |
| timeout سرویس Android 15 | `TransferService` بدون `onTimeout`; Manifest نوع `dataSync` دارد | توقف کنترل‌شدهٔ صف/سرویس پیش از مهلت سیستم، حفظ مبدأ/مقصد نیمه‌کاره و تست منطق توقف | `S12b` |
| فضا و ارسال گروهی | `TransferEngine` پیش‌بررسی فضای آزاد ندارد؛ گزارش batch/result نیز وجود ندارد | بررسی ظرفیت مقصد بر اساس هم‌حافظه/بین‌حافظه‌ای روی IO، حاشیهٔ امن، نتیجهٔ هر فایل و Undo یک batch | `S15` |
| دوام prefs | `AndroidPrefs` قفل per-call دارد، نه تراکنش ترکیبی read/merge/write؛ بدون `AtomicJsonStore`/`fsync` | تعریف تراکنش به‌روزرسانی، پایداری نوشتن، بازیابی و تست همزمانی/خرابی؛ حفظ co-writerهای `recentPickerPaths` | backlog دوام prefs؛ هم‌راستا با R6 |

### شکاف‌های دقیق در پیاده‌سازی‌های جزئی

- **S41 — recents پس از SAF:** داشبورد `PickerStoragesPage` و حلقهٔ recent مسیرهای انتخابی داخل picker وجود دارد. `rememberPickerPath` در `StoragePickerScreen.performPick` صدا زده می‌شود؛ نتیجهٔ SAF در call siteهایی مثل `SetupSourceCard`/`SortControls` به `applySourceTreeUri` می‌رود و به این recorder وصل نیست. مانده: قراردادِ تبدیل URI به مسیر قابل‌ذخیره را مشخص کنید، نتیجه‌های مناسب SAF را در recent ring ثبت کنید و رفتار permission/URI نامعتبر را تست کنید.
- **S42 — اندازهٔ فایل‌های پسوندناشناخته:** browse، breadcrumb و dialogها استخراج شده‌اند؛ بااین‌حال `PickerListing` اندازهٔ فایل بدون پسوند شناخته‌شده را فقط وقتی `sort == LARGEST` می‌خواند. در مرتب‌سازی پیش‌فرض `NAME` مقدار `sizeBytes` برابر `-1` می‌ماند و `FileRow` چیزی برای نمایش ندارد. مانده: خواندن اندازه روی IO با سیاست کارایی روشن و تست برای sortهای مختلف.
- **S06 / S43:** استخراج grid و منطق انتخاب از `SortScreen.kt` و سپس `CategoryBar` انجام نشده است.
- **S40:** `FeedScreen.kt` ۳۹۸ خط است؛ استخراج مسئولیت‌های رسانه/پخش/ژست‌های باقی‌مانده را پیش از رشد بیشتر ادامه دهید.

### backlog محصول و کیفیت

- بازیابی نشست هر پوشه، موقعیت فید و جلوگیری از اسکن بی‌مورد در پوشه‌های بزرگ (`S07`–`S08` و backlog اسکن بزرگ).
- مخزن مستقل «مرور شد» با اثرانگشت فایل (`S09`) و UI/`FeedToolsSheet` (`S10`).
- انتخاب بازه‌ای، undo گروهی، ارسال batch و اتصال‌های Feed/Grid (`S14`، `S16`، `S17`؛ پس از پیش‌نیازها).
- `FeedPlayerPool` دو پخش‌کننده با آزادسازی امن پیش از انتقال (`S17b`).
- Quick Scan خودکار و lifecycle گرما/باتری (`S28`)، اتصال کامل نتایج خراب به Feed و ژورنال (`S30`).
- مرتب‌سازی، metadata، تاریخ/زیرپوشه، فیلتر کیفیت و UI آن‌ها (`S32`–`S38`).
- تنظیمات یکپارچه، accessibility و گزارش عیب‌یابی (`S46`)، بنچمارک ۲۰٬۰۰۰ فایل و بازبینی R8 (`S47`).
- «بازکردن با»: اکنون `SystemPlayer` از `ACTION_VIEW`/`FileProvider` و resolver سیستمی استفاده می‌کند؛ پیاده‌سازی اختصاصی برای فهرست برنامه‌های سازگار و انتخاب مقصد هنوز در backlog است.
- مقصد ساخت دسته: مسیر Feed quick-add ورودی مقصد دارد؛ مسیرهای ساخت سریع دیگر باید جداگانه مرور شوند تا پیش‌فرض ناخواسته یا مسیر بدون اعتبارسنجی نماند. این مورد درخواستِ ممیزی مسیرهاست، نه ادعای اثبات‌شدهٔ وجود یک مسیر خراب.
- تست‌های عملکرد/بازیابی اسکن، آزمون دستگاهی، و نگه‌داری TODO/مستندات همگام با سورس.

## نتیجه

زیرساخت ماژولار، guardها و CI برای build دیباگ/JVM tests شواهد مثبت و قابل‌تکرار دارند. از این شواهد نباید نتیجهٔ آزمون گوشی، انتشار امضاشده، دوام Undo بعد از crash یا پذیرش واقعی S48 گرفته شود. کارهای باز و وابستگی‌های محصولی به‌تفصیل در [`TODOLIST.md`](../../TODOLIST.md) باقی می‌مانند؛ تغییر این PR فقط ممیزی/ثبت وضعیت و اصلاح ردیابی مستندات است.
