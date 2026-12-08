# ممیزی جاری سورس، آزمون و مستندات Android

> **مبنای کد:** `fc1b944e9bc74cfef79092d03472238455441cd7` (اتصال write-ahead مربوط به S12 در PR #46؛ CI run `47797479860` سبز است؛ این ممیزی شمارها و اندازه‌های درخت S12 را ثبت می‌کند). snapshotهای S11 (`fcf24ed…`، run `47787619986`) و S10 (`b26ca6c…`، PR #45) تاریخی‌اند؛ `892222c9ccdecad7601cb52054f3824aef736440` مبنای S09 در PR #44 و `5f67b3dfab3886022657060993f371d4d1898724` مبنای PR #43 برای S08 بودند.
>
> **محدوده:** ماژول‌های Android، کد و تست‌های Kotlin، workflowهای ساخت، guardهای مخزن، `README.md`، `ROADMAP.md`، `TODOLIST.md`، `CHANGELOG.md`، `docs/ARCHITECTURE.md`، سیاست نسخه‌گذاری و ممیزی تاریخی. گزارش قدیمی [`INDEPENDENT-AUDIT-FA.md`](INDEPENDENT-AUDIT-FA.md) عمداً دست‌نخورده است؛ آن گزارش snapshot commit `a682931…` است و معیار وضعیت امروز نیست.
>
> **منبع اجرایی backlog:** شرح کامل و ترتیب وابستگی‌های گام‌های S در [`../../TODOLIST.md`](../../TODOLIST.md) می‌ماند. این گزارش یافته‌های ممیزی و شکاف‌های دقیق را به آن متصل می‌کند؛ جایگزین معیار پذیرش هر گام نیست.
> **یادداشت وضعیت جاری:** این گزارش snapshot تاریخیِ مبنای بالا را ممیزی می‌کند، نه درخت فعلی. هر اشارهٔ آن به نسخه یا آخرین tag مربوط به همان snapshot است؛ وضعیت جاری کاندید، tag و Release در [`../VERSIONING.md`](../VERSIONING.md) ثبت می‌شود.

## جمع‌بندی

- ساختار فعلی هفت ماژول Gradle دارد: `:app` برای UI و اتصال‌های Android، و شش ماژول JVM برای مدل، Probe، Scan، Transfer، Controller و Store. گارد مرز ماژول‌ها نیز همین جدایی را در سورس کنترل می‌کند.
- در هفت ماژول runtime، **۱۲۳ فایل Kotlin اصلی** وجود دارد؛ `android/buildSrc` یک فایل Kotlin دیگر دارد. زیر `src/test` تعداد **۵۵ فایل Kotlin** هست: ۵۳ فایل دست‌کم یک `@Test` دارند و دو فایل صرفاً helper هستند؛ مجموع annotationهای `@Test` برابر **۳۶۱** است. آزمون‌های Compose/Robolectric زیر `src/test` اجرا می‌شوند؛ پوشهٔ `androidTest` وجود ندارد، پس CI آزمون دستگاه واقعی یا emulator نیست.
- همهٔ فایل‌های Kotlin زیر سقف ۴۰۰ خط‌اند و baseline اندازه هیچ استثنای مسیری ندارد. فایل‌های اصلی نزدیک به سقف: `FeedScreen.kt` با ۳۹۸، `ScanController.kt` با ۳۸۷، `CategoryController.kt` با ۳۸۲ و `AndroidProbes.kt` با ۳۷۹ خط. `TransferEngine.kt` با استخراج callback ژورنال به ۳۷۶ خط رسیده است. استخراج `FeedToolsSheet` و ریل به فایل‌های جداگانه، `FeedScreen.kt` را زیر سقف نگه داشته است.
- اجرای محلی سه guard در این ممیزی موفق بود: `check-file-sizes.sh`، `check-module-boundaries.sh` و `check-backup-rules.py`. `git diff --check` نیز پاک بود.
- برای snapshot قبلی، اجرای GitHub Actions پس از merge با شناسهٔ [47676406836](https://github.com/afubb7066-max/testSortView/actions/runs/47676406836) موفق بود: guardهای حجم/backup، `assembleDebug`، `testDebugUnitTest` و آپلود APK. Runner اخطارهای deprecation مربوط به Node.js 20 و `actions/setup-java@v4` داد؛ مهاجرت Actionها باقی است. این نتیجه **پذیرش روی گوشی و نمونهٔ ویدیوی واقعی را ثابت نمی‌کند**.
- PR #40، که import محدودشدهٔ مجموعهٔ دسته را افزود، در اجرای [47697758741](https://github.com/afubb7066-max/testSortView/actions/runs/47697758741) guardهای حجم/backup، `assembleDebug`، `testDebugUnitTest` و آپلود APK را با موفقیت گذراند.
- PR #41، که S06 را تکمیل کرد، در اجرای [47700380419](https://github.com/afubb7066-max/testSortView/actions/runs/47700380419) guardهای حجم/backup، `assembleDebug`، `testDebugUnitTest` و آپلود APK را با موفقیت گذراند.
- برای S07، PR #42 در اجرای [47702908405](https://github.com/afubb7066-max/testSortView/actions/runs/47702908405) guardهای حجم/backup، `assembleDebug`، `testDebugUnitTest` و آپلود APK را با موفقیت گذراند.
- پیاده‌سازی S08 در PR #43، run [47704239971](https://github.com/afubb7066-max/testSortView/actions/runs/47704239971)، guardهای حجم/backup، `assembleDebug`، `testDebugUnitTest` و آپلود APK را با موفقیت گذراند. این CI آزمون JVM است و **گوشی یا emulator را نمی‌آزماید**.
- پیاده‌سازی و تست‌های S09 در PR #44، run [47705990781](https://github.com/afubb7066-max/testSortView/actions/runs/47705990781)، guardهای حجم/backup، `assembleDebug`، `testDebugUnitTest` و آپلود APK را با موفقیت گذراند؛ هشت تست جدید JVM نیز در همین suite اجرا شدند.
- پیاده‌سازی S10 در PR #45، run [47785661949](https://github.com/afubb7066-max/testSortView/actions/runs/47785661949)، guardهای حجم/backup، `assembleDebug`، `testDebugUnitTest` و آپلود APK را با موفقیت گذراند؛ تست Compose و تست‌های coordinator/store جدید نیز اجرا شدند.
- مدل و store مربوط به S11 در PR #46، run [47787619986](https://github.com/afubb7066-max/testSortView/actions/runs/47787619986)، guardهای حجم/backup، `assembleDebug`، `testDebugUnitTest` و آپلود APK را با موفقیت گذراند؛ شش تست `UndoJournalStoreTest` نیز اجرا شدند.
- اتصال write-ahead مربوط به S12 در PR #46، run [47797479860](https://github.com/afubb7066-max/testSortView/actions/runs/47797479860)، guardهای حجم/backup، `assembleDebug`، `testDebugUnitTest` و آپلود APK را با موفقیت گذراند؛ تست‌های جدید coordinator/controller/engine نیز در suite اجرا شدند.
- در این workspace Java و Gradle Wrapper مخزن در دسترس نبود؛ بنابراین Gradle محلی اجرا نشد. اعتبارسنجی build/JVM برای S09–S12 از CIهای سبز بالا می‌آید.
- پس از تکمیل S12، `TODOLIST.md` در این snapshot **۳۰ مورد انجام‌شده و ۴۳ مورد باز** دارد. گیت‌های دستگاهی/انتشار جدا از CI باز می‌مانند.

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

### توزیع کد و تست‌ها برحسب ماژول

| ماژول runtime | فایل Kotlin اصلی | فایل زیر `src/test` | annotation `@Test` |
|---|---:|---:|---:|
| `:app` | ۶۲ | ۱۱ | ۶۲ |
| `:core:model` | ۱۳ | ۷ | ۶۵ |
| `:core:probe` | ۱۵ | ۸ | ۴۳ |
| `:core:scan` | ۳ | ۳ | ۳۶ |
| `:core:transfer` | ۵ | ۲ | ۱۱ |
| `:core:controller` | ۱۲ | ۹ | ۶۹ |
| `:data:store` | ۱۳ | ۱۵ | ۷۵ |
| **مجموع هفت ماژول** | **۱۲۳** | **۵۵** | **۳۶۱** |

`android/buildSrc` یک فایل Kotlin اصلی دیگر دارد و در جمع runtime نیست. از ۵۵ فایل تست، ۵۳ تا annotation آزمون دارند و دو فایل helper (`MountedRootValidator.kt` و `ProbeTestFixtures.kt`) هستند. این شمارش، **تعداد پوشش کد یا تعداد مسیرهای آزموده‌شده نیست**؛ پروژه فعلاً JaCoCo/Kover یا گزارش coverage ندارد.

### اندازهٔ فایل‌ها و استخراج UI

- اندازه‌ها با `wc -l` در snapshot مبنا و حد guard برابر ۴۰۰ خط‌اند. فهرست فایل‌های نزدیک به سقف:
  - `FeedScreen.kt` ۳۹۸، `ScanController.kt` ۳۸۷، `CategoryController.kt` ۳۸۲، `AndroidProbes.kt` ۳۷۹؛
  - `TransferEngine.kt` و `FeedController.kt` هرکدام ۳۷۶، `UndoController.kt` ۳۷۱؛
  - `CorruptFilesComponents.kt` ۳۶۹، `CorruptFilesScreen.kt` ۳۶۷، `PickerBrowsePage.kt` و `IntegrityScanner.kt` هرکدام ۳۶۵.
- فایل‌های تست هم زیر همین حد هستند؛ نزدیک‌ترین نمونه‌ها `FeedControllerTest.kt` با ۳۹۷ و `ArchitectureBoundariesTest.kt` با ۳۸۸ خط‌اند. baseline خالی است، پس هر فایل جدید هم مستقیماً زیر سقف guard قرار دارد.
- **S04 انجام شده:** شیت ارسال در `ui/feed/FeedSendSheet.kt` جداست؛ تست Compose/Robolectric پیمایش هر ۳۰ دسته را می‌سنجد.
- **S05 انجام شده با نام‌گذاری متفاوت از طرح اولیه:** `FeedSettingsDialog` و `FeedSwipeGuideDialog` در `ui/feed/FeedDialogs.kt` استخراج شده‌اند؛ فایل مستقل `FeedSettingsDialog.kt` ساخته نشده است. این تغییر در سورس هست و build/JVM suite در CI مبنا سبز بوده است.
- **S06 انجام شد:** گرید و نوار انتخاب در `ui/grid/SortGridContent.kt` و گذارهای انتخاب در `GridSelectionController.kt` هستند؛ `SortScreen.kt` اکنون ۲۹۴ خط دارد. `config/file-size-baseline.txt` خالی مانده و استثنایی لازم نبود.
- **S07 انجام شد:** `FolderSessionStore` در `:data:store` هر پوشه را در JSON مستقل با کلید SHA-256 حجم/مسیر نگه می‌دارد و سقف LRU آن ۳۰ نشست است؛ فایل اصلی ۲۵۶ خط و تست آن ۱۲۱ خط است. `reviewed` جدا می‌ماند.
- **S08 انجام شد:** `FeedSessionCoordinator` نشست را هنگام bootstrap و انتخاب پوشه باز می‌کند، `FeedPagerEffects` موقعیت settled را با debounce ۵۰۰ms ذخیره می‌کند و در `ON_STOP` قبل از flush، موقعیت جاری را ثبت می‌کند. بازیابی مسیر را به ایندکس clamped ترجیح می‌دهد؛ تست‌های JVM debounce، flush، جابه‌جایی پوشه و انتخاب ایندکس را می‌سنجند. `FeedScreen.kt` با استخراج effects به ۳۹۱ خط کاهش یافته است.
- **S09 انجام شد:** `ReviewedStore` در `:data:store` برای هر folder key، TSV مستقل و بیرون از نشست ذخیره می‌کند؛ ردیف‌ها `{path, size, mtime}` هستند (path با Base64 امن برای tab/newline) و ترتیب آن‌ها LRU را نگه می‌دارد. `mark`/`unmark`/`clear`/`pruneMissing` و lookup دسترسی-مرتب‌شده وجود دارد؛ تغییرها ۵۰۰ms debounce و atomic replace می‌شوند، سقف ۵۰٬۰۰۰ رکورد است، و مقایسهٔ fingerprint برای صفحهٔ settled انجام می‌شود. هشت تست پایهٔ JVM، از جمله debounce واقعی، LRU پس از reopen، cap و ۲۰٬۰۰۰ lookup؛ `ReviewedStore.kt` اکنون ۳۰۶ خط و تست آن ۲۷۱ خط است.
- **S10 انجام شد:** `FeedReviewedCoordinator` store همان پوشه را باز می‌کند و هنگام بازشدن فقط snapshot مسیرها/count را می‌گیرد؛ fingerprint فایل نشان‌دار فقط با settled شدن صفحه و روی IO بررسی می‌شود. فید نشان معتبر مرورشده را پنهان می‌کند مگر آنکه سوییچ نمایش روشن باشد؛ تغییر نشان با Snackbar Undo، ریل پنج‌عملی، شمارنده/سوییچ/پاک‌کردن تأییدشده و placeholderهای `FeedToolsSheet` به UI وصل‌اند. تست‌های JVM coordinator، store snapshot و Compose/Robolectric رگرسیون‌ها را پوشش می‌دهند؛ CI PR #45 سبز است.
- **S11 انجام شد:** `UndoJournalModels.kt` (۱۳۷ خط) مدل دور/ورودی، strategyهای Copy/Rename و guard ماشین حالت مستقل هر فایل را تعریف می‌کند؛ در S12 حالت اولیهٔ `UNDECIDED` تا انتخاب مسیر فیزیکی به کار می‌رود. اثرانگشت‌های source/destination از نوع `{size, mtime}` و `createdDirs` نیز در مدل هستند. `UndoJournalStore.kt` (۱۹۹ خط) روی `AtomicJsonStore` فایل `filesDir/undo_journal.json` را write-through به‌روزرسانی می‌کند و دورهای خارج از retention هفت‌روزه یا مازاد بر ۲۰ دور را حذف می‌کند؛ فایل خراب طبق قرارداد `AtomicJsonStore` قرنطینه می‌شود. شش تست JVM transitionها، استقلال entryها، persistence/schema، retention، duplicate/idempotency و corrupt recovery را پوشش می‌دهند؛ CI run `47787619986` سبز بود.
- **S12 انجام شد:** `UndoJournalCoordinator.kt` (۱۳۰ خط) milestoneهای مدل callback را به Store نگاشت می‌کند؛ `TransferEngine` با checkpoint synchronous روی IO، `PREPARED` را پیش از `doMove` می‌نویسد و مسیر Copy (`COPYING → VERIFIED → SOURCE_REMOVED → COMMITTED`) یا مسیر بدون‌کپی (`RENAME_PREPARED → RENAMED → COMMITTED`) را ثبت می‌کند. `UndoController` ticketهای یکتا می‌دهد و enqueueهای همان batch باز را به یک `roundId` وصل می‌کند؛ `AppGraph` Store/coordinator را به engine و controller وصل می‌کند. تست‌های جدید coordinator، ticket-grouping و engine (از جمله cross-volume copy و failure injection) در CI run `47797479860` پاس شدند. ثبت پس از حذف مبدأ best-effort است تا خطای Journal مقصد را حذف نکند؛ S13 recovery/startup/Undo validation هنوز انجام نشده است.
- **S43** (استخراج `CategoryBar`) همچنان باز است.
- **S40** هنوز backlog استخراج مسئولیت‌های رسانه/پخش/ژست‌های باقی‌ماندهٔ Feed است؛ `FeedScreen.kt` اکنون ۳۹۸ خط است و همچنان نباید رشد کند.
- **S41 و S42 بخشی اجرا شده‌اند، اما معیار کاملشان باز است:** صفحهٔ حافظه‌ها در `PickerStoragesPage.kt`، مرورگر و breadcrumb در `PickerBrowsePage.kt`، chrome در `PickerChrome.kt` و دیالوگ‌ها در `PickerDialogs.kt` هستند؛ `StoragePickerScreen.kt` اکنون ۳۲۷ خط است. شکاف‌های دقیق در بخش «کارهای باز» آمده‌اند.

### انتقال فایل و دوام عملیات

- `TransferEngine` مسیرهای hardlink → rename در همان volume → کپی انحصاری `CREATE_NEW` را اجرا می‌کند؛ کپی با chunk، `force(true)` best-effort و **برابری طول فایل** پیش از حذف مبدأ کنترل می‌شود. در مسیرهای اپ، S12 از `UndoController` ticket می‌گیرد و `PREPARED` را قبل از `doMove` write-through ثبت می‌کند؛ مسیر Copy پیش از نوشتن `COPYING`، پیش از حذف مبدأ `VERIFIED` و پس از حذف `SOURCE_REMOVED`/`COMMITTED` را ثبت می‌کند. مسیر کپی همچنان به نام نهایی می‌نویسد و اگر پردازه وسط کپی کشته شود، `catch` اجرا نشده و مقصد ناقص می‌تواند بماند؛ mtime/size نیز hash یا تغییر هم‌زمان با همان اندازه را تشخیص نمی‌دهد. اگر crash پس از حذف مبدأ و پیش از checkpoint بعدی رخ دهد، آخرین durable state (`VERIFIED`) در journal باقی می‌ماند، اما چون S13 recovery هنوز پیاده نشده، Undo درون‌حافظه‌ای از دست می‌رود و startup آن را بازیابی نمی‌کند. خطای checkpoint پس از حذف مبدأ مقصد را پاک نمی‌کند؛ recovery امن و مقابله با writer هم‌زمان همچنان باز است.
- **ریسک race در ایمنی مقصد، نه overwrite مشاهده‌شده:** `reservedDestinations` فقط داخل همان engine رقابت workerها را هماهنگ می‌کند؛ copy با `CREATE_NEW` نام را هنگام بازکردن انحصاری می‌گیرد، اما فایل مقصد را با نام نهایی می‌سازد و قفل writer بیرونی ندارد. در hardlink، بعد از `createLink` فقط طول مقصد/مبدأ مقایسه می‌شود و پیش از حذف مبدأ هویت inode دوباره بررسی نمی‌شود؛ در rename، placeholder با `createFile` claim و سپس با `REPLACE_EXISTING` جابه‌جا می‌شود. Undo نیز `uniqueDestination` را از existence check می‌سازد و بعد `File.renameTo` می‌زند. writer بیرونی که میان این مراحل فایل را تغییر/جایگزین کند ممکن است از بررسی‌های فعلی عبور کند؛ رفتار دقیق rename به filesystem وابسته است. تست‌ها collision هم‌زمان از process دیگر را اجرا نمی‌کنند.
- `UndoController` در `:core/controller` pipeline ارسال/Undo را اجرا می‌کند؛ جفت‌های مبدأ/مقصد در `UndoCoordinator` از `:data:store` همچنان در حافظه و حداکثر ۵۰ دور نگه داشته می‌شوند. S12 با ticketهای یکتا، `UndoJournalCoordinator` و wiring در `AppGraph` انتقال‌های enqueueشده را به `UndoJournalStore` وصل کرده و milestoneهای Copy/rename را write-through ثبت می‌کند. این اتصال هنوز startup recovery یا بازیابی stack Undo پس از crash ندارد؛ اعتبارسنجی مقصد پیش از Undo و پاکسازی فقط `createdDirs` خالی نیز به S13 تعلق دارد. `TransferCoordinator.completedBacklog` جفت‌های تمام‌شدهٔ بدون UI collector را به ۱۰۲۴ مورد محدود می‌کند؛ enqueue بی‌سقف دارد و برای batch بزرگ‌تر، تکمیل‌های قدیمی ممکن است دیگر قابل reconcile/undo نباشند. تست batch بزرگ‌تر از cap و failureهای انتقال نیز باقی است.
- `TransferService` از نوع `dataSync` است، ولی هیچ callback `onTimeout` ندارد. محدودیت Android 15 و توقف کنترل‌شده، حفظ/پاک‌سازی مقصد نیمه‌کاره و ادامه/بازیابی صف باید با تست مناسب پیاده شود؛ آزمون فعلی این lifecycle را اجرا نمی‌کند.
- `AndroidPrefs` برای هر `load` و `save` قفل جداگانه دارد، نه یک قفل روی تراکنش read–merge–write. `FeedController.saveFeedPrefs` برای هر تغییر IO job جدا می‌سازد؛ `PickerSupport.rememberPickerPath` نیز read/merge/save جدا دارد. interleaving می‌تواند recent یا فیلد Feed جدید را با snapshot قدیمی overwrite کند؛ تست‌ها این merge را فقط با fake می‌سنجند. `save` خطا را بی‌صدا می‌بلعد، fsync ندارد و فایل خراب را قرنطینه نمی‌کند؛ تست «corrupt JSON» فقط failure پارسر را آزمایش می‌کند.
- ریسک ذخیره‌سازی به `android_prefs.json` محدود نیست: `AppSettings.saveConfig` برای هر تغییر `Dispatchers.IO` job مستقل می‌سازد و `AppConfigStore.save` از temp ثابت `config.json.tmp` بدون lock استفاده می‌کند؛ job قدیمی‌تر می‌تواند دیرتر بنویسد، و fallback ابتدا فایل سالم قبلی را delete می‌کند و سپس rename دوم را امتحان می‌کند. نوشتن/rename error بلعیده می‌شود. `AppConfigStore.load` نیز JSON معتبرِ غیر-object را به `{}` تبدیل می‌کند، بی‌آنکه فایل را قرنطینه کند. اقدام: serial writer برای سازگاری config، fallback بدون حذف نسخهٔ سالم، error reporting و real-store tests برای ordering/IO/corruption؛ برای prefs، API transaction واحد و recovery با `*.corrupt`.
- گارد backup exclusions تعریف‌شده را می‌سنجد، نه فهرست همهٔ فایل‌های runtime. Undo journal باید همچنان از backup کنار گذاشته شود؛ هدف ماندگاری scan cache در `noBackupFilesDir` و cacheهای probe/thumbnail در `cacheDir` است.

## اسکن، cache و I/O در رابط

- **رفتار تأییدشده:** `FolderScanner` در recursive mode هر زیرپوشه‌ای را که نامش در `HEAVY_DIRS` است رد می‌کند؛ از جمله هر `Android/` و هر `cache/`، نه فقط `Android/data`/`obb`. بنابراین `Android/media` و پوشه‌های کاربری با نام‌های عام cache نیز از listing بازگشتی حذف می‌شوند؛ فایل حذف یا تغییر داده نمی‌شود. **ریسک/تصمیم محصولی:** کاربر ممکن است نتواند از آن مسیرها فایل انتخاب و sort کند؛ این سیاست شاید عمدی باشد و باید شفاف شود. **شکاف تست:** `FolderScannerTest` فقط `.thumbnails` را برای skip می‌آزماید، نه `Android/media`/`cache` یا case variants.
- **ریسک استاتیک:** همان اسکنر دایرکتوری را با `File.isDirectory` تشخیص می‌دهد و برای symlinkها visited-set/canonical-root guard ندارد؛ `isDirectory` لینک را دنبال می‌کند. لینک به والد یا بیرون از پوشهٔ انتخابی می‌تواند traversal تکراری/چرخه‌ای یا خارج از محدوده بسازد. **شکاف آزمون:** `FolderScannerTest` symlink cycle/escape را نمی‌سازد؛ قابلیت/رفتار روی volume واقعی Android نیز بررسی نشده است.
- **رفتار/ریسک تازگی:** همگام‌سازی `ON_RESUME` در `ScanController` فقط `Paths.topLevelFingerprint` ریشه را می‌سنجد؛ تغییر یک فایل در زیرپوشهٔ موجود، وقتی نام top-level عوض نشده، rescan را فعال نمی‌کند. کش سرد `ScanCache` گسترده‌تر است ولی stamp را فقط برای ریشه و والد فایل‌های داخل listing ذخیره می‌کند؛ دایرکتوری خالی یا پوشه‌ای که همهٔ فایل‌هایش با فیلتر حذف شده‌اند stamp ندارد، پس افزودن فایل به آن ممکن است کش را fresh نشان دهد. stamp نام‌محور همچنین جابه‌جایی file↔directory با نام یکسان را نمی‌بیند. **شکاف تست:** `ScanCacheTest` add/remove/rename ریشه و تغییر داخل زیرپوشهٔ stamp‌شده را می‌آزماید؛ افزودن فایل داخل زیرپوشهٔ خالی/filtered یا type-swap را نه. `ScanControllerTest` برای resume فقط افزودن top-level را می‌سنجد.
- **محدودیت cache:** کلید `ProbeCache` شامل `volumeId|canonicalPath|size|mtime|probeVersion|depth` و thumbnail شامل `canonicalPath|mtime|size|requestedPx|android-v1` است؛ هیچ‌کدام fingerprint محتوای فایل نیستند. بازنویسی همان مسیر با اندازه و mtime یکسان/هم‌دقت می‌تواند نتیجه یا thumbnail قبلی را بازاستفاده کند. `FileProbe`/`IntegrityScanner` نیز تازگی را با size/mtime قبل/بعد می‌سنجند. **این خرابی مشاهده‌شده نیست. شکاف تست:** `ProbeCacheTest` تغییر path/size/mtime/depth/version را می‌آزماید، نه payload متفاوت با همان size/mtime؛ تست مستقیم برای کلید/invalidations دیسکی thumbnail پیدا نشد (آزمون clear-cache controller موضوع دیگری است).
- مسیرهای معمول اسکن/لیست/اندازهٔ Feed عموماً به `Dispatchers.IO` رفته‌اند، اما چند stat/path resolution هنوز از callbackهای UI فراخوانی می‌شود: `SortViewModel.openPreview` در `FeedPages`/`SortScreen` روی `File.isFile` می‌زند؛ `FeedController.sendPathToCategory` هنگام tap همین کار را می‌کند؛ `CategoryController.applyCategoryFolderPath` و `AppSettings.applySourceFolderPath` نوع مسیر را هم‌زمان چک می‌کنند. `AndroidStorageDestinationValidator.isValidDestination` نیز canonical/exists/isDirectory/canWrite و بارگذاری volume را synchronously انجام می‌دهد و از submit/quick-add/tap صدا زده می‌شود؛ `resolveLocalTreeUri` در callback SAF نیز کشف volume و بررسی directory را روی همان thread انجام می‌دهد. علاوه بر آن، `UndoController.doEnqueue` در حلقهٔ batch به‌ازای هر منبع `Paths.samePath` (canonical-path comparison) انجام می‌دهد و در wiring تولیدی روی `viewModelScope` است. این‌ها نقض/ریسک مشخص R5 برای FUSE/SD و انتخاب‌های بزرگ‌اند، نه اثبات لگ مشاهده‌شده. انتقال این بررسی‌ها به IO با نتیجهٔ برگشتی امن و تست StrictMode/دستگاه لازم است.
- مثبت: `ScanCache` و `PickerListing.list` در picker روی IO اجرا می‌شوند، اندازهٔ Feed با `produceState + Dispatchers.IO` خوانده می‌شود، `VideoPane`/`AudioPane` پخش‌کننده را در `DisposableEffect` آزاد می‌کنند و PDF با Mutex ترتیب render/close را حفظ می‌کند. بااین‌حال برای lifecycle پخش، پیش‌نمایش PDF، permission و volume واقعی آزمون دستگاهی وجود ندارد.

## واردکردن مجموعهٔ دسته‌ها از SAF

- **رفتار جاری تأییدشده:** picker همچنان `OpenDocument` را با MIME برابر `*/*` باز می‌کند. callback به `CategorySetController` می‌رسد؛ controller اکنون import و بررسی مقصدهای دستهٔ واردشده را در `ioDispatcher` (در wiring تولیدی `Dispatchers.IO`) اجرا می‌کند، وضعیت «در حال import» می‌دهد و نتیجه را با دسته‌های جاری ادغام می‌کند تا تغییرات UI حین خواندن overwrite نشوند. `CategorySets.importFrom` stream را از `ContentResolver` می‌گیرد و با `use` می‌بندد. `CategorySetStore.importSet` حداکثر **۱٬۰۴۸٬۵۷۶ بایت** می‌خواند (حد دقیق پذیرفته می‌شود؛ برای تشخیص اضافه فقط یک بایت sentinel می‌خواند)، سپس JSON را parse می‌کند و پیش از normalization حداکثر **۱۰٬۰۰۰ عضو خام `categories`** را می‌پذیرد. عبور از هر سقف از مسیر خطای import به UI می‌رسد.
- **محدودیت باقی‌مانده، نه خرابی مشاهده‌شده:** این سقف‌ها روی SAF import است؛ `parseSet` برای فایل‌های مجموعهٔ محلی و save/export محدودیت متناظر ندارد، پس یک export خیلی بزرگ ممکن است دوباره import نشود. سقف byte مصرف ورودی را محدود می‌کند، اما parser همچنان JSON tree می‌سازد؛ OOM/ANR واقعی مشاهده نشده و حذف کامل ریسک حافظه ادعا نمی‌شود.
- **پوشش و شکاف آزمون:** `CategorySetStoreImportTest` حد دقیق/یک‌بایت بیش‌ازحد و حد/بیش‌ازحد تعداد entry (از جمله تکراری‌های خام) را می‌آزماید؛ `CategorySetControllerTest` اجرای کار روی dispatcher IO و حفظ تغییر دسته حین خواندن را می‌سنجد. `CategorySetsImportTest` با Robolectric و `ShadowContentResolver` مسیر adapter را برای URI محتوایی، بستن stream و انتشار خطای سقف می‌آزماید. این **DocumentsProvider واقعی، system picker/grant یا آزمون گوشی/emulator نیست**؛ بررسی end-to-end روی Android واقعی همچنان در backlog آزمون Android است.

## مجوزها، backup و مرزهای اشتراک‌گذاری

- `AndroidManifest.xml` از `allowBackup="true"` استفاده می‌کند و قواعد فعلی exclusion-only هستند. `SortViewApp` فایل `filesDir/crash_log.txt` را برای stack traceها می‌نویسد؛ این نام در هیچ‌یک از دو XML backup و در `EXPECTED_EXCLUDES` گارد نیست، بنابراین از backup دامنهٔ `file` مستثنا نشده است. `IntegrityIgnoreStore` نیز `filesDir/integrity_ignore.json` حاوی امضاهای `canonicalPath|size|mtime` می‌نویسد و در exclusions نیست؛ این ممکن است عمدی باشد، ولی سیاست حفظ pathهای حساس باید روشن شود. `config.json`/`android_prefs.json` هم مسیر پوشه‌ها دارند و عمداً در backup باقی‌اند. برای crash log، تصمیم باز cloud/device transfer است؛ اگر باید محلی بماند هر دو XML و guard را هماهنگ و policy test اضافه کنید.
- مرز componentها در manifest محدود است: `MainActivity` تنها Activity صادرشده و launcher است؛ `FileProvider` و `TransferService` هر دو `exported=false` هستند. بااین‌حال `file_paths.xml` هم `root-path path="."` و هم `external-path path="."` تعریف می‌کند. مسیر فعلی `SystemPlayer` فقط فایل انتخاب‌شدهٔ کاربر را با read grant به `ACTION_VIEW` می‌دهد؛ افشای داده از این مسیر اثبات نشده، اما دامنهٔ مجاز provider بسیار گسترده است و هر API share تازه باید محدود/بازبینی شود.
- `TreeUriResolver.resolveWith` `relativePath` را با `File(root, rel).canonicalFile` resolve می‌کند، اما بعد از canonical شدن تضمین نمی‌کند مقصد هنوز زیر volume root است؛ `splitTreeDocumentId` نیز `..` را رد نمی‌کند. authority در `resolve` به DocumentsProvider سیستم محدود و URI از انتخاب کاربر می‌آید، پس این گزارش exploit خارجی ادعا نمی‌کند؛ بااین‌حال confinement و تست IDهای traversal لازم است.
- `resolveLocalTreeUri` برای هر انتخاب، grant پایدار READ+WRITE می‌گیرد و هیچ‌وقت آن را release نمی‌کند، درحالی‌که پس از تبدیل URI به File عملیات با `java.io.File` انجام می‌شود و به آن grant ارجاع نمی‌دهد. انتخاب‌های مکرر می‌توانند مجوزهای بی‌استفاده انباشته کنند؛ ضرورت نگه‌داشتن grant و پاک‌سازی/عدم‌اخذ آن را تعیین و تست کنید.
- SAF در این نسخه **جایگزین مجوز فایل نیست**: `MainActivity` بدون `MANAGE_EXTERNAL_STORAGE` (API 30+) وارد رابط اصلی نمی‌شود؛ `OpenDocumentTree` فقط مسیر محلی را برای File-based engine انتخاب می‌کند. بنابراین SAF فعلی، fallback دسترسیِ قابل‌استفاده در سیاست Google Play نیست؛ `ROADMAP.md` محدودیت مجوز ویژه را ثبت کرده و مقصد عمومی هنوز انتخاب نشده است. پیش از هدف‌گیری Play باید معماری دسترسی مبتنی بر `ContentResolver`/SAF و سیاست انتشار جداگانه تصمیم‌گیری شود؛ این ممیزی درباره sideload ادعای ردشدن نمی‌کند.

## تست‌ها، CI و اعتبار مستندات

### شواهد آزمون

- workflow اصلی `.github/workflows/build-apk.yml` روی push به `main`، pull request و اجرای دستی فعال است؛ JDK 17 و Gradle 8.10.2 می‌گیرد، guard حجم و backup را اجرا می‌کند، سپس `assembleDebug` و `testDebugUnitTest` را اجرا و APK را به‌صورت artifact بارگذاری می‌کند.
- workflow انتشار `.github/workflows/release-apk.yml` guard پشتیبان‌گیری، JVM tests، `assembleRelease` و بررسی PNGهای launcher را اجرا می‌کند، اما `check-file-sizes.sh` را اجرا نمی‌کند. PR CI فقط `assembleDebug` می‌سازد؛ Release/R8 بیلد در PR اجرا نمی‌شود. guard حجم در Build APK/PR فعال و سبز است؛ برای هم‌ترازی، همان guard را به workflow انتشار اضافه کنید.
- هیچ‌یک از workflowها task واقعی `lint` را اجرا نمی‌کند. گام `Report release lint findings` فقط در شکست، `scripts/report-android-lint.py` را اجرا می‌کند؛ این اسکریپت گزارش‌گر است نه lint task. همچنین هیچ plugin/reportی از JaCoCo/Kover و هیچ تنظیم `dependabot.yml`/اسکن زمان‌بندی‌شدهٔ dependency در این checkout پیدا نشد. پس CI فعلی build و آزمون JVM را ثابت می‌کند، نه lint-clean، پوشش درصدی یا ارزیابی دوره‌ای dependencyها.
- اجرای جاری برای کد مبنا در PR #40، [run 47697758741](https://github.com/afubb7066-max/testSortView/actions/runs/47697758741)، موفق بود؛ guardها، `assembleDebug`، `testDebugUnitTest` و آپلود APK پاس شدند. اخطارهای Node.js 20 / `actions/setup-java@v4` هنوز باقی‌اند؛ این CI پذیرش runtime روی دستگاه را ثابت نمی‌کند.
- شکاف تست انتقال: `:core:transfer` دو فایل تست/۱۱ annotation دارد؛ تست‌های قبلی انتقال موفق، عدم رونویسی، batch ۱۲۰، مقصد نامعتبر، progress/backlog و **لغو jobهای صف‌شده** را می‌سنجند. S12 یک شاخهٔ cross-volume `copyExclusiveThenRemove` را با destination روی `/dev/shm` (اگر filesystem جدا موجود باشد) اجرا می‌کند و خطای callback در `PREPARED` و پس از حذف مبدأ را inject می‌کند. کمبود فضا، read/write failure واقعی، source mutation حین copy، kill وسط کپی، collision با writer بیرونی و لغوِ copy فعال همچنان failure-injection ندارند. `UndoControllerTest` با temp directory هم‌حافظه و `renameTo` شبیه‌سازی می‌کند؛ fallback کپیِ `UndoRestorer` را مجبور نمی‌کند.
- شکاف Android: `:app` ۱۱ فایل تست/۶۲ annotation دارد؛ ۹ آزمون با `RobolectricTestRunner` اجرا می‌شوند: ۷ آزمون Compose UI (۴ در `ComposeUiRegressionTest` و ۳ در `SortGridContentTest`) و ۲ آزمون adapter import با `ShadowContentResolver`. این‌ها instrumentation/device tests نیستند. آزمون‌های Android `MainActivity`/permission prompt، SAF system DocumentsProvider/grant واقعی، `TransferService`/Android 15 timeout، Media3 pause/resume و disposalِ PDF وسط render وجود ندارند. رفتار واقعی روی SD، permission denial و lifecycle گوشی باید با integration test یا checklist دستگاهی پوشش داده شود.
- `AndroidPrefs` آزمون‌های schema/default/زبان دارد، اما تست concurrent `load–merge–save` روی فایل واقعی، ترتیب jobهای Feed، خطای نوشتن/دیسک پر، quarantine خراب و ماندگاری پس از restart ندارد. تست‌های `FeedController` برای حفظ recentها fake درون‌حافظه‌ای‌اند؛ interleaving واقعی `AndroidPrefs` را بازتولید نمی‌کنند. `AppConfigStore` هم تست هم‌زمانی/failed-replacement ندارد.
- در snapshot جاری هیچ `androidTest` directory وجود ندارد. بنابراین معیارهای گوشی واقعیِ `ROADMAP.md` و پیوست‌های `[DEVICE]` در TODO هنوز وظیفهٔ کاربر/آزمون دستگاه‌اند.
- جست‌وجوی `TODO`/`FIXME`/`XXX`/`HACK` در فایل‌های Kotlin/Java این snapshot نتیجه‌ای نداشت. این فقط جست‌وجوی annotationهای متنی است و جای مرور backlog رسمی را نمی‌گیرد.

### مستندات

- `README.md`، `CHANGELOG.md` و `docs/VERSIONING.md` کاندید توسعهٔ Android را `versionName 1.6.5` / `versionCode 24` و آخرین tag را `v1.6.4` معرفی می‌کنند؛ می‌گویند این کاندید هنوز منتشر نشده و آزمون دستگاهی نشده است. این وضعیت با backlog جاری سازگار است.
- ممیزی قبلی شمارها را از snapshot ۳۰۸ annotation/۴۲ فایل به‌روز کرد و S04/S05 را با سورس هماهنگ ساخت. این بازبینی عمیق‌تر تفکیک ماژولی، دو فایل helper بدون `@Test`، race احتمالی prefs، backup فایل crash log و نبود lint CI را نیز ثبت می‌کند؛ S41/S42 همچنان نیمه‌تمام‌اند.
- این پاس بخش‌های ناسازگار `ROADMAP.md` را با سورس تطبیق و اصلاح کرد: جدول انتقال اکنون دو coroutine worker/`Channel.UNLIMITED` و زنجیرهٔ hardlink → rename → copy fallback را می‌گوید؛ `UndoController` در `:core/controller` pipeline را اجرا می‌کند و stack درون‌حافظه‌ای `UndoCoordinator` در `:data:store` است (نه ViewModel). قرارداد انتقال نیز بین fast-pathها و copy length-check تمایز می‌گذارد؛ ریسک انتشار نیز روشن می‌کند SAF فعلی fallback دسترسی نیست.
- `ROADMAP.md` همچنان ۶ معیار پذیرش/انتشار باز دارد؛ سبز بودن CI آن‌ها را انجام‌شده نمی‌کند.
- `INDEPENDENT-AUDIT-FA.md` آرشیوی و مقید به SHA تاریخی `a682931…` است. نگه‌داشتن اعداد تاریخی آن اشکال ندارد، به شرط آنکه به‌عنوان وضعیت فعلی نقل نشود.

## کارهای باز و ترتیب پیشنهادی

### گیت‌های دستگاهی و انتشار

1. **`[DEVICE]` برای S48:** نمونهٔ ویدیوی گزارش‌شده یا گوشی واقعی در Quick و Deep بررسی نشده است؛ تا انجام آزمون، بهبود دقت میدانی تأییدشده نیست.
2. **انتشار S48 / S31a:** تصمیم کاربر، آزمون واقعی و سپس CI/نسخه‌بندی انتشار لازم است. `1.6.5 / 24` کاندید است؛ هیچ tag یا Release تازه‌ای از این ممیزی ساخته نمی‌شود.
3. **انتشار نسخه‌های بعدی:** `S18`، `S31b`، `S39` و `S47` وابسته به گام‌های محصول و آزمون دستگاهی خود هستند.

### ایمنی و دوام — کارهای با بیشترین اهمیت فنی

| مورد باز | شاهد در کد مبنا | اقدام باقیمانده | ردیابی |
|---|---|---|---|
| Undo پس از crash | `UndoCoordinator` هنوز درون‌حافظه‌ای؛ S12 ژورنال write-ahead را به `TransferEngine` وصل کرده و milestoneها را ذخیره می‌کند | startup recovery، بازیابی roundهای Undo، اعتبارسنجی مقصد و پاکسازی فقط `createdDirs` خالی با تست crash در هر وضعیت | `S13` |
| timeout سرویس Android 15 | `TransferService` بدون callback `onTimeout`; Manifest نوع `dataSync` دارد | توقف صف پیش از مهلت، حالت نیمه‌کارهٔ امن، گزارش به UI و تست timeout در API 35 | `S12b` |
| فضای خالی و ارسال گروهی | `TransferEngine` پیش‌بررسی فضا ندارد؛ queue unbounded و حلقهٔ enqueue در controller همگام است | ظرفیت/حاشیهٔ امن بر اساس volume، back-pressure/صف chunked، نتیجهٔ هر فایل و Undo یک batch؛ benchmark ۲۰هزار فایل | `S15`, `S47` |
| crash وسط copy و مرز no-overwrite | کپی مقصد را با نام نهایی می‌سازد و cleanup فقط در `catch` است؛ fast rename/Undo بین check و replace قفل بین‌پردازه‌ای ندارند | temp+publish مقاوم به crash یا recovery startup، target reservation بدون replace خارجی، مقایسهٔ source قبل/بعد و failure-injection برای هر branch/race | ایمنی فایل؛ هم‌راستا با `R3` |
| R5 — filesystem I/O روی UI thread | `openPreview`/`sendPathToCategory` روی main `isFile` می‌زنند؛ pick/validation/TreeUriResolver stat همگام دارند؛ `doEnqueue` در حلقهٔ batch برای هر منبع path را canonical-comparison می‌کند | تمام stat/canonical/volume checks را off-main و نتیجه را امن به state برگردانید؛ تست StrictMode و کار روی SD/FUSE، به‌ویژه selection بزرگ | `R5` |
| تازگی scan/cache | resume فقط نام‌های ریشه را fingerprint می‌کند؛ ScanCache پوشه‌های خالی/filtered و type swap را نمی‌بیند؛ recursive walker skip-list و symlink guard محدودیت دارد | freshness برای nested/empty/filter-only، سیاست قابل‌مشاهدهٔ exclusionها، no-follow/visited-set و تست same-name/type و symlink cycle | backlog scan بزرگ؛ `S47` |
| SAF path/grant policy | URI به File با canonical resolve می‌شود، بدون root confinement؛ persistent READ/WRITE grant بی‌مصرف release نمی‌شود؛ All-files permission هنوز الزامی است | confinement، تصمیم دربارهٔ grant و release، ثبت recentهای SAF و fallback واقعیِ مبتنی بر ContentResolver فقط اگر Play هدف شد | `S41`; backlog SAF/انتشار |
| race و دوام prefs/config | `AndroidPrefs` و `AppConfigStore` هر دو writeهای هم‌زمان/غیرتراکنشی دارند؛ خطاها بلعیده می‌شوند، corruption policy ناسازگار است | writer واحد، error reporting، حفظ نسخهٔ سالم هنگام rename failure، recovery و تست real-store با barrier/IO/corruption | backlog دوام prefs؛ هم‌راستا با `R6` |
| حریم خصوصی backup | `crash_log.txt` و `integrity_ignore.json` path-bearing در دو XML و `EXPECTED_EXCLUDES` نیستند؛ config/prefs هم مسیر دارند | تصمیم محصولی برای هر دامنه؛ در صورت local-only، XMLهای cloud/device و guard را با policy test هماهنگ کنید | backlog حریم خصوصی backup |

### شکاف‌های دقیق در پیاده‌سازی‌های جزئی

- **S41 — recents پس از SAF:** داشبورد `PickerStoragesPage` و حلقهٔ recent مسیرهای انتخابی داخل picker وجود دارد. `rememberPickerPath` در `StoragePickerScreen.performPick` صدا زده می‌شود؛ نتیجهٔ SAF در call siteهایی مثل `SetupSourceCard`/`SortControls` به `applySourceTreeUri` می‌رود و به این recorder وصل نیست. مانده: قراردادِ تبدیل URI به مسیر قابل‌ذخیره را مشخص کنید، نتیجه‌های مناسب SAF را در recent ring ثبت کنید و رفتار permission/URI نامعتبر را تست کنید.
- **S42 — اندازهٔ فایل‌های پسوندناشناخته:** browse، breadcrumb و dialogها استخراج شده‌اند؛ بااین‌حال `PickerListing` اندازهٔ فایل بدون پسوند شناخته‌شده را فقط وقتی `sort == LARGEST` می‌خواند. در مرتب‌سازی پیش‌فرض `NAME` مقدار `sizeBytes` برابر `-1` می‌ماند و `FileRow` چیزی برای نمایش ندارد. مانده: خواندن اندازه روی IO با سیاست کارایی روشن و تست برای sortهای مختلف.
- **S06 / S07 / S43:** استخراج Grid/Selection در S06 و `FolderSessionStore` در S07 تکمیل شدند؛ استخراج `CategoryBar` در S43 باقی است.
- **S40:** `FeedScreen.kt` ۳۹۸ خط است؛ استخراج مسئولیت‌های رسانه/پخش/ژست‌های باقی‌مانده را پیش از رشد بیشتر ادامه دهید.

### backlog محصول و کیفیت

- تازگی/اعتبارسنجی ScanCache و جلوگیری از اسکن بی‌مورد در پوشه‌های بزرگ؛ بازیابی موقعیت Pager per-folder در S08 انجام شده است.
- فاز مرورشده (`S09`–`S10`) و ژورنال Undo تا اتصال write-ahead (`S11`–`S12`) تکمیل شده‌اند؛ گام بعدی فاز ۱، startup recovery و اعتبارسنجی پیش از Undo در `S13` است.
- انتخاب بازه‌ای، undo گروهی، ارسال batch و اتصال‌های Feed/Grid (`S14`، `S16`، `S17`؛ پس از پیش‌نیازها).
- `FeedPlayerPool` دو پخش‌کننده با آزادسازی امن پیش از انتقال (`S17b`).
- Quick Scan خودکار و lifecycle گرما/باتری (`S28`)، اتصال کامل نتایج خراب به Feed و ژورنال (`S30`).
- مرتب‌سازی، metadata، تاریخ/زیرپوشه، فیلتر کیفیت و UI آن‌ها (`S32`–`S38`).
- تنظیمات یکپارچه، accessibility و گزارش عیب‌یابی (`S46`)، بنچمارک ۲۰٬۰۰۰ فایل و بازبینی R8 (`S47`).
- «بازکردن با»: اکنون `SystemPlayer` از `ACTION_VIEW`/`FileProvider` و resolver سیستمی استفاده می‌کند؛ پیاده‌سازی اختصاصی برای فهرست برنامه‌های سازگار و انتخاب مقصد هنوز در backlog است.
- مقصد ساخت دسته: مسیر Feed quick-add ورودی مقصد دارد؛ مسیرهای ساخت سریع دیگر باید جداگانه مرور شوند تا پیش‌فرض ناخواسته یا مسیر بدون اعتبارسنجی نماند. این مورد درخواستِ ممیزی مسیرهاست، نه ادعای اثبات‌شدهٔ وجود یک مسیر خراب.
- **R5 / latency UI:** تمام `File.isFile/isDirectory`, canonicalization, `canWrite` و volume discoveryِ reachable از UI را IO منتقل کنید؛ `openPreview`, Feed send, category/source pick, destination validation و SAF resolver مسیرهای مشخص‌اند. با StrictMode و SD/FUSE بررسی کنید که هیچ disk stat روی main نماند.
- **scan/cache correctness:** تصمیم بگیرید آیا recursive scan باید `Android/media` و user `cache/` را حذف کند؛ no-follow/visited-set برای symlink، fingerprint nested dirs، stamp پوشه‌های خالی/filtered و cache invalidation برای same-name/type/same-size/time را تست کنید. بنچمارک ۲۰٬۰۰۰ فایل و پیشرفت/مصرف حافظهٔ traversal را نیز اجرا کنید.
- **SAF/FileProvider:** `TreeUriResolver` را به volume root محدود و traversal IDs را رد کنید؛ grantهای persistent را فقط در صورت استفاده نگه دارید و هنگام تغییر release کنید؛ SAF فعلی را با All-files gate اشتباه نگیرید. مسیرهای broad provider را پیش از هر share جدید بازبینی کنید.
- **افزایش پوشش تست پرخطر:** `:core:transfer` اکنون ۲ فایل تست/۱۱ annotation دارد؛ S12 یک شاخهٔ Copy cross-volume و خطای checkpoint را می‌آزماید، اما read/write failure واقعی، دیسک پر، cancel حین کپی، source mutation، process kill/recovery و collision بیرونی هنوز failure-injection ندارند؛ fallback کپی Undo نیز آزمون نشده است. برای `TransferService`/timeout، permission grant/denial، lifecycle Media3/PDF و SD، تست مناسب یا checklist دستگاهی لازم است.
- **کیفیت CI:** Android Lint را واقعاً اجرا کنید، file-size guard را به Release workflow ببرید، Actionهای deprecated را ارتقا دهید و سیاست dependency review تعیین کنید. فعلاً هیچ درصد coverage یا lint-clean ادعا نشده؛ CI سبز، JVM suite است نه آزمون دستگاهی.
- **گیت انتشار عمومی:** پیش از انتخاب Google Play، `MANAGE_EXTERNAL_STORAGE` را با مسیر دسترسی SAF واقعاً مبتنی بر ContentResolver بازطراحی/ارزیابی کنید؛ `TreeUriResolver` فعلی fallback دسترسی نیست. مقصد عمومی هنوز انتخاب نشده است.
- تست‌های عملکرد/بازیابی اسکن، آزمون دستگاهی، و نگه‌داری TODO/مستندات همگام با سورس.

## نتیجه

زیرساخت ماژولار، guardها و CI برای build دیباگ/JVM tests شواهد مثبت و قابل‌تکرار دارند. این یک بازبینی ایستای سورس و مستندات است، نه ممیزی امنیتی رسمی یا تأیید runtime روی دستگاه. از CI نباید نتیجهٔ آزمون گوشی، انتشار امضاشده، دوام Undo بعد از crash یا پذیرش واقعی S48 گرفته شود. کارهای باز و وابستگی‌های محصولی به‌تفصیل در [`TODOLIST.md`](../../TODOLIST.md) باقی می‌مانند؛ تغییر مستنداتی این بازبینی کد اجرایی را عوض نمی‌کند.
