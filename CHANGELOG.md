# SortView Android — تاریخچهٔ تغییرات / Change history

## 1.7.10 — انتقال ایمن‌تر و واگرد قابل‌اعتماد / Safer transfers and reliable Undo

### فارسی

- ثبت پایدار نتیجه‌های انتقال و وضعیت COMMITTED ژورنال؛ Undo فقط پس از ثبت موفق آماده می‌شود و شکست flush جلوی شروع batch بعدی را می‌گیرد.
- انتقال‌های دسته‌ای با workerهای هم‌زمان و cache کوتاه‌مدت اعتبارسنجی مقصد بهینه شدند؛ marker بازیابی تا checkpoint موفق حفظ می‌شود.
- فایل در حال انتقال فوراً از گرید و انتخاب پنهان می‌شود؛ مورد ناموفق دوباره دیده می‌شود و پیام واگرد فقط وقتی آماده‌بودن Undo تأیید شود نمایش می‌یابد.
- کنتراست Snackbar در تم‌ها و رگرسیون‌های شکست، لغو، بازیابی ژورنال و batchهای بزرگ تقویت شدند.
- **نسخهٔ ساخت:** `versionName 1.7.10` / `versionCode 34`.

### English

- Persist transfer outcomes and the journal's COMMITTED state; expose Undo only after a successful durable flush, and block the next batch if that flush fails.
- Improve batch throughput with concurrent workers and a short-lived destination-validation cache; retain recovery markers until a checkpoint succeeds.
- Hide in-flight files from the grid and selection immediately, restore failed files to view, and show Undo feedback only after Undo is truly available.
- Strengthen Snackbar contrast across themes and add regressions for failures, cancellation, journal recovery, and large batches.
- **Build version:** `versionName 1.7.10` / `versionCode 34`.

## 1.7.9 — ناوبری ثابت و آیکون‌های بازه / Fixed navigation and clearer range icons

### فارسی

- دکمه‌های رفتن به اولین و آخرین فایل همیشه کنار ابزارها، تمام‌صفحه و تنظیمات در نوار بالا قرار دارند و از فهرست میان‌برهای قابل‌سفارشی‌سازی حذف شدند؛ شناسه‌های ذخیره‌شدهٔ قدیمی هم نادیده گرفته می‌شوند.
- آیکون‌های «از ابتدا تا این فایل»، «از این فایل تا انتها» و «شروع بازه از این فایل» بازطراحی شدند تا مرز و جهت بازه را تصویری‌تر نشان دهند.
- راهنمای فارسی/انگلیسی و آزمون‌های رگرسیون برای جایگاه دکمه‌ها، حذف آن‌ها از تنظیمات، و رفتار بازه به‌روز شدند.
- **نسخهٔ ساخت:** `versionName 1.7.9` / `versionCode 33`.

### English

- Go to first and Go to last now stay together in the top bar beside tools, full screen, and settings; both were removed from customizable shortcuts and legacy saved pins are discarded.
- Reworked the icons for “from beginning through this file,” “from this file through the end,” and starting an A-to-B range to make their direction and boundaries easier to read.
- Updated Persian/English help and regressions for toolbar placement, shortcut removal, and range behavior.
- **Build version:** `versionName 1.7.9` / `versionCode 33`.

## 1.7.8 — کنترل‌های اصلی ثابت فید / Fixed core feed controls

### فارسی

- دکمه‌های اصلی «ارسال» و «برگرداندن انتقال» همیشه در ریل به‌صورت دایره‌ای و خارج از فهرست میان‌برهای قابل‌ویرایش دیده می‌شوند؛ واگرد مستقیماً زیر ارسال است و تا زمان وجود سابقه غیرفعال می‌ماند.
- ارسال از گزینه‌های سنجاق‌شدنی حذف شد و شناسهٔ قدیمی آن هنگام نرمال‌سازی ترجیحات کنار گذاشته می‌شود.
- دکمهٔ «رفتن به آخرین فایل» از نوار بالایی برداشته شد تا فقط یک‌بار و در ریلِ سنجاق‌شده نمایش داده شود.
- آزمون‌های رگرسیون برای ثابت‌ماندن ارسال/واگرد، ترتیب دکمه‌ها، صفحهٔ تنظیم میان‌برها و سربرگ به‌روزرسانی شدند.
- **نسخهٔ ساخت:** `versionName 1.7.8` / `versionCode 32`.

### English

- Fixed circular Send and Undo controls are always visible outside the editable shortcut list; Undo sits directly below Send and is disabled until history exists.
- Send was removed from pinnable options, and its legacy saved pin is discarded during preference normalization.
- Removed Go to last file from the top bar so it appears only once, on the rail when pinned.
- Updated regressions for fixed Send/Undo controls, their order, shortcut editing, and top-bar navigation.
- **Build version:** `versionName 1.7.8` / `versionCode 32`.

## 1.7.7 — بهبود ریل و ژست‌های فید / Feed rail and gesture improvements

### فارسی

- جایگاه فیزیکی ریل فید را می‌توان چپ یا راست انتخاب کرد (پیش‌فرض راست)؛ اندازه‌گیری ریل با نوار پایین هماهنگ است و در چیدمان RTL نیز آزموده شد.
- متن انتخاب بازه روشن‌تر شد: «از اینجا» برای شروع و «تا اینجا» برای پایان؛ راهنمای مبدأ و مقصد نیز بومی‌سازی شده است.
- مرتب‌سازی میان‌برهای سنجاق‌شده با کشیدن و با اقدام‌های دسترس‌پذیری انجام می‌شود؛ برچسب reorder برای TalkBack نام محلی اقدام را اعلام می‌کند.
- حالت Immersive و Peek، پنهان‌کردن chrome فید، کنترل خروج و Back، بازگردانی وضعیت قبلی نوارهای سیستم و خط پیشرفت ویدیو را پوشش می‌دهند.
- دوبارضربهٔ seek دیگر پخش را ناخواسته دو بار تغییر نمی‌دهد؛ حالت‌های موقت Peek و سرعت ۲× هنگام لغو ژست پاک‌سازی می‌شوند.
- آزمون‌های رگرسیون برای انتخاب چپ/راست در RTL، چیدمان فشرده، بازه، مرتب‌سازی دسترس‌پذیر، Peek و Immersive اضافه شدند.
- **نسخهٔ ساخت:** `versionName 1.7.7` / `versionCode 31`.

### English

- Choose the feed rail's physical left or right side (right by default); its measured layout accounts for the bottom bar and is covered in RTL.
- Clarified range copy: “from here” starts a selection and “through here” finishes it, with localized anchor and destination guidance.
- Reorder pinned shortcuts by dragging or accessibility actions; TalkBack now announces each action's localized name for the reorder control.
- Immersive and Peek modes hide feed chrome, provide exit and Back handling, restore the previous system-bar state, and show video progress during Peek.
- Double-tap seeking no longer toggles playback twice; transient Peek and 2× speed states are cleared when gestures are cancelled.
- Added regressions for physical rail placement in RTL, compact layout, range copy, accessible reordering, Peek, and Immersive mode.
- **Build version:** `versionName 1.7.7` / `versionCode 31`.

## 1.7.6 — میان‌برهای عملیاتی قابل‌سفارشی‌سازی فید / Customizable feed action shortcuts

### فارسی

- انتخاب، سنجاق و مرتب‌سازی حداکثر پنج اقدام فید: رفتن به ابتدا/انتها، ارسال به دسته، عملیات بازه‌ای، صدا، مرورشدن و بازکردن با. پیش‌فرض سه اقدامِ صدا، مرورشدن و لنگر بازه است.
- رفتن به اولین/آخرین فایل تا زمان سنجاق‌شدن در سربرگ می‌ماند؛ داک دسته‌های مقصد مستقل است، ابزارها در سربرگ می‌مانند و Undo به‌صورت pill پایین صفحه نمایش داده می‌شود.
- هنگام شروع، صفحه تا بارگذاری تنظیمات و پایان بازیابی انتقال منتظر می‌ماند؛ فهرست cache کهنه تا پایان اسکن خاموش در حالت بارگذاری می‌ماند و نشست فید با مسیر فایل ذخیره‌شده بازیابی می‌شود، نه index کهنه پس از ناپدیدشدن فایل.
- برای ذخیره‌سازی و ترتیب میان‌برها، سقف پنج اقدام، نمایش ریل و بازیابی startup/session/scan آزمون رگرسیون اضافه شد.
- **نسخهٔ ساخت:** `versionName 1.7.6` / `versionCode 30`.

### English

- Pin and reorder up to five feed actions: jump to first/last, send to category, range operations, sound, reviewed state, and Open with. The defaults are sound, reviewed state, and the range anchor.
- First/last navigation stays in the header until pinned; the destination-category dock remains separate, tools stay in the header, and Undo appears as a bottom pill.
- Startup waits for saved settings and transfer recovery; a stale cached listing remains in its loading state until the silent rescan completes. Feed position restores by its saved file path, not a stale index when that file has disappeared.
- Added regression coverage for shortcut persistence/order and the five-action limit, rail rendering, and startup/session/scan restoration.
- **Build version:** `versionName 1.7.6` / `versionCode 30`.

## 1.7.5 — دکمه‌های گرد انتقال بازه در ریل فید / Circular range-transfer buttons on the feed rail

### فارسی

- به‌جای پنل تنظیم میان‌برهای عمومی، سه دکمهٔ دایره‌ای مستقیم بالای «ارسال به دسته» در ریل فید قرار گرفت: از ابتدا تا اینجا، از اینجا تا پایان، و انتخاب A→B.
- برای بازه‌های ابتدا/انتها، انتخاب دسته و تأیید تعداد/حجم موجود حفظ می‌شود؛ A→B از فایل فعلی لنگر می‌گیرد و با کنترل «پایان بازه همین‌جا» تکمیل می‌شود.
- تنظیمات و ذخیره‌سازی میان‌برهای اشتباهِ 1.7.4 حذف شدند؛ «بازکردن با» و ورودی اسکن فایل‌های خراب باقی مانده‌اند.
- **نسخهٔ ساخت کاندید:** `versionName 1.7.5` / `versionCode 29`.

### English

- Replaced general shortcut configuration with three direct circular range-transfer buttons above “Send to category” on the feed rail: beginning-to-here, here-to-end, and A→B.
- Beginning/end ranges continue to the existing destination picker and count/size confirmation. A→B anchors the current file and completes through “Finish range here.”
- Removed the mistaken 1.7.4 shortcut settings and persistence; universal Open with and the corrupt-scan entry remain.
- **Candidate build version:** `versionName 1.7.5` / `versionCode 29`.

## 1.7.4 — میان‌برهای فید، بازکردن همهٔ فایل‌ها و اسکن خرابی / Feed shortcuts, universal Open with, and corrupt scan entry

### فارسی

- انتخاب و ذخیرهٔ پایدار ۱۰ میان‌بر اختیاری برای فید؛ انتخاب خالی نوار تازه‌ای اضافه نمی‌کند و دکمه‌های اصلی فید دست‌نخورده می‌مانند.
- «بازکردن با» حالا در ابزارهای فید برای تصویرها هم نمایش داده می‌شود؛ نوع ناشناخته و نبودن برنامهٔ سازگار پیام روشن دارند و تأیید بازکردن فایل اجرایی حفظ شده است.
- «یافتن فایل‌های خراب» در ابزارهای فید اکنون صفحهٔ واقعی اسکن سلامت را باز می‌کند.
- تست‌های رگرسیون برای ذخیرهٔ میان‌برها، نمایش/اجرای عمل‌ها، بازکردن با برای تصویر و خطای نوع ناشناخته اضافه شدند.
- **نسخهٔ ساخت:** `versionName 1.7.4` / `versionCode 28`.

### English

- Added ten opt-in, persisted feed shortcuts. An empty selection adds no new UI, and the existing primary feed controls remain unchanged.
- Feed tools now offer “Open with” for images as well as other files. Unknown types and missing compatible handlers produce clear errors; executable-file confirmation remains in place.
- “Find corrupt files” in Feed tools now opens the existing integrity-scanner screen.
- Added regressions for shortcut persistence, rendering/action routing, image Open-with availability, and unknown-type errors.
- **Build version:** `versionName 1.7.4` / `versionCode 28`.

## 1.7.3 — اصلاح تکمیلی مسیر مقصد / Destination validation follow-up

### فارسی

- در حافظهٔ داخلی، وقتی مجوز «دسترسی به همهٔ فایل‌ها» فعال است، پاسخ منفی نادرست `File.canWrite()` از FUSE دیگر به‌تنهایی مسیر معتبر دسته را رد نمی‌کند.
- ریشهٔ volume و مسیرهای قفل‌شدهٔ `Android/data` و `Android/obb` همچنان نامعتبرند؛ مجوز گسترده نیز بررسی نوشتنی‌بودن کارت جانبی را دور نمی‌زند.
- تست رگرسیون برای مسیر جدید زیر `Pictures` با write-probe منفی و برای کارت جانبی فقط‌خواندنی اضافه شد.
- **نسخهٔ ساخت:** `versionName 1.7.3` / `versionCode 27`.

### English

- On primary internal storage, a false-negative FUSE `File.canWrite()` result no longer rejects a category path when All files access is granted.
- Volume roots and locked `Android/data` and `Android/obb` paths remain invalid; broad access does not bypass the writeability check for removable cards.
- Added regressions for a new `Pictures` child with a negative write probe and for a read-only removable card.
- **Build version:** `versionName 1.7.3` / `versionCode 27`.

## 1.7.2 — انتشار امضاشده / Signed release

### فارسی

- انتقال بازه‌ای در فید: از ابتدا تا فایل فعلی، از فایل فعلی تا انتها، یا انتخاب لنگردار A→B؛ مقصد و تعداد پیش از انتقال تأیید می‌شوند.
- انتخاب بازه در گرید و ارسال گروهیِ فضای‌آگاه با نتیجهٔ جداگانه برای هر فایل و یک Undo برای فایل‌های موفق.
- نشست و وضعیت «مرور شد» فید، ژورنال انتقال و بازیابی پس از crash، و آماده‌سازی پخش‌کنندهٔ ویدیوی صفحهٔ بعد.
- اصلاح اولیهٔ اعتبارسنج مقصد دسته: بررسی پوشهٔ انتخاب‌شده به‌جای پرچم نوشتنِ ریشه؛ انتخاب ریشه برای مقصد دسته در پیکر نیز مسدود و راهنمایی شد.
- **نسخه و انتشار:** `versionName 1.7.2` / `versionCode 26`، تگ `v1.7.2`؛ APK امضاشده در اجرای Release شمارهٔ `48187649790` منتشر شد. پذیرش روی گوشی واقعی همچنان جداگانه لازم است.

### English

- Added inclusive Feed range transfers: from the beginning through the current file, from the current file through the end, or an anchored A→B range, with destination/count confirmation.
- Added Grid range selection and a shared space-aware batch sender with per-file outcomes and one Undo action for successful files.
- Added per-folder Feed session/reviewed state, transfer journaling and crash recovery, and next-video player preparation.
- Initial category-destination fix checks the selected folder instead of the volume-root write flag; the picker also blocks and explains root selection for category destinations.
- **Version and release:** `versionName 1.7.2` / `versionCode 26`, tag `v1.7.2`; a signed APK was published by Release run `48187649790`. Real-device acceptance remains a separate requirement.

## 1.7.1 — تگ نامنطبق، بدون APK / Mismatched tag, no APK

### فارسی

- تگ `v1.7.1` به commit `3719ada` با metadata برنامهٔ `1.6.5/24` اشاره می‌کند؛ run `48176245409` در گارد تطبیق پیش از build متوقف شد و Release هیچ APKای ندارد. این تگ جابه‌جا یا دوباره استفاده نمی‌شود.
- کاندید شاخهٔ `1.7.1/25` به‌دلیل اشغال نام تگ با مقصد اشتباه supersede شد؛ قابلیت‌هایش در کاندید `1.7.2/26` ادامه دارند.

### English

- Tag `v1.7.1` points to commit `3719ada` with app metadata `1.6.5/24`; run `48176245409` stopped at version/tag validation before building, and the Release has no APK. Do not move or reuse this tag.
- The branch candidate `1.7.1/25` was superseded because its tag name was occupied by the wrong commit; its features carry forward in candidate `1.7.2/26`.

## 1.6.5 — کاندید توسعهٔ پیشین / Previous development candidate

### فارسی

- در بررسی عمیق ویدیو، کدکِ ناموجود یا پشتیبانی‌نشده دیگر به‌اشتباه «سالم» فرض نمی‌شود؛ نتیجهٔ نامطمئن برای بازبینی دستی در دستهٔ «مشکوک» می‌ماند.
- انتخاب خودکار فقط برای فایل‌های تصویری/ویدیویی با نتیجهٔ قطعیِ `DEFINITELY_CORRUPT` انجام می‌شود؛ موارد `SUSPECT` خودکار انتخاب نمی‌شوند.
- سیاست پشتیبان‌گیری اندروید تنظیمات و تصویرهای دسته‌ها را نگه می‌دارد، اما نشست‌ها، وضعیت بازبینی، دفترچهٔ Undo و cache قدیمیِ فایل‌ها را از پشتیبان ابری و انتقال دستگاه کنار می‌گذارد؛ `cacheDir` نیز به‌طور پیش‌فرض در پشتیبان اندروید نیست.
- نسخهٔ کش پروب به ۸ رسیده است تا نتیجه‌های قدیمی‌تر دوباره استفاده نشوند؛ برای سیاست‌های Quick/Deep و انتخاب خودکار تست‌های رگرسیون JVM اضافه شده‌اند.
- **نسخهٔ ساخت:** `versionName 1.6.5` / `versionCode 24`. تگ‌های نامنطبق `v1.7.0` و `v1.7.1` روی همین commit قرار گرفتند؛ هر دو گارد Release را پیش از build رد کردند و هیچ APK asset ندارند. آزمون گوشی واقعی یا نمونهٔ ویدیوی گزارش‌شده هم انجام نشده بود.

### English

- Deep video checks no longer treat an unavailable or unsupported decoder as proof that a file is healthy; uncertain results remain in the manual-review “Suspect” list.
- Automatic preselection is limited to image/video results marked `DEFINITELY_CORRUPT`; `SUSPECT` items are never auto-selected.
- Android backup keeps settings and category avatars while excluding sessions, review state, the undo journal, and legacy file-cache data from cloud backup and device transfer; Android's `cacheDir` is excluded by default.
- Probe cache version 8 invalidates older cached decisions, with JVM regression coverage for Quick/Deep policy and automatic selection.
- **Build version:** `versionName 1.6.5` / `versionCode 24`. The mismatched `v1.7.0` and `v1.7.1` tags both point to this commit; both Release guards rejected them before building, leaving no APK assets. Real-device and reported-video checks had not been completed.

## خلاصهٔ تکمیلی تگ‌های مخزن اندروید / Android repository tag-history summary

این خلاصه برای پرکردن فاصلهٔ مستندات قبلی است؛ تگ‌ها دست‌نخورده می‌مانند. جزئیات تفکیک نسخهٔ دسکتاپ و اندروید در [`docs/VERSIONING.md`](docs/VERSIONING.md) آمده است.

- **`v1.6.0`** — تگ موجود، بدون APK پیوست‌شده.
- **`v1.6.1`** — اصلاح پایداری/بیلد در کش اسکن سلامت فایل.
- **`v1.6.2`** — مقاوم‌سازی بررسی سلامت رسانه و آرشیو؛ نتیجه‌های نامطمئن/پشتیبانی‌نشده برای بازبینی نگه داشته می‌شوند.
- **`v1.6.3`** — ماژولارسازی کد اندروید، نمایش تدریجی نتیجهٔ اسکن و اعتبارسنجی مسیر مقصد.
- **`v1.6.4`** — کش ماندگارتر فهرست اسکن و گزارش روشن‌ترِ پیشرفت/نتیجهٔ بررسی سلامت.

> یادداشت نسخه‌گذاری: tagهای `v1.6.2` تا `v1.6.4` metadata قدیمی و نام‌هم‌خوان داشتند. تگ‌های `v1.7.0` و `v1.7.1` هر دو به commit دارای `versionName 1.6.5` / `versionCode 24` اشاره می‌کنند؛ runهای `48166927835` و `48176245409` پیش از APK build در گارد تطبیق متوقف شدند و Releaseها asset ندارند. این تگ‌ها حفظ می‌شوند و بازنویسی نمی‌شوند. Releaseهای امضاشدهٔ `v1.7.2` تا `v1.7.8` با APK امضاشده باقی می‌مانند؛ پیش‌انتشار امضاشدهٔ آزمون `v1.7.9` نیز موجود است؛ metadata سورس جاری `1.7.10` / `34` است و تگ آزمون `v1.7.10` فقط پس از موفقیت CI ساخته می‌شود. نسخهٔ دسکتاپ `v1.10.3` مستقل است و این پورت را به `v1.10.4` تبدیل نمی‌کند.

---

## 1.5.3 — 2026-12-02

«تفکیک مغزِ برنامه» — `SortViewModel` با ۲۱۵۱ خط و حدود ۱۰۰ تابع، به پنج کنترلرِ متمرکز تقسیم شد. **تغییرِ ساختاریِ محض: هیچ رفتاری، هیچ متنی، هیچ نام یا نوعِ StateFlow ای عوض نشده** — صفحه‌ها در خودِ ریفکتور (بخش‌های `refactor part 0..6`) حتی یک خط دست نخورده‌اند و API عمومیِ `SortViewModel` بایت‌به‌بایت همان است؛ فقط بخشِ رفعِ باگِ انتهای همین مدخل، دو باگِ پیکر را (۲۳ خطِ `StoragePickerScreen`) و گیرندهٔ حافظه‌ها را در همان فایل بسته است.

**چرا:** تا امروز هر فیچری — کش اسکن، فید، دسته‌ها، undo — وسطِ یک کلاسِ یکپارچه می‌نشست؛ هر ویرایشی ریسکِ اثرگذاری بر دامنه‌های دیگر داشت و مرورِ کد عملاً ممکن نبود. نقشهٔ کاملِ جابه‌جایی، مالکِ هر فیلدِ state و وابستگیِ کنترلرها در `docs/REFACTOR_PLAN.md` مستند شده است.

**پنج کنترلر (`ui/controller/`):**

- **`AppSettings`** — مالکِ انحصاریِ `config.json`: قواعدِ بازیابیِ پوشهٔ ذخیره‌شده، زبانِ مؤثر، اندازهٔ تامبنیل، تم، مرتب‌سازی، سوییچ زیرپوشه‌ها، حافظهٔ مرور و شاخهٔ SOURCE انتخابِ پوشه.
- **`ScanController`** — اسکن کامل، بازشدنِ نهانگاه‌محورِ v1.5.2، اسکن بی‌صدا، اثرانگشتِ ON_RESUME، فیلتر پسوند و پاک‌سازیِ کشِ تامبنیل؛ مالکِ `statusAfterRescan`.
- **`UndoController`** — خط لولهٔ انتقالِ گره‌خورده با چرخهٔ عمرِ بچِ `UndoCoordinator`: سه collector موتور، صف‌سازیِ امن (`doEnqueue`)، ثبتِ پایان/خطا، `cancelTransfers` و کل ماشینِ undo/بازگردانی (شامل ادغامِ `FeedRestoreMerger`).
- **`CategoryController`** — CRUD و دیالوگ و منوی دسته‌ها، جابه‌جایی ترتیب، ده مسیرِ مجموعهٔ دسته‌ها، خط لولهٔ آواتار (استثنای مستندشدهٔ Android) و ارسالِ گرید با debounce ها.
- **`FeedController`** — مالکِ انحصاریِ `android_prefs.json` (قرارداد #۱): داک سریع، اهدافِ swipe، صدا/پخش خودکار/حلقه، فیلتر نوع، لغوِ زبان با ترتیبِ «اول بنویس بعد منتشر کن»، ارسالِ ۲۰۰ میلی‌ثانیه‌ای فید، لغوی Gmail-سبک، جفتِ Undo اسنک‌بار/ریل و «دستهٔ جدید» برگهٔ ارسال.

**معماری:** کنترلرها کلاسِ سادهٔ Kotlin هستند — همهٔ وابستگی‌ها از سازنده می‌آیند (`CoroutineScope`، پورت‌ها، lambda ها) و هیچ‌کدام Context ندارند، جز آواتارِ دسته‌ها که ذاتاً BitmapFactory/ContentResolver می‌خواهد. سه پورت (`ScanPort`، `TransferPort`، `ConfigPort`) + دو آداپتور (`ThumbPort`، `CategorySetsPort`) گرافِ وابستگی را بدون چرخه نگه می‌دارند و JVM-testability می‌دهند: `ScanController` روی پوشهٔ واقعی موقت اسکن می‌زند، `UndoController` کل چرخهٔ enqueue → Finished → seal → undo → بازگردانیِ فیزیکی فایل را با فایل واقعی می‌رانَد، `CategoryController` ماشینِ حالتِ دیالوگ و گاردهای ارسال را، و `FeedController` سقفِ ۶ پینِ داک، قاعدهٔ «پوشهٔ خواهر» در دستهٔ سریع و پاک‌سازیِ ارجاع‌های دستهٔ حذف‌شده را.

**نمای نازک:** `SortViewModel` حالا فقط سیم‌کشیِ کنترلرها + چسبِ Android (SAF/TreeUriResolver، MediaScanner، سرویس پیش‌زمینه) + state محضِ کاشی‌ها (انتخاب/پیش‌نمایش) است — از ۲۱۵۱ خط به ~۶۵۰ خط. هر متدِ عمومی یک delegate یک‌خطی است؛ نام و امضا و KDoc قراردادها همان است.

**تست‌ها:** ۴۸ تستِ JVM جدید (۸ AppSettings + ۱۱ ScanController + ۶ UndoController + ۹ CategoryController + ۱۴ FeedController) روی فایل و پوشهٔ واقعی — مجموعِ ۱۷۶ تست سبز؛ `assembleDebug` هم روی هر مرحله سبز بوده. هر مرحله یک کامیت جدا دارد (`refactor part 0..6`).

**سه رفعِ باگِ کوچکِ دورهٔ v1.5.1 + یک مقاوم‌سازیِ همزمانی (همراهِ همان نسخه):**

- **پاک شدن «پوشه‌های اخیر» پیکر بعد از اولین ارسال فید** — `android_prefs.json` دو نویسنده دارد: `FeedController` (همهٔ فیلدها جز حلقهٔ اخیرها) و `ui/PickerSupport` (تنها `recentPickerPaths`، با الگوی امنِ «خواندنِ تازه + ادغام»). اما ذخیرهٔ کنترلر، اسنپ‌شاتِ درون‌حافظه‌ایِ موقعِ ساخت را **کامل‌فایل** می‌نوشت — و آن اسنپ‌شات هیچ‌وقت از افزودنی‌هایِ نویسندهٔ دیگر بی‌خبر بود؛ نتیجهٔ قابلِ مشاهده: اولین ارسال فید (که `bumpCategoryUsage` را ذخیره می‌کند) حلقهٔ «پوشه‌های اخیر» را پاک می‌کرد. حالا هر ذخیرهٔ کنترلر (`persistPrefs`، شامل مسیرِ زبان هم) اول فایلِ فعلی را می‌خواند و فیلدِ هم‌نویس‌شده را از همان نگه می‌دارد. سه تستِ رگرسیونِ JVM اضافه شد.
- **`remember` برای `rootPickWarns`** — `StoragePickerScreen` حالا سیگنالِ «انتخابِ مبدأ» را با `remember` یک‌بار در هر باز شدنِ پیکر منجمد می‌کند، همان که KDoc خودِ فایل قول داده بود («read once when the picker opens»)؛ تا یک تغییرِ وسطِ نشستِ `categoryDialogPath` رفتارِ هشدارِ «انتخابِ کل حافظه» را بی‌صدا عوض نکند.
- **گوش‌دادِ زندهٔ حافظه‌ها روی اندروید ۸ تا ۱۰ هرگز شروع نمی‌شد** — گیرندهٔ پشتیبانِ API 26–29 در صفحهٔ حافظه‌ها (همان `BroadcastReceiver` مسیرِ `ACTION_MEDIA_MOUNTED/UNMOUNTED/EJECT`) با یک `IntentFilter` فقط‌اکشن ساخته شده بود؛ این برادکست‌های محافظت‌شدهٔ سیستم دادهٔ `file://` با خود می‌آورند و فیلتری که هیچ طرحِ داده‌ای ثبت نکرده هرگز با برادکستِ داده‌دار مچ نمی‌شود — نتیجه: روی اندروید ۸ تا ۱۰، وصل‌و‌جدا کردنِ کارت SD یا فلش USB داشبوردِ حافظه‌ها را بی‌صدا کهنه می‌گذاشت و فقط دکمهٔ بازخوانیِ دستی تازه‌اش می‌کرد. حالا همان فیلتر `addDataScheme("file")` دارد (جفتِ کلاسیکِ این برادکست‌ها از ابتدای API 1)؛ مسیرِ API 30+ (`StorageManager.registerStorageVolumeCallback`) اصلاً با مچِ Intent سر‌و‌کار ندارد و بدون تغییر مانده است.
- **قفلِ همزمانی برای نوشتنِ `android_prefs.json`** — `load`/`save` این فایل تا امروز هیچ قفلی نداشتند و هر دو نویسندهٔ هم‌زمان (`FeedController.persistPrefs` و `PickerSupport.rememberPickerPath`، هر دو روی `Dispatchers.IO`) از یک مسیرِ tmp ثابتِ یکسان (`android_prefs.json.tmp`) می‌نوشتند؛ دو ذخیره‌ای که در همان میلی‌ثانیه برخورد کنند می‌توانستند جریانِ دو `writeText` را روی آن فایلِ موقت قاطی کنند و با rename رقابت کنند — در بدترین حالت خودِ `android_prefs.json` نیمه‌نوشته/خراب می‌ماند، بارِ بعدیِ خواندن به پیش‌فرض‌ها می‌افتد و همهٔ تنظیمات (زبان، پین‌های داک، نقشهٔ آواتارها، حلقهٔ اخیرها) بی‌صدا ریست می‌شوند. حالا `load` و `save` روی یک قفلِ سطحِ companion سری می‌شوند — سطحِ companion به این دلیل که facade و `PickerSupport` هرکدام نمونهٔ خودشان را دارند و قفلِ نمونه‌ای میانِ دو نویسنده نمی‌ایستد؛ بخشِ بحرانیِ tmp+rename از این پس هرگز میانِ دو نویسنده تقسیم نمی‌شود و خوانندهٔ هم‌زمان (`peekLanguage`) با rename اتمیک همیشه سندِ کاملِ قدیم یا جدید می‌بیند.

**نسخه:** versionCode 22 / versionName 1.5.3.

## 1.5.2 — 2026-12-02

«نهانگاه اسکن روی دیسک» — شکایتِ «برنامه را می‌بندم و دوباره وارد می‌شوم، پوشه را دوباره اسکن می‌کند» ریشه‌ای بسته شد: لیستِ آخرین اسکن حالا روی دیسک ذخیره می‌شود و بازشدنِ سردِ برنامه — و هر انتخابِ دوبارهٔ پوشه از انتخابگر — اگر چیزی عوض نشده باشد **هیچ اسکنی نمی‌زند**.

**ریشهٔ مشکل:** اثرانگشتِ پوشهٔ v1.3.1 فقط در RAM بود؛ برگشت از پس‌زمینه با آن هوشمند بود، اما به‌محض اینکه اندروید پروسه را می‌کشت (بستن از لیست اخیرِها، پاکسازی حافظه)، `init` مدلِ نما همیشه یک اسکن کامل می‌زد و فید را هم اول خالی می‌کرد.

**نهانگاه اسکن (`scan/ScanCache.kt` جدید، هستهٔ خالصِ JVM + تست):** لیستِ کاملِ آخرین اسکن (مسیرها + پرچم زیرپوشه‌ها + فیلتر پسوند) زیر `cacheDir/scan/` ذخیره می‌شود — برای هر پوشهٔ مبدأ یک مدخل، اسم فایل از SHA-256 مسیر (نویسه‌های عجیب مسیر هرگز به فایل‌سیستم نمی‌رسند)، سقف ۵ مدخل با تخلیهٔ LRU. موقع باز شدن:

- **تازه** → لیستِ نهانگاه همان لحظه نمایش داده می‌شود و هیچ اسکنی اجرا نمی‌شود؛ نوار وضعیت «آماده — {n} فایل (نهانگاه)» می‌گوید.
- **کهنه** (بیرون از برنامه چیزی عوض شده: دانلود، دوربین، فایل‌منیجر) → لیستِ نهانگاه همچنان فوری نمایش داده می‌شود و فقط یک اسکن بی‌صدا در پس‌زمینه آن را جابه‌جا می‌کند — هیچ‌وقت صفحهٔ خالی نیست (همان قرارداد `rescanSilently`).
- **بدون نهانگاه** (بار اول، مدخل خراب، پارامترهای متفاوت) → همان اسکن معمولِ همیشه.

**اعتبارسنجی = یک readdir برای هر پوشه، هرگز برای هر فایل:** مهرِ هر پوشه، اثرانگشتِ نام‌های مدخل‌های مستقیم آن است (نام‌های مرتب‌شده، هش SHA-256 بریده‌شده به ۶۴ بیت — همان سازوکاری که از v1.3.1 برای چک ON_RESUME اعتماد می‌شود). از mtime استفاده نشد چون دقتِ mtime پوشه روی ext4 یک میلی‌ثانیه و روی FAT32 کارت SD دو ثانیهٔ کامل است — تغییری در همان تیکِ ساعت بی‌صدا گم می‌شد؛ اثرانگشتِ نام‌ها هر افزودن/حذف/تغییرنام را — حتی در همان میلی‌ثانیه — می‌گیرد. محدودیتِ شناخته‌شده (مطابق v1.3.1): تغییرِ «محتوا»ی فایل با همان نام دنبال نمی‌شود و زیرپوشه‌ی تازه درون پوشه‌ای که خودش فایلی ندارد، با بازخوانیِ دستی دیده می‌شود.

**نوشتنِ نهانگاه:** پایانِ هر اسکنِ موفق (اسکن کامل، اسکن بی‌صدا، تغییر فیلتر/مرتب‌سازی/زیرپوشه‌ها، بازخوانی دستی) مدخل بازنویسی می‌شود. **در طول نشست مرتب‌سازی هم ۱.۵ ثانیه بعد از آخرین جابه‌جایی یا Undo** مدخل با مهرهای تازه‌خوانده از دیسک بازنویسی می‌شود (`updateFolderFingerprint` همان نقطهٔ قلاب است) — وگرنه نهانگاه بعد از هر نشست کهنه می‌شد و دوباره اسکن می‌خورد. اگر بین خواندنِ لیست و خواندنِ مهرها انتقالِ دیگری تمام شود، نوشته کنار گذاشته می‌شود و رخدادِ خودش نوشتنِ بعدی را زمان‌بندی می‌کند (جهتِ امن: نهانگاهِ غلطِ روح‌نما ساخته نمی‌شود).

**چیزهایی که عمداً اسکن واقعی می‌زنند** (درخواستِ صریح کاربرند): بازخوانی دستی، فیلتر پسوند، تغییر مرتب‌سازی و سوییچ زیرپوشه‌ها — اما همه‌شان هم در پایان نهانگاه را بازنویسی می‌کنند.

**مقاوم‌سازی:** نوشتن اول در فایل موقتِ یکتا و سپس rename می‌شود (پروسهٔ کشته‌شده هرگز مدخل نیمه‌نوشته باقی نمی‌گذارد)؛ مدخلِ ناقص/زباله **همیشه** miss می‌شود و در همان نگاه اول پاک می‌شود؛ نام‌های دارای tab/خطِ جدید/یونیکد با `writeUTF` بایت‌به‌بایت رفت‌وبرگشت می‌شوند؛ مسیر با پسوندِ `.tmp` قدیمی‌تر از یک دقیقه جارو می‌شود.

**تست‌های JVM جدید (`ScanCacheTest`، هر ۱۷ مورد روی پوشهٔ واقعی موقت):** رفت‌وبرگشتِ ساده و با نام‌های دشوار (tab/خط جدید/گیومه/یونیکد/بک‌اسلش)، رفت‌وبرگشتِ پوشهٔ خالی، missِ ناهم‌خوانیِ پرچم زیرپوشه‌ها و فیلتر و ریشهٔ ناشناس؛ تازگیِ پوشهٔ دست‌نخورده؛ کهنه‌شدن با افزودن/حذف/تغییرنام در ریشه، تغییر در زیرپوشهٔ موجود و ناپدیدشدن پوشه؛ قراردادِ restamp درون‌برنامه‌ای (کهنه‌شدن و تازه‌شدنِ دوباره)؛ missِ فایل زباله (و پاکشدنش) و فایل ناقص؛ سقف ۵ مدخل با تخلیهٔ قدیمی‌ترین؛ و شبیه‌سازیِ کاملِ «بستن و باز کردن» با `FolderScanner` واقعی روی یک درخت واقعی (باز شدن تازه، کهنه‌شدن با فایلِ رسیده در حین بسته‌بودن، و تازه‌شدنِ دوباره بعد از اسکنِ ساکن).

**تست و نسخه:** versionCode 21 / versionName 1.5.2.

## 1.5.1 — 2026-12-01

«انتخابگر تمام‌صفحه» — باگ برشِ لیستِ پوشه‌های v1.5.0 ریشه‌ای بسته شد و انتخابگر به یک صفحهٔ کاملِ حرفه‌ای دوحالته ارتقا یافت: داشبورد حافظه‌ها با نوار مصرف و گوش‌دادن زنده به وصل/جدا شدن کارت SD و فلش USB، و مرورگرِ پوشه‌و‌فایل با جست‌وجو، مرتب‌سازی، تامبنیل و انتخاب مستقیم.

**ریشهٔ باگ v1.5.0 (بسته شد):** در `StorageBrowserSheet.kt` ترتیبِ modifier ها `.verticalScroll(rememberScrollState()).heightIn(max = 440.dp)` نوشته شده بود — در Jetpack Compose modifier ها از بیرون به داخل اعمال می‌شوند، پس `heightIn` داخلی به‌جای محدودکردنِ ارتفاعِ «کادرِ اسکرول‌شونده»، خودِ **محتوای داخل لیست** را روی ۴۴۰dp قیچی می‌کرد: فقط ۵ تا ۸ پوشهٔ اول دیده می‌شد، اسکرول عملاً مرده بود و `Download`/`Documents`/`Pictures` (انتهای ترتیب الفبایی) هرگز ظاهر نمی‌شدند. همچنین ژستِ کشیدنِ BottomSheet با اسکرولِ داخلی درگیر می‌شد و دکمهٔ Back گوشی مدیریت نشده بود.

**انتخابگر تمام‌صفحهٔ دوحالته (`ui/StoragePickerScreen.kt` جدید؛ `StorageBrowserSheet.kt` به shim سازگاری تبدیل شد):**

- **صفحهٔ ۱ — داشبورد حافظه‌ها (نقطهٔ ورود پیکر):** برای هر حافظهٔ واقعی یک کارتِ کامل — آیکون دایره‌ایِ canvas-drawn (بدون `material-icons-extended`)، نام محلی‌شدهٔ حافظه، مسیرِ ریشه با جهت اجباری `LayoutDirection.Ltr` (تا در فارسی به‌هم نریزد)، `LinearProgressIndicator` گردِ مصرف (رنگ `error` بالای ۹۰٪) و متن دقیق «X آزاد از Y (درصد٪)» با همان قالب‌دهندهٔ سازگار با دسکتاپ (`Paths.fileSizeText` — قرارداد #۶)؛ برچسبِ «فقط‌خواندنی» روی حافظه‌های قفل‌شدهٔ نوشتن (`StorageVolumeInfo.canWrite` جدید). **گوش‌دادن زنده:** روی API 30+ با `StorageManager.registerStorageVolumeCallback` و روی API 26–29 با `BroadcastReceiver` (`ACTION_MEDIA_MOUNTED/UNMOUNTED/EJECT`) + دکمهٔ بازخوانی. زیر کارت‌ها چیپ‌های دسترسی سریع (`Download`، `DCIM`، `Pictures`، `Movies`، `Music`، `Documents` — محاسبه‌شده روی `Dispatchers.IO`) و بخش «پوشه‌های اخیر» (تا ۵ مسیر آخرِ **انتخاب‌شده**، ذخیره در `android_prefs.json` — هرگز `config.json`؛ فیلد `FeedPrefs.recentPickerPaths` جدید با هستهٔ خالص `PickerListing.mergeRecent`: بدون تکرار، سقف ۵، جدیدترین اول)؛ پوشه‌های ناپدیدشده خودکار از حلقه حذف می‌شوند. در پایین، گزینهٔ «انتخاب با فایل‌منیجر سیستم (پیشرفته)» پشتیبانِ `OpenDocumentTree` + `TreeUriResolver` را زنده نگه می‌دارد.
- **صفحهٔ ۲ — مرورگر پوشه‌و‌فایل:** نوار بالا با دکمهٔ برگشت (یک سطح بالا؛ از ریشهٔ حافظه به صفحهٔ حافظه‌ها)، جست‌وجو، «+ پوشه جدید» و منوی سه‌نقطه (مرتب‌سازی نام/جدیدترین/بزرگ‌ترین با RadioButton، سوییچ نمایش مخفی‌ها، بازخوانی). نوار مسیر کلیکی (Breadcrumb) اسکرول‌شونده که **یک‌بار در هر تغییر پوشه روی IO** محاسبه می‌شود (نه وسط رندر هر آیتم). **لیست یکپارچهٔ `LazyColumn` با کلید پایدار** — بخش اول همهٔ پوشه‌ها (مرتب‌سازی طبیعی `Paths.compareNatural`؛ لمس = ورود؛ دکمهٔ تیک ۴۸dp در انتهای هر ردیف = انتخاب مستقیم بدون ورود) و بخش دوم همهٔ فایل‌های همان پوشه با پیش‌نمایش کم‌رنگ‌تر: تامبنیل تنبلِ عکس‌ها با Coil و **فریم ویدیوها با `ThumbnailEngine` از طریق `ui/PickerSupport.kt`** (نمونهٔ اختصاصیِ پیکر با همان دو سطح حافظهٔ نهان؛ نهانهٔ دیسک مشترک است و نمونه فقط در باز بودن پیکر زنده است) و کارت گرادیانیِ `MediaGroup` برای بقیهٔ انواع + نام و حجم هر فایل. **بدون لگ روی FUSE:** هستهٔ خالص جدید `fs/PickerListing.kt` به‌ازای هر پوشه فقط **یک `listFiles()`** می‌زند (باگ v1.5.0 که برای شمردنِ هر زیرپوشه یک‌بار `listFiles()` می‌زد یعنی ۵۰ ضربه به دیسک پیش از نمایشِ اولین ردیف)؛ فایل‌ها با ترفند v1.3.1 از روی `KNOWN_FILE_EXTS` بدون stat تشخیص داده می‌شوند و فقط نام‌های بدون پسوند معلوم یک `isDirectory` می‌پردازند؛ `lastModified()` فقط در مرتب‌سازی «جدیدترین» خوانده می‌شود. `Android/data` و `Android/obb` با آیکون قفلِ canvas-drawn در لیست نمایش داده می‌شوند و ورود به آن‌ها همان توضیح شفافِ «فقط با Root/Shizuku» را می‌دهد (`Android/media` کاملاً آزاد است). نوار ثابت پایین: «X پوشه • Y فایل» + دکمهٔ برجستهٔ «استفاده از این پوشه».
- **`BackHandler` کامل:** Back اول جست‌وجو را می‌بندد، بعد یک سطح بالا می‌رود، در ریشهٔ حافظه به صفحهٔ حافظه‌ها برمی‌گردد و آنجا پیکر را می‌بندد — دیگر کل پنجره با یک Back بسته نمی‌شود.
- **هشدار انتخابِ کل حافظه:** اگر کاربر ریشهٔ کل حافظه را در حالی انتخاب کند که «شامل فایل‌های زیرپوشه‌ها» روشن است، یک دیالوگ کوتاه می‌پرسد: «ادامه» یا «خاموش کردن زیرپوشه‌ها» (`vm.setIncludeSubfolders(false)`) — اسکنِ بازگشتیِ کل حجم، دقیقه‌ها طول می‌کشد. انتخابگرهای مبدأ هشدار می‌دهند (`rootPickWarns = true`)؛ دیالوگ دسته‌ها نه، چون `includeSubfolders` سرنوشتِ مقصد نیست.

**اصلاح کشفِ حافظه‌های تقلبی (`fs/StorageVolumes.kt`):** پروبِ `/storage/*` دیگر `emulated` (والدِ شبیه‌سازیِ داخلی — ریشهٔ واقعی `/storage/emulated/<n>` جداگانه از `Environment.getExternalStorageDirectory()` می‌آید) و `self` (مزرعهٔ symlink سیستم) را به‌عنوان کارتِ حافظه اضافه نمی‌کند (`StorageVolumes.isFakeProbeVolume` خالص و تست‌پذیر)؛ نامزدهایی که `listFiles()` آن‌ها null است (نیمه‌سوارشده/بدون دسترسی) هم حذف شدند — کارتی که مرورش جز خطا چیزی نمی‌دهد نباید ساخته شود. `StorageVolumeInfo.canWrite` هم از `File.canWrite()` پر می‌شود.

**تست‌های JVM جدید:**

- `StorageVolumesTest`: پوشه‌های `emulated`/`self` (با هر بزرگی‌و‌کوچکی حروف) هرگز نامزدهای حافظه نیستند؛ ریشه‌های واقعی UUID نگه داشته می‌شوند؛ و حتی اگر تقلبی‌ای لغزَد، طبقه‌بند `/storage/emulated` و `/storage/emulated/0` را INTERNAL می‌دهد نه SD.
- `PickerListingTest` (جدید): قرارداد «هیچ آیتمی حذف نمی‌شود» با ۵۵ ورودی مخلوط (۳۰ پوشه + ۲۵ فایل)؛ پالایش مخفی‌ها؛ مرتب‌سازی طبیعی `a1 < a2 < a10`؛ جدیدترین با `setLastModified` واقعی؛ بزرگ‌ترین با اندازهٔ واقعی؛ حالت قفل‌شدهٔ `Android/obb` گم‌شده و حالت ناخوانا و خالیِ تمیز؛ breadcrumb از ریشه تا عمق ۲؛ تطابق جست‌وجوی بدون حساسیت به بزرگی حروف؛ حلقهٔ recents (بدون تکرار، سقف ۵، جدیدترین اول، نادیده‌گرفتن ورودی خالی).

**تست و نسخه:** versionCode 20 / versionName 1.5.1.

## 1.5.0 — 2026-12-01

«انتخابگر گرافیکی مدرن» — قفلِ حریم خصوصیِ پیکر سیستمی برای همیشه باز شد: همهٔ دکمه‌های انتخاب پوشه حالا یک انتخابگر گرافیکی تمیزِ درون‌برنامه‌ای باز می‌کنند که با دسترسی «همهٔ فایل‌ها»ی برنامه (`MANAGE_EXTERNAL_STORAGE`) مستقیم روی مسیرهای واقعی کار می‌کند و **هیچ کادر تایپ دستی مسیری ندارد**؛ پیکر رسمی اندروید (`OpenDocumentTree`) هم به‌عنوان گزینهٔ فرعی در منوی سه‌نقطهٔ همین انتخابگر باقی مانده است.

**چرا؟** گوگل از اندروید ۱۱ به بعد داخل اپ سیستمی DocumentsUI (`OpenDocumentTree`) انتخابِ ریشهٔ حافظه، پوشهٔ `Download` و بسیاری پوشه‌های لایهٔ اول را با پیام «برای محافظت از حریم خصوصی» سخت‌کدشده قفل کرده است — در حالی که برنامه همان لحظه با `MANAGE_EXTERNAL_STORAGE` اجازهٔ کامل خواندن/نوشتن روی همان مسیرها را دارد. راه‌حل اپ‌های حرفه‌ای (Material Files و...) همین است: مرورگر خودِ برنامه روی `java.io.File`.

**انتخابگر پوشهٔ گرافیکی درون‌برنامه‌ای (`ui/StorageBrowserSheet.kt` + `fs/StorageVolumes.kt`):**

- **شناسایی خودکار همهٔ حافظه‌ها (`fs/StorageVolumes.kt`، جدید):** روی Android 11+ از `StorageManager.storageVolumes` (با `volume.directory`، `isPrimary`/`isRemovable` و توضیح محلی‌شده) و روی اندروید ۸–۱۰ از ترکیب `Environment.getExternalStorageDirectory()` + ریشه‌های برگرفته از `getExternalFilesDirs(null)` (برش قبل از `/Android/data/`) + پروب `/storage/*`؛ حذف تکراری با مقایسهٔ canonical و ترتیب «داخلی اول، سپس حافظه‌های جداشدنی». دسته‌بندی هم pure و JVM-testable است: غیرجداشدنی → «حافظه داخلی»، جداشدنی + اثر `usb/otg/udisk` در مسیر یا توضیح → «فلش USB»، بقیه → «کارت SD». حجم کل/خالی هر حافظه با `File.totalSpace/usableSpace` (همان `statfs(2)` که `StatFs` می‌خواند — قابل تست روی JVM).
- **شیت گرافیکی تمام‌عیار (`StorageBrowserSheet`):** کارت‌های حافظه در بالا («حافظه داخلی» / «کارت SD» / «فلش USB» با فضای آزاد هرکدام) برای جابه‌جایی یک‌ضربه‌ای؛ نوار مسیر کلیکی (Breadcrumb) «حافظه داخلی › Download › …» با دکمهٔ یک‌سطح‌بالا؛ ردیف میانبر لایهٔ اول (`Download`، `DCIM`، `Pictures`، `Movies`، `Music`، `Documents`) وقتی روی ریشهٔ یک حافظه هستید؛ لیست پوشه‌ها با آیکون پوشهٔ canvas-drawn + تعداد آیتم‌ها، مرتب‌سازی طبیعی (`Paths.compareNatural`) و بارگذاری روی `Dispatchers.IO`؛ پوشه‌های خالی/خطا/قفل هر کدام توضیح اختصاصی دارند.
- **«+ پوشه جدید»:** نام با `Paths.safeFilenameStem` پاک‌سازی و با `Paths.uniqueDestination` (که هرگز رونویسی نمی‌کند، همان قرارداد «name (1)» موتور انتقال) ساخته می‌شود و مرورگر بلافاصله داخل پوشهٔ تازه می‌رود.
- **گارد `Android/data` و `Android/obb`:** این دو در اندروید ۱۱+ در سطح کرنل برای همهٔ اپ‌ها بسته‌اند؛ انتخابگر به‌جای لیست خالی، توضیح روشن «فقط با Root/Shizuku باز می‌شوند» نشان می‌دهد (`StorageVolumes.isOsLockedDir`).
- **دکمهٔ برجستهٔ «استفاده از این پوشه»** مسیر واقعی را به فراخواننده برمی‌گرداند؛ منوی سه‌نقطهٔ بالای شیت هم «باز کردن با فایل‌منیجر سیستم» را نگه می‌دارد (همان `OpenDocumentTree` قبلی + `TreeUriResolver`).
- **اتصال یکپارچه:** هر سه نقطهٔ انتخاب پوشه — دکمهٔ «انتخاب پوشه» در `HomeSetupScreen`، «تغییر پوشه» در هدر `SortScreen` و «مرور» دیالوگ دسته (`CategoryDialog`) — این شیت را باز می‌کنند. در دیالوگ دسته، شیت روی دیالوگ باز می‌شود و مسیر برگشتی همان‌جا نوشته می‌شود (دیالوگ باز می‌ماند). ViewModel دو ورودی عمومی تازه دارد: `applySourcePickedPath` / `applyCategoryPickedPath`.
- **آیکون پوشه canvas-drawn است** (مثل undo/mute در v1.2.0) تا وابستگی ~10 مگابایتی `material-icons-extended` به APK اضافه نشود.

**اصلاح `FeedSeekbar` (`FeedScreenParts.kt`):** `durMs` حالا داخل `remember { mutableFloatStateOf(0f) }` نگه داشته می‌شود و در حلقهٔ poll هر ۲۰۰ms به‌روزرسانی می‌شود — خواندن مستقیم `player.duration` در composition حالت snapshot نیست، پس وقتی مدت‌زمان دیرتر آماده می‌شد (`autoplay = false` یا ویدیوی دیربارگذاری) recomposition هرگز اتفاق نمی‌افتاد و نوار Seek ظاهر نمی‌شد؛ حالا به‌محض آماده‌شدن `player.duration` (حداکثر ۲۰۰ms بعد) نوار روی صفحه می‌آید.

**تست و نسخه:**

- تست‌های JVM جدید `StorageVolumesTest`: dedupe با canonical، رد مسیرهای گمشده/فایل، دسته‌بندی داخلی/SD/USB (با flag معلوم، ناشناخته و اثر توضیح)، گزارش حجم واقعی و `-1` برای مسیر گمشده، میانبرهای لایهٔ اول با مرتب‌سازی طبیعی، و گارد قفل `Android/data|obb` برای مسیرهای درست و اشتباه.
- versionCode 19 / versionName 1.5.0.

## 1.4.2 — 2026-12-01

«چک آیکون مستقل از مسیر» — اصلاح آخرین گامِ قرمزِ CI؛ این نسخه فقط اصلاح CI است و کد اپ نسبت به `v1.4.1` دست‌نخورده مانده. در تگ `v1.4.1` خودِ APK کامل و امضاشده ساخته می‌شد (تست‌ها و `assembleRelease` سبز بودند و وجود فایل `app-release.apk` یعنی چهار secret امضا تنظیم‌اند) و فقط گام «Verify raster launcher PNGs» به‌دلیل grep وابسته به مسیرِ بسته‌بندی‌شده قرمز می‌شد — و چون گام Upload بعد از آن است، APK هرگز به Release ضمیمه نمی‌شد و صفحهٔ `v1.4.1` خالی ماند:

**اصلاح CI:**

- **چک PNG داخل APK حالا مستقل از مسیر است (`release-apk.yml` + میرور `docs/release-apk.yml`):** با `isShrinkResources = true`، بهینه‌ساز منابعِ AGP/aapt2 مسیر فایل‌های داخل `res/` را کوتاه می‌کند (`res/mipmap-mdpi/ic_launcher.png` → چیزی مثل `res/u3.png`)؛ پس grep قبلی که دنبال `res/mipmap-${D}(-v4)?/ic_launcher\.png` می‌گشت حتی وقتی هر ۵ PNG واقعاً داخل APK بودند پیدایشان نمی‌کرد و هر پنج دانسیته را «missing» گزارش می‌کرد. حالا بلوکِ منبعِ `mipmap/ic_launcher` از خروجی `aapt2 dump resources` استخراج و برای عیب‌یابی کامل در لاگ چاپ می‌شود (`=== mipmap/ic_launcher resource block ===`) و برای هر دانسیته فقط چک می‌شود که پیکربندیِ `(mdpi…)` به فایلی با پسوند `.png` (یا `type=PNG`) اشاره کند — مستقل از اسمِ بسته‌بندی‌شده. الگوی awk عمداً بدون فاصلهٔ اجباری پیش از `mipmap/` نوشته شده تا با aapt2 37.0.0 هم سازگار باشد که منابع را با پیشوند پکیج (`com.mohammadjafari.sortview:mipmap/ic_launcher`) چاپ می‌کند؛ مرز بلوک هم طوری بسته می‌شود که مدخل‌های `ic_launcher_round` داخل بلوک `ic_launcher` نمی‌لغزند. منطقِ جدید پیش از push با پنج سناریوی شبیه‌سازی‌شدهٔ خروجی aapt2 روی mawk 1.3.4 (همان awk اجراکننده‌های ubuntu-latest) تست شد: مسیر کوتاه‌شده با پیشوند پکیج، مسیر کلاسیک `-v4`، سبک `type=PNG`، عدم‌لغزیدن `ic_launcher_round`، و حالتِ «PNG واقعاً حذف‌شده» که باید صداقتاً قرمز بماند.
- versionCode 18 / versionName 1.4.2. (Release تگ `v1.4.1` به‌خاطر همین گام قرمز بدون APK ماند؛ `v1.4.2` اولین انتشارِ سبزِ کامل بعد از اصلاح است.)

## 1.4.1 — 2026-12-01

«اصلاح بیلد» — ریشهٔ واقعیِ قرمزیِ CI از v1.4.0 پیدا و بسته شد (بیلد در همان ثانیه‌های اولِ اولین اجرای Gradle می‌مُرد و حتی به `assembleRelease` نمی‌رسید) به‌همراه فقط‌خواندنی‌شدن مسیر دسته‌ها:

**اصلاحات بیلد CI:**

- **ریشهٔ واقعیِ خرابی CI: `java.awt` داخل `android/app/build.gradle.kts` (بازنویسی به `buildSrc`):** وقتی افزونهٔ اندروید (AGP) اعمال می‌شود، کلاس‌پاثِ کامپایلِ اسکریپتِ Kotlin DSL به‌گونه‌ای تغییر می‌کند که کلاس‌های `java.desktop` (مثل `BufferedImage`) دیگر در اسکریپت قابل‌حل نیستند — تسکِ `generateLauncherPngs` نسخهٔ ۱.۴.۰ که با `java.awt.image.BufferedImage` در خودِ `build.gradle.kts` نوشته شده بود، هر اجرای Gradle (حتی `testDebugUnitTest`) را در فاز کامپایلِ اسکریپت با ۲۴ خطای `Unresolved reference: awt` می‌کُشت. حالا کل کد رندر به **`android/buildSrc/src/main/kotlin/sortviewbuild/LauncherPngRenderer.kt`** (کامپایل عادی Kotlin با JDK کامل) منتقل شد و تسک فقط `LauncherPngRenderer.render(px, out)` را صدا می‌زند؛ خودِ رندرر headless AWT را ست می‌کند، idempotent است و بعد از هر `ImageIO.write` بررسی می‌کند PNG واقعاً با حجم ≥ ۱۰۰ بایت نوشته شده، وگرنه بیلد آشکارا شکست می‌خورد.
- **مقاوم‌سازی ثبت تسک‌ها:** هر دو تسکِ سفارشی ابتدا با `TaskProvider` تایپ‌شده ثبت می‌شوند (`val downloadVazirmatn = tasks.register(...)`, `val generateLauncherPngs = tasks.register(...)`) و اتصال به `preBuild` با مرجع تایپ‌شده (نه رشته) در انتهای فایل است — ثبت پیش از استفاده و مستقل از ترتیب؛ `val resDir = file("src/main/res")` هم پیش‌محاسبه‌شده بیرون تسک و حلقهٔ استاندارد `for ((density, px) in launcherPngSizes)` به‌جای `forEach`/`return@forEach`.
- **`res/raw/keep.xml` (جدید):** چون `minSdk = 26` است و `mipmap-anydpi-v26/ic_launcher.xml` همهٔ دستگاه‌های پشتیبانی‌شده را پوشش می‌دهد، Resource Shrinker بیلد release می‌تواند ۵ PNG رستری آیکون را «بلااستفاده» حذف یا به ۱×۱ تبدیل کند — همان PNGهایی که رفع کرش دانلود کروم (v1.4.0) به آن‌ها وابسته است. `tools:keep="@mipmap/ic_launcher"` هر پنج دانسیته را پین می‌کند.
- **بررسی آیکون داخل APK از جدول منابع واقعی (`release-apk.yml` + میرور `docs/release-apk.yml`):** شرط قبلی `unzip -l | grep "res/mipmap-${D}/ic_launcher.png"` همیشه شکست می‌خورد چون aapt2 پوشه‌های دانسیته را با پسوند `-v4` بسته‌بندی می‌کند (`res/mipmap-mdpi-v4/ic_launcher.png`). حالا با `aapt2 dump resources` جدول منابع واقعی APK چک می‌شود (با fallback `unzip -l`) و برای هر ۵ دانسیته باید مسیر `res/mipmap-<D>…/ic_launcher.png` ثبت باشد؛ مسیر APK هم از `app-release.apk` ثابت به glob `app-release*.apk` رفت (بدون secret اسم فایل `app-release-unsigned.apk` است) و گام «Verify signature» هم به همان glob متصل شد.

**UI:**

- **دیالوگ دسته (`CategoryDialog` در `SortScreen.kt`):** کادر مسیر پوشه فقط‌خواندنی شد (`readOnly = true` — فقط نمایش مسیر انتخاب‌شده) و دکمهٔ Browse به Button پرشدهٔ اصلی ارتقا یافت؛ انتخاب پوشهٔ دسته هم مثل بقیهٔ اپ فقط از فایل‌منیجر رسمی اندروید.

**بیلد و نسخه:**

- versionCode 17 / versionName 1.4.1. (تگ `v1.4.0` روی کامیتِ خرابِ CI زده شده بود؛ `v1.4.1` اولین تگِ بعد از اصلاح بیلد است.)

## 1.4.0 — 2026-12-01

«پیکر رسمی اندروید + کارت SD» — صفحهٔ مرور پوشهٔ دست‌ساز حذف شد و همه‌جا پیکر فایل‌های رسمی خود اندروید نشسته است؛ کارت حافظه و USB-OTG از همان فایل‌منیجر گرافیکی سیستم انتخاب می‌شوند و چهار موردِ جاماندهٔ v1.3.1 هم بسته شد:

**انتخاب پوشه با فایل‌منیجر رسمی اندروید (SAF):**

- **حذف کامل `FolderPickerScreen`:** صفحهٔ مرور پوشهٔ دست‌ساز (فیلد تایپ مسیر، چیپ‌های میان‌بر، لیست `File.listFiles()`) و همهٔ ارجاعاتش (`showFolderPicker`، `pickerTarget`، `pickerError`، `pickerStartPath`، `dismissFolderPicker`) حذف شدند. هر دکمهٔ «انتخاب پوشه» — پوشهٔ مبدأ در `HomeSetupScreen` و `SortScreen` و دکمهٔ Browse دیالوگ دسته — حالا `ActivityResultContracts.OpenDocumentTree()` را اجرا می‌کند؛ پیکر گرافیکی خود اندروید باز می‌شود و کاربر از حافظهٔ داخلی، **کارت SD** یا **فلش OTG** انتخاب می‌کند (حتی می‌تواند همان‌جا پوشهٔ جدید بسازد) و «استفاده از این پوشه» را می‌زند.
- **`fs/TreeUriResolver.kt` (جدید + تست JVM):** `treeUri` برگشتی دقیقاً به مسیر واقعی تبدیل می‌شود — `primary:` به `Environment.getExternalStorageDirectory()`، `home:` به زیرپوشهٔ `Documents`، و UUID کارت حافظه (مثل `9016-4EF8:Photos/2026`) با `StorageManager.storageVolumes` و `volume.directory` در اندروید ۱۱+ و از راه `getExternalFilesDirs` (برش قبل از `/Android/data/`) و پروب `/storage/<UUID>` در اندروید ۸–۱۰. ارائه‌دهندهٔ غیرمحلی (مثل Google Drive) یا والیومِ نگشت‌نیافته با پیام روشنِ «فقط پوشه‌های حافظهٔ گوشی یا کارت SD پشتیبانی می‌شوند» رد می‌شود. مجوز پایدار (`takePersistableUriPermission`) هم گرفته می‌شود؛ البته موتور `File`-محور با `MANAGE_EXTERNAL_STORAGE` روی هر دو حافظه مستقیم کار می‌کند. یک راهنمای یک‌خطی زیر دکمه هم توضیح می‌دهد که در اندروید ۱۱+ سیستم اجازهٔ انتخاب «ریشهٔ خام» حافظه یا خود `Download` را نمی‌دهد (رفتار استاندارد).
- **تست‌های JVM جدید:** `TreeUriResolverTest` (پارس `primary:`، `primary:DCIM/Camera`، `home:Notes`، `9016-4EF8:`، `9016-4EF8:Photos/2026`، رد شناسه‌های بد و نگاشت والیوم‌ها) و `UndoSealFastPathTest` (قراردادِ بسته‌شدن فوری دسته روی انتقال زیر ۱ میلی‌ثانیه).
- **جابه‌جایی تیک «شامل زیرپوشه‌ها»:** چک‌باکسِ قبلی داخل صفحهٔ حذف‌شده بود؛ حالا یک **سوییچ** تمیز «شامل فایل‌های زیرپوشه‌ها» زیر کارت پوشهٔ مبدأ در `HomeSetupScreen` است و با تغییرش (`setIncludeSubfolders`) پوشه دوباره اسکن می‌شود. انتخاب پوشهٔ جدید هم دیگر این تیک را ریست نمی‌کند.

**انتقال سریع‌تر روی کارت SD (`TransferEngine`):**

- در `tryRenameSameVolume` اگر `ATOMIC_MOVE` روی فایل‌سیستم FUSE/exFAT/FAT32 خطا داد، قبل از افتادن به کپی کاملِ چندثانیه‌ای، یک‌بار `Files.move(..., REPLACE_EXISTING)` معمولی امتحان می‌شود — چون مقصد placeholder صفرِ بایتیِ خود اپ است، هیچ‌وقت فایل دیگری بازنویسی نمی‌شود و **جابه‌جایی داخل خود کارت SD آنی** انجام می‌شود. تشخیص «هم‌والیومی بودن» با `Paths.sameStorageVolume` (کلید والیوم از مسیر canonical: `/storage/emulated/<n>` در برابر `/storage/<UUID>`)؛ انتقال بین حافظهٔ داخلی و SD همچنان به‌صورت امن به `copyExclusiveThenRemove` (کپی + تأیید حجم + حذف) می‌رود.

**چهار اصلاح جاماندهٔ v1.3.1:**

- **رفع کرش گوگل کروم هنگام دانلود APK:** APK تا حالا فقط `mipmap-anydpi-v26/ic_launcher.xml` داشت و هیچ PNG رستری در هیچ دانسیته‌ای — کروم در پایان دانلود (و صفحهٔ Downloads/نصب روی بعضی گوشی‌ها) کرش می‌کرد. تسک Gradle جدید `generateLauncherPngs` (وابسته به `preBuild`) لوگوی SortView (کاشی `#3D5AF1` + گرید ۲×۲ + فلش سفید، Anti-Aliased با `BufferedImage`/`Graphics2D`) را در ۵ سایز استاندارد می‌سازد: `mipmap-mdpi` (۴۸px)، `hdpi` (۷۲)، `xhdpi` (۹۶)، `xxhdpi` (۱۴۴)، `xxxhdpi` (۱۹۲) — آیکون تطبیقی anydpi-v26 سر جایش ماند. در `release-apk.yml` هم بعد از `assembleRelease` با `unzip -l` حضور هر ۵ فایل داخل APK چک می‌شود و نبودشان بیلد را Fail می‌کند.
- **رفع قفل ۱۵ ثانیه‌ای Undo روی انتقال‌های سریع:** در `SortViewModel.onTransferFinished()` و `onTransferError()` بلافاصله بعد از ثبت نتیجه `if (engine.isIdle() && undo.sealIfQueueIdle()) refreshUndoState()` اجرا می‌شود و در ابتدای `undoFeedSend` (روی Main) اگر صف خالی است یک‌بار `reconcileOrphanedTransfers()` + seal رخ می‌دهد — با ادغام (conflation) `StateFlow` در انتقال‌های زیر ۱ میلی‌ثانیه (rename)، دستهٔ Undo دیگر بازِ باز نمی‌ماند و دکمهٔ Undo معطل ۱۵ ثانیه نمی‌شود.
- **رفع ۲ باگ `FeedScreen`:** حین اسکن پوشه (`st.scanning == true` و لیست خالی) دیگر پیام اشتباه «همه فایل‌ها مرتب شدند!» دیده نمی‌شود؛ `CircularProgressIndicator` + «در حال بارگذاری پوشه…» + شمارندهٔ فایل‌های یافت‌شده نمایش داده می‌شود. دکمهٔ Undo ستون کناری هم بعد از `undoFeedLast()` بلافاصله `hidden = hidden - restored` را اجرا می‌کند تا کنسل‌کردن ارسالِ زیر ۲۰۰ میلی‌ثانیه فوراً فایل را برگرداند (بدون Refresh دستی).
- **رفع کش آواتار دسته:** نام فایل آواتار با timestamp یکتا ساخته می‌شود (`<md5>_<timestamp>.jpg`) تا عوض‌کردن عکس یک دسته کلید کش Coil را عوض کند و عکس قدیمی تا ری‌استارت باقی نماند (فایل قبلی طبق کد موجود پاک می‌شود).

**بیلد و نسخه:**

- versionCode 16 / versionName 1.4.0.
- مجموع تست‌های JVM: **۸۱ سبز** (۶۷ قبلی + ۱۰ تست `TreeUriResolver` + ۴ تست `UndoSealFastPath`).

## 1.3.1 — 2026-11-30

«همگام‌سازی بی‌صدا» — برگشت به اپ بعد از جابه‌جایی فایل‌ها در بیرون (اپ دیگر، کامپیوتر یا فایل‌منیجر) دیگر صفحه را سفید نمی‌کند؛ تغییرات بیرونی پوشه بدون اسکن کامل و بدون فلش به فهرست می‌رسد، انتهای Undo هم دیگر کل پوشه را دوباره اسکن نمی‌کند، و اسکن پوشه‌های بزرگ سریع‌تر شده است:

**همگام‌سازی بی‌صدا با تغییرات بیرونی پوشه (ON_RESUME):**

- **اثر انگشت سطح‌بالای پوشه:** انتهای هر اسکن و هر تغییر درون‌برنامه‌ای (پایان انتقال‌ها، برگشتِ Undo) یک اثر انگشتِ فقط‌اسم از سطح بالای پوشه‌ی منبع گرفته می‌شود (`Paths.topLevelFingerprint` — یک readdir بدون هیچ stat). Observer مربوط به ON_RESUME در MainActivity با `refreshIfFolderChanged()` همین اثر انگشت را با دیسک مقایسه می‌کند و فقط روی تغییرِ واقعیِ بیرونی اسکن بی‌صدا را بیدار می‌کند؛ اگر اسکنی، ریسکنِ بی‌صدایی یا آرام‌شدنِ Undo در جریان باشد، چک رد می‌شود تا با کاری که اپ خودش انجام می‌دهد رقابت رخ ندهد.
- **اسکن بی‌صدا بدون سفیدشدن لیست:** `rescanSilently()` همان قرارداد فیلتر/مرتب‌سازی اسکن اصلی را دارد ولی فهرستِ زنده تا آماده‌شدن فهرستِ تازه روی صفحه می‌ماند — انتخاب‌ها و کش تامبنیل باقی می‌مانند و گرید و پیجرِ فید فقط سطرهای تازه را جابه‌جا می‌کنند. خط وضعیت با «Loading folder…» باز می‌شود و روی پیامِ تازه‌ی «Ready — {n} files in {s}s» می‌نشیند (هر دو زبان). پوشه‌ای که حین غیبت اپ حذف یا ناخوانا شده باشد لیستِ قدیمی را نگه می‌دارد و همان پیامِ رفرش دستی را نشان می‌دهد — هرگز صفحه‌ی خالی.
- **انتهای Undo دیگر اسکن کامل نمی‌خواهد:** قبلاً بعد از هر Undo برای ظاهرشدن فایل برگشته، اسکن کامل پوشه اجرا می‌شد — در پوشه‌ی بزرگ یعنی چند ثانیه صفحه‌ی خالی و پاک‌شدن کش تامبنیل برای برگرداندن یکی دو فایل. حالا `FeedRestoreMerger` (کلاس خالص + تست JVM) فایل‌های برگشته را مستقیم در لیستِ زنده ادغام می‌کند: مسیر تکراری دوباره اضافه نمی‌شود، مسیرهای `hiddenPaths` (ارسال‌های در جریان که UI خودش مدیریتشان می‌کند) انداخته می‌شوند، خروجی با همان مقایسه‌گرِ اسکنر (`Filters.compare`) مرتب می‌شود و اگر چیزی عوض نشده باشد همان وهله‌ی اصلی برگردانده می‌شود (no-op برای برابری state در Compose). ادغام با `Paths.isInsideFolder` و فیلتر پسوند گیت می‌شود؛ bump نسخه‌ی تامبنیل اسکرول‌برگشت فید را دوباره مسلح می‌کند و ردیف را از حالت پنهان بیرون می‌آورد (Undo ستون کناری خودش unhide نمی‌کند).

**اسکن سریع‌تر (بهینه‌سازی FolderScanner):**

- نام‌هایی با پسوند شناخته‌شده (`KNOWN_FILE_EXTS` — اجتماع جدول پسوندهای همه‌ی گروه‌ها در MediaTypes) استتِ دوم `isFile()` را نمی‌گیرند؛ روی اندروید ۱۱+ هر stat از روی FUSE می‌گذرد و برای پوشه‌های پرمدخل گران است.
- پیمایش بازگشتی از پوشه‌های سیستمی/کش (`.thumbnails`، `cache`، درخت خصوصی `Android/` و امثال آن) که می‌توانند ده‌ها هزار مدخل داشته باشند عبور نمی‌کند؛ در حالت غیربازگشتی ضمانت کامل `isFile()` سر جایش است (پوشه‌ای که اسمش پسوند دارد فایل حساب نمی‌شود).

**تست‌ها و بیلد:**

- تست JVM جدید: `FeedRestoreMergerTest` (۱۱ تست) — ترتیب طبیعی مثل اسکنر (d2 پیش از d10)، عدم تکرار مسیرِ موجود، drop در `hiddenPaths`، no-op با وهله‌ی اصلی، حالت TYPE (اول پسوند، بعد نامِ طبیعی داخل گروه)، قراردادهای `topLevelFingerprint` (حساس به افزودن/حذف/تغییرنام در سطح بالا، پایدار مقابل ریسکن و ویرایشِ محتوای فایل، null برای پوشه‌ی ناموجود/ناخوانا) و گیتِ عمق/بازگشتی `isInsideFolder`.
- مجموع تست‌های JVM: **۶۷ سبز** (اجرای محلی: JDK 21 / Gradle 8.10.2 / AGP 8.7.3).
- versionCode 15 / versionName 1.3.1.

# تاریخچه تغییرات — پورت اندروید سورت‌ویو

نسخه‌گذاری این پورت از دسکتاپ مستقل است (قرارداد بند ۹ ROADMAP).

## 1.3.0 — 2026-11-30

«اینستاگرام لوکال — فاز ۲» — رفع ۷ باگ فنیِ ممیزی‌شده‌ی نسخه‌ی 1.2.0 + بازطراحی کامل شیت ارسال و داک سریع با تصویر پروفایل دایره‌ای برای هر دسته (گزارش تست شبیه‌ساز کاربر + ممیزی خط‌به‌خط v1.2.0):

**رفع باگ‌های ممیزی v1.2.0 (بند ۱):**

- **دکمه‌ی Undo ستون کناری که هرگز کار نمی‌کرد:** دکمه به `undoFeedSend(currentFile.path)` وصل بود؛ اما بعد از هر ارسال، فید خودکار به فایل بعدی می‌رود و فایلِ روی صفحه هرگز همان فایلِ منتقل‌شده نیست — پس `popRoundContaining` هیچ‌وقت چیزی پیدا نمی‌کرد و همیشه «چیزی برای برگرداندن نیست» می‌داد. حالا پشته‌ی `FeedUndoStack` (کلاس خالصِ جدید + تست JVM) مسیر فایل‌های واقعاً ارسال‌شده را نگه می‌دارد؛ دکمهٔ Undo با `vm.undoFeedLast()` آخرین فایلِ ارسال‌شده را برمی‌گرداند، با بج عددی (تعداد قابل بازگردانی)، و فید با `animateScrollToPage` خودش به همان فایلِ برگشته اسکرول می‌کند. Undo داخل Snackbar هم همان مسیر را از پشته برمی‌دارد تا دوبار بازیابی رخ ندهد.
- **فیلتر نوع `OTHER` که PDFها و آرشیوها را غیب می‌کرد:** تنظیمات فید ۴ چیپ دارد ولی `MediaGroup` نه گروه دارد؛ شرط `group.name in filter` باعث می‌شد با خاموش‌کردن یک چیپ (مثلاً صدا)، همه‌ی DOC/ARCHIVE/CODE/SUB/EXE با وجود تیک «سایر» از فید حذف شوند. نگاشت `typeBucket` همه‌ی گروه‌های غیررسانه‌ای را به «OTHER» می‌برد (FeedTypeFilter.kt + ۵ تست رگرسیون).
- **سوییچ زبان «پیروی از سیستم» و رقابت `recreate()`:** (الف) حالت سیستم حالا با مقدار صریح `"system"` ذخیره می‌شود و `AndroidPrefs.peekLanguage` روی آن short-circuit می‌کند — دیگر زبانِ قدیمیِ دستگاه که `saveConfig` در اولین اجرا داخل config.json نوشته بود، بعد از انتخاب «سیستم» زنده نمی‌شود؛ (ب) در `setAppLanguage` ابتدا فایل روی `Dispatchers.IO` نوشته می‌شود و فقط بعد از اتمامِ ذخیره، StateFlow تغییر می‌کند — قبلاً `recreate()` قبل از نوشتن دیسک اجرا می‌شد و تغییر زبان فقط با ضربه‌ی دوم اعمال می‌شد. جدول تصمیم در `resolvedLanguageOverride` (تست JVM) پین شده است.
- **خطای هم‌زمانی و بازگشت زودهنگام در `undoFeedSend`:** `popRoundContaining` که موتور Undo را تغییر می‌دهد از روی `Dispatchers.IO` به `Main.immediate` منتقل شد تا با بقیه‌ی دست‌کاری‌های هماهنگ‌کننده رقابت نکند، و حلقه‌ی انتظار حالا تا `!engine.isIdle() || undo.hasOpenBatch` صبر می‌کند (قبلاً `isIdle` چند میلی‌ثانیه قبل از بسته‌شدن batch درست می‌شد و Undo ناموفق می‌ماند).
- **تداخل «دسته‌ی جدید» با اسکن بازگشتی:** نام دسته با `Paths.safeFilenameStem` پاک‌سازی می‌شود (`/` و `..` مسیر قاچاق نمی‌کنند) و پوشه‌ی پیش‌فرض دسته‌ی ساخته‌شده از داخل فید در **هم‌سطحِ پوشه‌ی مبدأ** (والد آن) ساخته می‌شود نه داخل آن — با حالت «شامل زیرپوشه‌ها» فایل‌های منتقل‌شده دیگر در اسکن بعدی به فید برنمی‌گردند.
- **گارد امنیتی فایل اجرایی + بازگشت نمایشگر داخلی:** دکمه‌ی «باز کردن با» در فید برای پسوندهای `EXECUTABLE_OPEN_EXTS` (قرارداد امنیتی دسکتاپ) دیالوگ تأیید «اجرای این فایل؟» نشان می‌دهد؛ برای فایل‌های صوتی هم در دسترس است (کدکی که ExoPlayer باز نکند، راه خروج دارد)؛ و برای PDF و متن/کد/زیرنویس، ضربه روی صفحه‌ی پوستر **نمایشگر داخلی** (`PreviewDialog` با `PdfPagerPane`/`TextPane`) را باز می‌کند — کاربر برای فایل‌هایی که خود اپ رندر می‌کند بیرون انداخته نمی‌شود.
- **اصلاحات تکمیلی:** `BackHandler` گرید حالا وقتی حالت چندانتخابی خاموش است کاربر را به صفحه‌ی مدیریت برمی‌گرداند (نه بستن کل اپ)؛ فیلد فیلتر پسوند (`.jpg,.mp4,…`) به `HomeSetupScreen` هم اضافه شد؛ متغیر بلااستفاده `sendingPath` حذف شد؛ و تسک `downloadVazirmatn` دانلود فونت را با **SHA-256 پین‌شده** تأیید می‌کند (آینه‌ی خراب/دستکاری‌شده بیلد را شکست می‌دهد).

**تصویر پروفایل دسته‌ها + شیت ارسال اینستاگرامی (بند ۲ و ۳ گزارش کاربر):**

- **کامپوننت مشترک `CategoryAvatar`:** اگر کاربر برای دسته عکس گذاشته باشد، آن عکس (کویل، دایره‌ای) وگرنه دایره‌ی رنگیِ پایدار (هش مسیر دسته روی پالت ۱۰رنگی) با حرف اول نام دسته. عکس با `PickVisualMedia` (بدون مجوز اضافه) انتخاب، مربعی ۲۵۶×۲۵۶ برش و به‌صورت کپی خصوصی در `filesDir/category_avatars/` ذخیره می‌شود — پاک‌شدن یا جابه‌جایی عکس اصلی در گالری هیچ‌وقت آواتار را نمی‌بندد. نگاشت در `FeedPrefs.categoryAvatars` (android_prefs.json — هرگز config.json، قرارداد ۱).
- **شیت ارسال دقیقاً شبیه Share اینستاگرام:** نوار جست‌وجو همیشه بالای شیت + گرید ۴ستونه از آواتارهای دایره‌ای ۶۴dp با نام دسته زیرشان (بدون مسیرهای خام `/storage/...`)؛ ترتیب: سنجاق‌شده‌ها، پرکاربردها (`categoryUsage` جدید)، بعد ترتیب کانفیگ. یک ضربه = ارسال فوری و بستن شیت؛ **لمس طولانی** روی هر آواتار (یا هر دکمه‌ی داک سریع) منوی عملیات باز می‌کند: مقصد سوایپ چپ/راست، سنجاق/برداشتن از داک، انتخاب تصویر، حذف تصویر. آخرین خانه‌ی گرید دایره‌ی «+» است که فیلد ساخت دسته را فوکوس می‌کند (یا نامِ تایپ‌شده را همان لحظه می‌سازد).
- **آواتار در کل اپ:** ردیف دسته‌های صفحه‌ی مدیریت (ضربه روی آواتار = تعویض عکس، منوی سه‌نقطه = حذف عکس)، کارت‌های جدید سوایپ چپ/راست در صفحه‌ی مدیریت (کارت با فلش + آواتار + نام دسته؛ منوی انتخاب هم آواتاردار است)، استیکر وسط صفحه حین کشیدن فایل، و دو «قرص» راهنمای ظریف بالای داک فید (`← دسته` / `دسته →`) که مقصدهای سوایپ را همیشه جلوی چشم نگه می‌دارند.

**داک سریع بزرگ‌تر و حس Reels (بند ۲ گزارش کاربر):**

- **دکمه‌های انتقال سریع از چیپ‌های ۳۲dp متنی به آواتارهای دایره‌ای ۵۶dp با نام زیرشان** ارتقا یافت — ناحیه‌ی لمس هر خانه حدود ۷۶×۸۵dp است (بیش از حداقل ۴۸dp اندروید) و ردیف در سرریز اسکرول می‌شود. لمس طولانی = منوی عملیات همان دسته.
- **کلید «نوار میان‌برهای سریع»** در تنظیمات فید (`showQuickDock`): اگر کاربر فقط با سوایپ و دکمه‌ی ارسال راحت است، پایین صفحه کاملاً خلوت می‌شود.
- **نگه‌داشتن انگشت روی ویدیو/صدا = پخش با سرعت ۲×** (مثل Reels) با نشانگر «▶▶ ۲×» بالای صفحه تا رهاکردن؛ فشردنِ معمولی همچنان play/pause می‌زند و حرکت/زوم دستِ ۲x را خنثی می‌کند.
- **ستون دکمه‌های کناری از وسط صفحه به پایین‌راست (بالای نوار Seek/داک)** منتقل شد (`BottomEnd`) — دیگر روی مرکز ویدیو نمی‌افتد؛ کپشن سمت راست ۷۶dp فاصله‌ی امن دارد.
- **نوار بالا:** فقط **نام پوشه** (نه مسیر کامل) + شمارنده‌ی پیشرفت «۱۴ / ۱۲۰ • منتقل‌شده: ۳».
- **راهنمای یک‌باره‌ی سوایپ:** اولین ورود به فید وقتی سوایپ‌ها خالی‌اند، یک دیالوگ کوتاه «ارسال سریع با کشیدن» نشان داده می‌شود (تنظیم سوایپ / متوجه شدم)؛ پرچم `swipeGuideSeen` در android_prefs.json.

**تست‌ها و بیلد:**

- تست‌های JVM جدید: `FeedUndoStackTest` (ترتیب پشته، حذف تک‌مسیر، جابه‌جایی ارسال مجدد)، `FeedTypeFilterTest` (نگاشت OTHER برای DOC/ARCHIVE/CODE/SUB/EXE)، `PrefsLanguageTest` (قرارداد `"system"`) و توسعه‌ی `FeedPrefsTest` برای فیلدهای v1.3.0.
- `versionCode 14` / `versionName 1.3.0`؛ R8 و shrink مانند v1.2.0 فعال می‌مانند.

## 1.2.0 — 2026-11-29

«اینستاگرام لوکال» — رفع هر پنج باگ فید گزارش‌شده در ممیزی نسخه‌ی 1.1.0 + صفحه‌ی مدیریت تازه + کاهش نصفی حجم APK:

**رفع باگ‌های فوری فید (ممیزی v1.1.0 — بند ۱):**

- **قفل اسکرول روی عکس‌ها:** `FeedImagePage` از `transformable` بدون `canPan` استفاده می‌کرد؛ در Compose مقدار پیش‌فرض `canPan=true` است و کشیدن تک‌انگشتی روی عکس زوم‌نشده توسط همین دتکتور بلعیده می‌شد — VerticalPager دیگر روی عکس‌ها اسکرول نمی‌شد و سوایپ چپ/راست هم کار نمی‌کرد. حالا `canPan = { scale > 1.01f }`: در ۱x درگ به پیجر می‌رسد و بعد از زوم، پن برداری می‌برد. دوضربه هم بین 1x و 2.5x زوم می‌زند (حس اینستاگرام).
- **سیاه‌شدن ویدیو و ربایش Surface:** فعال‌سازی `PlayerView` حالا فقط وقتی است که صفحه BOTH حالت settled داشته باشد و ExoPlayer دقیقاً همان فایل را در اختیار داشته باشد (`settledPage == idx && playingPath == path`)؛ حین درگ، صفحه‌ی قبلی پوستر نشان می‌دهد نه سطح ویدیو. `AndroidView` با `onRelease = { it.player = null }` تمیز می‌شود و رندر روی `TextureView` انجام می‌شود — دیگر وسط سوایپ، ویدیوی قبلی روی صفحه‌ی جدید نمی‌افتد و «فقط صدا با تصویر سیاه» رخ نمی‌دهد.
- **Undo در حال رقابت + غیب‌شدن فایل در ارسال به پوشه‌ی تکراری:** (الف) ارسالِ هنوز در تأخیر ۲۰۰ms در `pendingSends` ثبت می‌شود و دکمه‌ی Undo آن را همان لحظه لغو می‌کند (سبک Gmail) — دیگر «چیزی برای برگرداندن نیست» یا برگشتن فایلِ اشتباهی رخ نمی‌کند؛ (ب) اگر ارسال واقعاً انجام شده باشد، `undoFeedSend` دقیقاً همان دورِ Undo را باز می‌کند که مسیر فایل در آن است (`popRoundContaining` جدید) و نه دور بالای پشته؛ (ج) ارسال به همان پوشه‌ی فعلی پیش از مخفی‌سازی رد می‌شود و پیام «این فایل از قبل در X است» می‌دهد — فایل دیگر برای همیشه غیب نمی‌شود؛ (د) در `doEnqueue` اگر چیزی enqueue نشد و batch تازه باز شده بود، همان لحظه بسته می‌شود (`sealIfQueueIdle`) تا ارسال بعدی در batch خالی ادغام نشود.
- **پخش اشتباه فایل‌های `.ts` تایپ‌اسکریپت:** فید فقط `group == VIDEO` را چک می‌کرد؛ حالا برای `.ts` محتوای فایل روی `Dispatchers.IO` با `playsAsVideo` بو می‌شود (همان MPEG-TS sync byte دسکتاپ) و نتیجه cache می‌شود — فایل کد دیگر «پخش ویدیو ناموفق بود» نمی‌دهد و به‌جای آن کارت نوع می‌گیرد.
- **نشت دیسکریپتور در `PdfPagerPane`:** اگر dispose قبل از ورود coroutine باز‌کننده به Mutex اجرا می‌شد، `job.cancel()` فقط coroutine را کنسل می‌کرد و `ParcelFileDescriptor` تازه‌باز‌شده هرگز بسته نمی‌شد. حالا فلگ `disposed` داخل قفل چک می‌شود و `finally` هر دیسکریپتور بدون مالک را می‌بندد.

**صفحه‌ی مدیریت تازه — `HomeSetupScreen` (بند ۲ ممیزی):**

- صفحه‌ی اول دیگر گرید شلوغ دسکتاپ نیست: کارت پوشه‌ی مبدأ + دکمه‌ی بزرگ «شروع مرتب‌سازی (ریلز)» + مدیریت کامل دسته‌ها (افزودن/ویرایش/حذف/جابه‌جایی با منوی سه‌نقطه) + پین‌های داک سریع + مقصدهای سوایپ + مرتب‌سازی نام/نوع، اسلایدر تامبنیل، ۶ تم، پاک‌سازی کش و «درباره».
- **رفع باگ اولین انتخاب پوشه:** شرط اشتباه `lastFolder.isNotEmpty()` در RootApp حذف شد؛ ViewModel حالا رویداد `folderSelectionEvent` را با هر انتخاب موفق مبدأ بالا می‌برد و RootApp با همان مستقیم وارد فید می‌شود — نصب تازه → انتخاب پوشه → مستقیم ریلز، و باز کردن اپ با پوشه‌ی ذخیره‌شده هم مستقیم فید.
- گرید چندانتخابی از ناوبری اصلی حذف شد ولی به‌عنوان گزینه‌ی فرعی («حالت گرید») در صفحه‌ی مدیریت در دسترس است؛ دکمه‌ی برگشت گرید به صفحه‌ی مدیریت اضافه شد.
- **«+ پوشه‌ی جدید» داخل انتخاب‌گر:** هنگام انتخاب پوشه یا ساخت دسته می‌شود همان‌جا پوشه ساخت (mkdir روی IO با پیام خطای واضح) — دیگر نیازی به رفت‌وبرگشت به فایل‌منیجر نیست.
- **تغییر زبان درون‌برنامه (فارسی/English/سیستم):** انتخاب در `android_prefs.json` ذخیره می‌شود (هرگز config.json — قرارداد ۱) و با recreate شدن Activity در `attachBaseContext` اعمال می‌شود؛ `saveConfig` هم دیگر زبان گوشی را در اولین اجرا قفل نمی‌کند.

**ظاهر اینستاگرامی فید (بند ۳ ممیزی):**

- **Scrim گرادیانت بالا و پایین** (۰.۶۵/۰.۸۰ مشکی): متن سفید و دکمه‌ها روی عکس/ویدیوی روشن هم کاملاً خوانا هستند.
- **کپشن ریلز پایین چپ:** نام فایل (حداکثر ۲ خط) + بج نوع + حجم (`File.length()` روی IO نه Main Thread) — دقیقاً بالای نوار Seek.
- **ستون دکمه‌های سمت راست کامل شد:** ارسال، برگرداندن (Undo هدفش فایلِ روی صفحه است نه «آخرین دور»)، بی‌صدا/باصدا (ذخیره در FeedPrefs و اعمال روی کل فید)، و «باز کردن با…» (مسیر SystemPlayer/FileProvider برای PDF، متن/کد و کدک‌های خاص).
- **«+ دسته‌ی جدید» داخل شیت ارسال:** نام را بنویس، دسته زیر پوشه‌ی مبدأ ساخته می‌شود و لیست همان لحظه رفرش می‌شود — بدون خروج از فید.
- **سوایپ افقی زنده:** محتوای صفحه با انگشت حرکت می‌کند (`translationX` میرا + چرخش ~۶° + محو تدریجی) و برچسب مقصد به‌شکل استیکر با رنگ primary و مقیاس وابسته به پیشرفت ظاهر می‌شود.
- **کارت نوع مرکزی:** برای فایل‌های بدون تامبنیل، کارت `0.78f×260dp` وسط صفحه است نه `fillMaxSize` زیر دکمه‌ها؛ `SnackbarHost` و پیام خطای پخش هم داخل ستون پایینِ نسبی قرار گرفتند (عددهای ثابت 150/170dp حذف شدند).

**تنظیمات تازه‌ی فید (`FeedPrefs` — بند ۵ ممیزی):** صدا (`soundOn`)، پخش خودکار (`autoplay`)، تکرار (`loop`) و فیلتر نوع فایل (تصویر/ویدیو/صدا/دیگر) — همه در `android_prefs.json` با مقادیر پیش‌فرض روشن/همه؛ برای فایل صوتی `AUDIO_CONTENT_TYPE_MUSIC` (بند ۳ ممیزی) و برای ویدیو `MOVIE`.

**حجم APK و فونت فارسی (بند ۴ ممیزی):**

- `isMinifyEnabled = true` + `isShrinkResources = true` با قوانین ProGuard برای kotlinx-serialization، Media3، Coil و commons-compress/xz — APK ریلیز از ‎~11.4 MB به حدود نصف می‌رسد.
- **فونت وزیرمتن** (OFL) به `res/font` اضافه شد و روی کل Typography اعمال شد؛ فایل‌های TTF در مخزن commit نمی‌شوند و تسک Gradle با دو URL پین‌شده (jsDelivr + raw.githubusercontent) و فقط برای فایل غایب دانلود می‌کند.

**تست‌های JVM تازه:** `TransferEngineTest` با ۴ مورد روی صف واقعی (رفض ارسال به پوشه‌ی تکراری با سالم‌ماندن مبدأ، انتقال عادی، عدم بازنویسی مقصد موجود «name (1).ext»، دسته‌ی ۱۲۰تایی بدون گم‌شدن) — سازنده‌ی موتور برای تست‌پذیری حالا رشته‌های پیام می‌گیرد نه Context؛ `FeedPrefsTest` (پیش‌فرض‌ها، رفت‌وبرگشت JSON، تحمل کلید ناشناس، قرارداد زبان)؛ دو مورد `popRoundContaining` در `UndoCoordinatorTest`. `LoadSetDialog` هم حالا اسکرول می‌شود و «درباره» لینک مخزن اصلی را نشان می‌دهد.

- versionCode 13 / versionName 1.2.0.

## 1.1.0 — 2026-11-28

بازطراحی موبایل‌محور: حالت فید/ریلز + بسته‌شدن همه‌ی یافته‌های ممیزی خارجی — شامل اصلاحات برنامه‌ریزی‌شده‌ی 1.0.3 که در APK منتشرشده‌ی 1.0.2 وجود نداشتند:

**رفع باگ‌های داده و پایداری (مهم‌ترین):**

- **باگ قفل Undo (مادرزاد در 1.0.2):** اگر سیگنال خالی‌شدن صف (`TransferHub.progress` با `p.idle`) یک لحظه زودتر از رویداد `Finished` روی `engine.events` می‌رسید، `reconcileOrphanedTransfers()` دوباره `undo.expect(fresh.size)` را صدا می‌زد در حالی که `doEnqueue` همان فایل را قبلاً شمرده بود — `expected > done` می‌ماند، batch هیچ‌وقت seal نمی‌شد و «برگرداندن انتقال» تا ابد قفل می‌ماند. حالا reconcile فقط برای batch بسته (یتیم‌های واقعی پس از بازسازی ViewModel) expect می‌کند؛ batch بازِ همین session فقط record می‌شود (dedup جفت تکراری سر جایش است).
- **ترتیب ایمن enqueue:** batch Undo پیش از اولین enqueue باز می‌شود — پایان فوق‌سریعِ اولین فایل دیگر با «batch بسته» رد نمی‌شود و expect(queued) پس از حلقه دقیقاً همان تعداد enqueue واقعی را می‌شمارد.
- **یتیم‌های در حال پرواز:** رویداد Finished بدون batch باز (دور در حال انتقال از ViewModel قبلی) به‌جای حذف بی‌صدا، به‌عنوان دور تک‌فایلی ثبت می‌شود و قابل برگرداندن است.
- **هم‌زمانی PdfRenderer در پیش‌نمایش:** باز کردن، رندر صفحه و بستن زیر یک Mutex واحد رفت — بستن سریع دیالوگ وسط رندر دیگر کرش نمی‌دهد و اگر dispose وسط باز‌شدنِ مسدودکننده رخ دهد، renderer و دیسکریپتور زیر همان قفل بسته می‌شوند (لو نمی‌روند).
- **قفل عمودی (portrait):** MainActivity در Manifest روی portrait قفل شد — چرخش دیگر گرید را برهم نمی‌زند و فید تمام‌صفحه وسط اسکرول ریست نمی‌شود.
- **انتخاب‌گر پوشه:** مسیر در حال مرور و تیک بازگشتی به rememberSaveable رفتند — چرخش گوشی دیگر هر دو را ریست نمی‌کند؛ Browse دسته از مسیر فعلی همان دسته باز می‌شود و انتخاب پوشه، نام خالی دسته را از اسم پوشه پر می‌کند.

**تست واقعی برای Undo (جای خالی که باگ بالا را پنهان کرده بود):**

- `UndoCoordinatorTest` با ۷ مورد JVM: seal فقط وقتی `done >= expected`، dedup جفت تکراری drain-vs-event، ممنوعیت expect دوباره برای جفتِ تخلیه‌شده در batch باز (همان race)، ثبت یتیم‌های session قبلی به‌عنوان دور تازه، شمارش خطا به‌عنوان گزارش‌برگشت، کاهش expected با dropها و قرارداد ۵۰ دور.

**حالت فید / ریلز (ویژگی اصلی v1.1.0):**

- **FeedScreen جدید — یک فایل در هر لحظه:** VerticalPager تمام‌صفحه با پس‌زمینه مشکی؛ سوایپ عمودی = فایل بعدی/قبلی؛ حذف نرم فایل منتقل‌شده از فهرست فید (ایندکس‌ها نمی‌پرند) و صفحه‌ی «همه‌ی فایل‌ها مرتب شدند» با Undo و بازگشت به گرید.
- **یک ExoPlayer مشترک برای کل فید:** فقط صفحه‌ی settled سورس می‌گیرد و پخش می‌کند؛ صفحات مجاور تامبنیل موتور نشانی می‌دهند (پوستر ویدیو، صفحه اول PDF، اولین تصویر آرشیو) — بدون لگ و OOM؛ پخش خودکار، تکرار بی‌پایان، مدیریت audio-focus، توقف هنگام پس‌زمینه و ادامه‌ی هوشمند هنگام بازگشت؛ خطای کدک با پیام واضح.
- **جلو/عقب کردن ویدیو و صدا:** نوار seek باریک با زمان فعلی/کل (m:ss) + ضربه‌ی تک = Play/Pause فوری (بدون تأخیر ۳۰۰ms — درس v1.0.2) + دوضربه‌ی چپ/راست = ‎±۱۰ ثانیه با نشانگر لحظه‌ای.
- **دکمه ارسال (شیت دسته‌ها):** دکمه‌ی هواپیمای کاغذی سمت راست، شیت پایین با همه‌ی دسته‌ها (جست‌وجو برای بیش از ۸ دسته)؛ پس از ارسال، Snackbar با دکمه‌ی Undo؛ Undo از فید همان UndoCoordinator مرکزی است.
- **داک میان‌بر سریع:** تا ۶ دسته‌ی پین‌شده به‌صورت چیپ نیمه‌شفاف پایین صفحه (بدون پین: ۶ دسته اول) — یک ضربه + هپتیک تأیید = انتقال فوری + رفتن به فایل بعدی.
- **سوایپ چپ/راست قابل تنظیم:** کشیدن افقی با برچسب رنگی نام دسته مقصد و آستانه‌ی ۳۵٪ عرض؛ پیش‌فرض خاموش تا انتقال ناخواسته رخ ندهد؛ کشیدن به سمت غیرفعال هیچ اثری ندارد و حین زوم عکس، سوایپ و پیج موقتاً قفل می‌شوند تا تداخل ژست پیش نیاید.
- **ناوبری دوصفحه‌ای:** گرید = صفحه مدیریت (دسته‌ها، مجموعه‌ها، ابزارها، چندانتخابی، پیش‌نمایش) با دکمه‌ی «فید» در هدر؛ انتخاب پوشه‌ی جدید مستقیم وارد فید می‌شود؛ BackHandler برگشت از فید به گرید را تضمین می‌کند.
- **تنظیمات فید خارج از config.json:** پین‌های داک و مقصدهای سوایپ در `filesDir/android_prefs.json` (AndroidPrefs جدید) ذخیره می‌شوند — normalize دسکتاپ کلیدهای ناشناخته را از config.json حذف می‌کند (قرارداد ۱)، پس این تنظیمات عمداً فایل مستقل دارند (نوشتن اتمیک tmp+rename و تحمل کلید ناشناس).
- **عکس و GIF:** نمایش تمام‌صفحه با Coil (GIF متحرک با coil-gif) و زوم پینچ تا ۵x.
- **چیدمان پایدار در RTL:** جهت layout فید به LTR قفل شده تا ستون دکمه‌ها و داک در فارسی هم جای ثابت داشته باشند؛ متن‌ها همچنان فارسی/RTL رندر می‌شوند؛ آیکون‌ها به مجموعه core محدودند (فلش Undo با Painter سفارشی) تا وابستگی سنگین icons-extended وارد APK نشود.

- versionCode 12 / versionName 1.1.0.

## 1.0.2 — 2026-11-28

اصلاحات پس از ممیزی کامل خارجی + بازخورد دومین تست واقعی روی گوشی — هر مورد در کد عیناً تأیید و بسته شد:

**سلامت داده — موتور انتقال و Undo (مهم‌ترین بخش):**

- **رویدادهای موتور بدون ریزش (رفع قفل Undo):** رویداد QueueUpdated از جریان SharedFlow با ظرفیت ۲۵۶ و سیاست DROP_OLDEST خارج و به StateFlow همگام منتقل شد؛ بافر رویدادهای per-item (Started/Finished/Error) به ۴۰۹۶ رسید. پیش‌تر یک دسته‌ی ۶۰+ فایلی (هر فایل ۴-۵ رویداد) می‌توانست Finished/Error را بی‌صدا ریزش دهد و batch شمارش Undo تا ابد باز بماند — «برگرداندن انتقال» برای همیشه غیرفعال می‌شد.
- **بهبود خودکار Undo:** بک‌لاگ TransferHub مرجع است؛ هر Finished که UI از دست بدهد هنگام خالی‌شدن صف از بک‌لاگ ترمیم می‌شود. ریزش‌های «توقف» از اعلان هم با droppedVersion بلافاصله به ViewModel زنده می‌رسند — پیش‌تر Stop روی اعلان، وقتی اپ باز بود، Undo را برای همان دسته قفل می‌کرد.
- **دوبار‌شماری صفر شد:** UndoCoordinator.record() جفت تکراری (src,dst) را dedup می‌کند و Boolean برمی‌گرداند؛ رقابت backlog-drain vs live-event دیگر یک فایل را دوباره حساب نمی‌کند.
- **نوار پیشرفت دقیق:** batchTotal حالا شمارش دقیق enqueue هر دسته است؛ افزودن وسط دسته نوار را به عقب برنمی‌گرداند (heuristic قبلی با max-snapshot گیر می‌کرد) و حالت idle آن را صفر می‌کند.

**پیش‌نمایش (فاز ۳):**

- **توقف/ادامه:** بعد از Stop نوار کنترل مخفی نمی‌شود و Play از ابتدا پخش می‌کند (ویدیو و صدا) — پیش‌تر کل نوار حذف می‌شد و فایل متوقف‌شده تا بستن دیالوغ غیرقابل‌پخش بود (onRestart بی‌استفاده مانده بود).
- **خطای پخش صدا:** دیکد ناموفق (مثل wma روی خیلی دستگاه‌ها) حالا پیام «پخش صدا ناموفق بود» می‌دهد — دیگر بی‌صدا نیست.
- **I/O نخ اصلی حذف شد:** بوک MPEG-TS (خواندن هدر فایل) و باز‌کردن PdfRenderer/دیسکریپتور به Dispatchers.IO رفت؛ باز‌شدن ناموفق PDF حالا دیسکریپتور را می‌بندد (لو نبودن handle).

**دسترس‌پذیری و UX موبایل:**

- **دکمه مرور در دیالوگ دسته (درد اصلی تست دوم):** افزودن/ویرایش دسته دیگر تایپ دستی مسیر نمی‌خواهد — «مرور» انتخاب‌گر پوشه را در حالت CATEGORY باز می‌کند و مسیر انتخابی داخل همان دیالوگ باز برمی‌گرداند؛ فیلدهای دیالوگ در ViewModel نگه‌داری می‌شوند تا گردش به انتخاب‌گر و چرخش صفحه متن تایپ‌شده را نبازد. تیک بازگشتی در این حالت نمایش داده نمی‌شود.
- **ضربه‌ی واحد = پیش‌نمایش:** onDoubleClick از کاشی‌ها حذف شد — combinedClickable با دوبار‌ضربه هر ضربه‌ی واحد را ~۳۰۰ms عقب می‌انداخت («فایل‌ها با چند بار کلیک رد می‌شدند»). حالا یک ضربه فایل را باز می‌کند و همان فایل انتخاب فعال است (پاریت کلیک لیست دسکتاپ)؛ چند‌انتخابی با لمس‌دراز مثل قبل.
- **اندروید ۱۵ (edge-to-edge اجباری با targetSdk 35):** SortScreen، انتخاب‌گر پوشه و پیش‌نمایش با safeDrawing از نوار وضعیت/ناوبری فاصله می‌گیرند — هدر دیگر زیر نوار وضعیت نمی‌افتد.
- **دکمه برگشت سخت‌افزار:** BackHandler در SortScreen اول حالت چند‌انتخابی را می‌بندد و در انتخاب‌گر پوشه خودِ انتخاب‌گر را — دیگر اپ با برگشت بسته نمی‌شود.
- **کیبورد وقتی فیلتر فوکوس دارد:** ارقام ۰-۹ و Ctrl+Z هنگام فوکوس فیلد فیلتر به خود فیلد می‌روند، نه به میان‌بر دسته‌ها (پاریت چک فوکوس دسکتاپ)؛ فیلتر حالا rememberSaveable است.
- **پنل دسته‌ها سرریز نمی‌کند:** FlowRow دسته‌ها سقف ارتفاع + اسکرول عمودی گرفت.
- **اسکن رسانه بعد از انتقال:** بعد از هر move و Undo، MediaScannerConnection.scanFile هر دو پوشه را به MediaStore معرفی می‌کند — فایل بلافاصله در گالری مقصد ظاهر و از مبدأ حذف می‌شود.

**پاریت‌های رسانه‌ای با دسکتاپ:**

- **GIF متحرک واقعاً متحرک:** وابستگی io.coil-kt:coil-gif اضافه و دیکدرهای ImageDecoder (API 28+)/GifDecoder (26-27) در SortViewApp (ImageLoaderFactory) ثبت شدند — پیش‌تر فقط فریم اول نمایش داده می‌شد (پاریت QMovie).
- **تامبنیل 7z:** وابستگی org.tukaani:xz اضافه شد — commons-compress برای استریم‌های LZMA/LZMA2 که تقریباً هر .7z استفاده می‌کند به این کدک نیاز دارد؛ پیش‌تر آرشیوهای 7z فقط کارت نوع می‌گرفتند (پاریت py7zr).
- **FileProvider کارت حافظه:** مسیر root-path به file_paths.xml اضافه شد — «پخش با برنامه‌ی خود سیستم» برای فایل‌های /storage/XXXX-XXXX (کارت SD/OTG) دیگر IllegalArgumentException نمی‌دهد.
- **وضعیت openPreview:** پیام «در حال پخش» فقط برای ویدیو/صدا ست می‌شود (قبلاً روی هر PDF/عکسی می‌نشیند)؛ فایل پیش‌نمایش‌شده انتخاب فعال است.

- versionCode 11 / versionName 1.0.2.

## 1.0.1 — 2026-11-28

اصلاحات اولین تست واقعی روی گوشی (گزارش کاربر: کرش هنگام باز کردن پوشه + نیاز به تایپ دستی مسیر در انتخاب‌گر):

- **بازطراحی انتخاب‌گر پوشه:** میان‌برهای یک‌ضربه‌ی بالا (حافظه داخلی، فهرست حافظه‌ها، دوربین DCIM، دانلودها، تصاویر، اسناد، ویدیوها، موسیقی + کارت حافظه در صورت حضور) جای تایپ دستی مسیر را می‌گیرند؛ تایپ مسیر مثل دسکتاپ به‌عنوان گزینه‌ی دوم باقی است. پیام واضح «زیرپوشه‌ای اینجا نیست» و «خواندن این پوشه ممکن نیست» جای لیست خالی بی‌صدا نشسته و شمارنده‌ی زیرپوشه‌ها زیر مسیر دیده می‌شود.
- **مقاوم‌سازی موتور تامبنیل:** کل مسیر decode در برابر Errorها (مثل OutOfMemoryError هنگام دیکد فریم ویدیوی بزرگ در گوشی‌های کم‌حافظه) مقاوم شد — کاشی به کارت نوع برمی‌گردد و برنامه به کار ادامه می‌دهد.
- **شروع سرویس انتقال:** پس‌زمینه‌شدن سریع اپ بین ضربه و صف‌شدن دیگر با ForegroundServiceStartNotAllowedException برنامه را نمی‌بندد — صف در همان پروسه ادامه می‌یابد، فقط اعلان پیشرفت زنده و دکمه‌ی «توقف» مخفی می‌مانند.
- **گزارشگر کرش درون‌برنامه‌ای:** کلاس Application جدید (`SortViewApp`) هر کرش را در `filesDir/crash_log.txt` ثبت می‌کند (سقف ~۶۴KB) و «درباره سورت‌ویو» آخرین گزارش را با دکمه‌های کپی/پاک‌کردن نشان می‌دهد — تشخیص بدون adb/PC.
- versionCode 10 / versionName 1.0.1؛ تست‌های JVM سبز در CI.

نکته: چون کرشِ گزارش‌شده بدون دستگاه قابل بازتولید نبود، ممیزی ایستای کامل مسیر «باز کردن پوشه» انجام شد — همه‌ی کال‌بک‌های اسکن/انتخاب/نمایش از قبل در برابر Exception محافظت بودند؛ سه مسیر بالقوه‌ی کرش باقی‌مانده (Errorهای دیکد، استارت FGS پس‌زمینه، رفتار مخصوص دستگاه) بسته شدند و گزارشگر کرش هر علت باقی‌مانده‌ای را در اجرای بعدی دقیق نشان می‌دهد.

## 1.0.0 — 2026-11-27

فاز ۵ — انتشار (نسخهٔ نهایی پاریت کامل):

- versionCode 9 / versionName 1.0.0 — همان محتوای ۰.۶.۰ به‌علاوهٔ زیرساخت انتشار:
- **امضای release در `build.gradle.kts`:** signingConfig «release» از متغیرهای محیطی `SORTVIEW_KEYSTORE_FILE` / `SORTVIEW_KEYSTORE_PASSWORD` / `SORTVIEW_KEY_ALIAS` / `SORTVIEW_KEY_PASSWORD` پر می‌شود؛ بدون آن‌ها `assembleRelease` مثل قبل بیلد می‌کند (APK بدون امضا) — ورک‌فلو CI چهار متغیر را از GitHub Secrets می‌ریزد.
- **ورک‌فلو `release-apk.yml`:** روی push تگ `v*` و اجرای دستی — `testDebugUnitTest` + `assembleRelease` امضاشده + انتشار خودکار در GitHub Releases با APK نام‌گذاری‌شده `SortView-<tag>-release.apk`؛ محتوای کامل آن در `docs/release-apk.yml` آمده است و افزودنش به `.github/workflows/` (به‌دلیل محدودیه مجوز API) با ویرایش وب انجام می‌شود.
- **README دوزبانه (fa/en):** معرفی، جدول وضعیت نسخه‌ها تا ۱.۰.۰، دانلود APK (artifact دیباگ / Releases امضاشده) و راهنمای ساخت keystore و Secrets و push تگ.
- ROADMAP به v1.2: فاز ۵ پیاده‌سازی‌شده؛ تنها قدم باقی‌مانده push تگ `v1.0.0` پس از ست‌کردن Secrets (بخش کاربر) است.
- مجموع تست‌های JVM: ۲۵ سبز (۹ PathsTest + ۱۶ FiltersTest).

نکته: مثل فازهای قبل، «کد کامل و CI سبز» یعنی آمادهٔ انتشار؛ تأیید نهایی کیفیت با نصب APK تگ `v1.0.0` روی دستگاه واقعی انجام می‌شود.

## 0.6.0 — 2026-11-27

فاز ۵ — پالایش و آماده‌سازی انتشار:

- **تکمیل wiring UI فاز ۴** (پیگیری کامیت 8a6578d6 که بخش SortScreen آن به مخزن نرسیده بود؛ کامیت bfc85d5f): فیلتر پسوند با debounce ۳۵۰ms دسکتاپ (L2440)، سوییچ نام/نوع با rescan کامل (L2437)، اسلایدر کاشی ۷۲–۴۲۰ که اندازه کاشی و رزولوشن decode تامبنیل را یکجا می‌راند (پاریت تایمر ۲۸۰ms، L2443)، دایره دومرنگ انتخاب تم (پاریت theme_color_icon، L395-433) و منوی ابزارها با دیالوگ‌های مجموعه دسته‌ها/پاک‌سازی کش/درباره.
- **splash screen:** کتابخانه core-splashscreen روی API 26+ با پس‌زمینه آبی برند و آیکون جدید؛ تم Starting در Manifest و installSplashScreen در MainActivity (res/values/themes.xml).
- **آیکون نهایی:** شبکه ۲×۲ کاشی گالری با فلش ↘ در خانه آخر (ارسال فایل به دسته) در ناحیه امن adaptive icon؛ لایه monochrome برای آیکون تم‌دار اندروید ۱۳+؛ رنگ پس‌زمینه #3D5AF1 = accent دقیق دسکتاپ.
- **pull-to-refresh:** کشیدن به پایین روی گرید = دکمه Refresh دسکتاپ (rescan کامل)؛ نشانگر تا پایان اسکن فعال می‌ماند (همان وضعیت scanning).
- **هپتیک‌فیدبک:** پالس تأیید کوتاه روی ارسال با کلید عددی، ضربه دسته و Undo (CONFIRM روی API 30+، KEYBOARD_TAP پایین‌تر)؛ لمس‌دراز انتخاب از قبل از طریق combinedClickable ویبره دارد.
- نوار progress نوتیفیکیشن انتقال‌های بلند (کامیت 02476807) نیز جزو همین فاز است.
- versionCode 8 / versionName 0.6.0؛ مجموع تست‌های JVM: ۲۵ سبز.

معیار قبولی فاز ۵: انتشار v1.0.0 در Releases مخزن تست و کارکرد کامل روی یک دستگاه واقعی — قدم بعدی.

## 0.5.0 — 2026-11-27

فاز ۴ — پاریت کامل با دسکتاپ:

- **فیلتر پسوند و مرتب‌سازی نوع:** `fs/Filters.kt` پاریت دقیق `parse_extension_filter` (main.py L1276) و `sort_key_for_path` (L1308) است — فرم‌های `.jpg,.png` / `jpg png` / `*.jpg;*.mp4` / `*` و حتی کوئری `*png` → `.*png` دسکتاپ عیناً حفظ شده؛ مرتب‌سازی «نام» با natural-key و «نوع» با پسوند اول؛ تغییر فیلتر (تایمر ۳۵۰ms مثل L2440) و تغییر مرتب‌سازی مثل L2437 باعث rescan کامل می‌شود. سوئیت JVM جدید `FiltersTest` با ۱۶ تست که انتظارهایش روی خروجی واقعی توابع پایتون قفل شده است.
- **اسلایدر اندازه کاشی:** بازه ۷۲ تا ۴۲۰ مثل دسکتاپ (پیش‌فرض ۱۶۸) با تایمر اعمال ۲۸۰ms (L2443)؛ `thumb_size` در config ذخیره می‌شود و اندازه کاشی، ستون‌های گرید و decode تامبنیل را یکجا می‌راند.
- **۶ تم دسکتاپ:** light / paper / graphite / dark / forest / amoled با همان رنگ‌های THEMES (L361-392) به‌صورت Material3؛ دکمه انتخابگر، دایره دو‌رنگ پاریت `theme_color_icon` (L395) است؛ تم از config.json خوانده و ذخیره می‌شود و مقدار ناشناخته مثل apply_theme (L2452) به dark می‌افتد.
- **مجموعه دسته‌ها:** `data/CategorySets.kt` — ذخیره (`safe_filename_stem.json`)، بارگذاری با دیالوگ «جایگزینی/ادغام» (L2750)، درون‌ریزی (همیشه ادغام، L2778) و برون‌بری JSON از/به هر ارائه‌دهنده با SAF؛ شکل فایل `{"name","categories"}` عیناً دسکتاپ (قرارداد #۳) — مجموعه‌های ساخته‌شده در دسکتاپ مستقیم وارد اندروید می‌شوند و برعکس.
- **پاک‌سازی کش تامبنیل + درباره:** پاک‌سازی دومرحله‌ای (حافظه + دیسک) با تأیید و پیام «Thumbnail cache cleared: {n} files, {mb} MB» مثل L3885-3913 و rescan بعدی؛ دیالوگ «درباره» با شماره نسخه، attribution محمد جعفری و لینک مخزن اصلی (قرارداد #۷/#۸).
- مجوز `POST_NOTIFICATIONS` (اضافه‌شده در ۰.۴.۲) در همین خط باقی است.
- versionCode 7 / versionName 0.5.0؛ مجموع تست‌های JVM: ۲۵ سبز (۹ PathsTest + ۱۶ FiltersTest).

معیار قبولی فاز ۴: چک‌لیست پیش از انتشار دسکتاپ روی اندروید — در کد پوشش داده شده؛ تأیید نهایی روی گوشی واقعی.

## 0.4.2 — 2026-11-27

پیگیری بازبینی (اعلان‌های اندروید ۱۳+):

- مجوز `POST_NOTIFICATIONS` به Manifest اضافه شد و روی API 33+ بلافاصله بعد از گرفتن دسترسی فایل، یک‌بار در زمان اجرا هم درخواست می‌شود (`MainActivity`). رد کردن آن غیرمرگبار است: انتقال‌ها با سرویس foreground مثل قبل کار می‌کنند، فقط اعلان پیشرفت زنده و دکمه‌ی «توقف» مخفی می‌مانند — مشکل گزارش‌شده در بازبینی ۰.۴.۱.
- versionCode 6 / versionName 0.4.2.

## 0.4.1 — 2026-11-27

اصلاح یافته‌های گزارش بازبینی (موارد ۱ تا ۳):

- **رفع crash اسکن (بازبینی #۱):** `Paths.naturalKey` قطعات عددی را با `BigInteger` می‌سازد (عدد در پایتون بی‌مرز است)؛ نام‌هایی با اعداد ۱۰+ رقمی مثل `1700000000000.jpg` دیگر کل پوشه را به «اسکن ناموفق» با لیست خالی تبدیل نمی‌کنند. سوئیت رگرسیون JVM (`PathsTest`، ۹ تست) برای همین خطا اضافه شد.
- **مسیرهای سریع انتقال (بازبینی #۲):** زنجیره‌ی دسکتاپ بازسازی شد: اول hardlink با `Files.createLink` (پاریت os.link — فوری و بدون فضای اضافی)، بعد rename اتمی هم‌حجم با claim انحصاری جای‌نگهدار صفر‌بایتی (قانون «هرگز بازنویسی نکن» سالم می‌ماند) و در نهایت کپی انحصاری به‌عنوان fallback جهانی؛ جابه‌جایی چند‌گیگابایتی هم‌پارتیشن دیگر کپی کامل نیست.
- **بقا در پس‌زمینه (بازبینی #۳):** موتور انتقال به `TransferHub` ماندگار در سطح اپلیکیشن منتقل شد و `TransferService` سرویس foreground با نوع dataSync، اعلان پیشرفت زنده و دکمه‌ی توقف اضافه شد؛ UI هم واقعاً به این ساختار وصل شد (موتور از `TransferHub.engine(app)` گرفته می‌شود، سرویس قبل از پر شدن صف استارت می‌شود، جفت‌های یتیم و ریزش‌های اعلان هنگام اتصال دوباره‌ی UI به دفتر undo برمی‌گردند).
- رفع build همین نسخه: ریشه‌ی قرمزی CI پیدا شد — اعلان غیرمجاز `companion object` داخل `object TransferHub` (خطای «Modifier 'companion' is not applicable inside 'standalone object'»؛ با بیلد محلی JDK 17 + Gradle 8.10.2 + SDK 35 بازتولید و با تبدیل به `private const val` برطرف شد)؛ رشته‌های اعلان `notif_*` (en/fa) اضافه شدند؛ انتظار نادرست تست `uniqueDestination` با پاریت دسکتاپ (main.py L1340) اصلاح شد؛ versionCode 5 / versionName 0.4.1؛ core-ktx و JUnit صریح شدند. وصل‌کردن سوئیت تست به CI (`testDebugUnitTest`) منتظر مجوز Workflows اپلیکیشن گیت‌هاب است.

## 0.4.0 — 2026-11-27

فاز ۳ — پیش‌نمایش و پخش (پنل پیش‌نمایش دسکتاپ روی موبایل):

- دیالوگ پیش‌نمایش تمام‌صفحه (`ui/PreviewDialog.kt`): باز شدن با دوبار-ضربه روی کاشی یا دکمه «پیش‌نمایش» وقتی دقیقاً یک فایل انتخاب است (نگاشت itemDoubleClicked و پنل همیشه‌نمایان دسکتاپ)
- ویدیو با **Media3/ExoPlayer 1.5.1**: پخش خودکار روی باز شدن، حلقه بی‌پایان (`REPEAT_MODE_ONE` = `setLoops(-1)` دسکتاپ)، مدیریت audio-focus، Play/Pause با هم‌گام‌سازی وضعیت واقعی هر ۴۰۰ms (پاریت `playback_sync_timer`)، Stop که سطح ویدیو را می‌بندد و کارت نوع را نشان می‌دهد، اسلایدر جابه‌جایی (سازگاری موبایل)
- صدا بدون سطح ویدیو — کارت نوع هنگام پخش نمایان می‌ماند (پاریت audio-mode دسکتاپ، main.py L3309-3334)
- عکس تمام‌صفحه با زوم پینچ؛ GIF متحرک با Coil (پاریت QMovie)؛ پیام‌های «پیش‌نمایش عکس/GIF ممکن نیست» مثل دسکتاپ
- PDF: مرورگر چندصفحه‌ای با `PdfRenderer` (رندر در IO، نشانگر «x / y») + صفحه اول با موتور تامبنیل فاز ۲
- متن/کد/زیرنویس با شماره خط (مونو‌اسپیس، سقف ۳۰۰KB و ۳۰۰۰ خط) — قول فاز ۳ ROADMAP
- «پخش با برنامه‌ی خود سیستم» با ACTION_VIEW + FileProvider (`content://` امن، `res/xml/file_paths.xml`) — پاریت QDesktopServices؛ هشدار دوزبانه فایل اجرایی با همان لیست `EXECUTABLE_OPEN_EXTS` دسکتاپ (main.py L3967) و پیام‌های «Opened with the system player» / «Opening cancelled» / "Cannot open: {e}"
- خطای کدک پشتیبانی‌نشده → «Video playback failed» روی کارت نوع
- پاریت رفتار انتقال: اسنپ‌شات انتخاب، بستن پیش‌نمایش و تاخیر ۲۰۰ms قبل از enqueue مثل دسکتاپ (main.py L3615-3635) تا هندل فایل پخش‌کننده آزاد شود
- ترجمه‌های en/fa با همان کلیدهای canonical و همان متن‌های فارسی app_i18n.py
- APK دیباگ اندازه‌گیری‌شده: ~15.4 MB (بعد از افزودن Media3)

معیار قبولی فاز ۳ (تست روی گوشی واقعی): هر نوع فایل جدول فرمت‌های دسکتاپ پیش‌نمایش یا پیام وضعیت معنابدار داشته باشد — در کد پوشش داده شده؛ تأیید نهایی روی گوشی.

## 0.3.0 — 2026-11-27

فاز ۲ — موتور تامبنیل کامل (مدخل جاافتاده؛ با کامیت‌های 18776d3 و a75f8ab):

- `media/ThumbnailEngine.kt`: فریم ویدیو با `MediaMetadataRetriever` و seek پله‌ای دسکتاپ (1s → 0.4s → فریم اول)، صفحه اول PDF با `PdfRenderer`، اولین تصویر آرشیوها برای zip/tar/tar.gz/7z (java.util.zip + commons-compress 1.27.1) با گارد archive-bomb 64MB؛ RAR مثل نسخه پرتابل دسکتاپ بدون unrar روی کارت نوع می‌ماند
- جدول پسوندها و رنگ‌های کارت نوع دقیقاً مثل دسکتاپ (`media/MediaTypes.kt`، GROUP_STYLE) + اسنف MPEG-TS برای `.ts`
- کش دومرحله‌ای: LRU حافظه (~32MB) + `cacheDir/thumbs/<sha1>.png` با همان ترکیب کلید دسکتاپ (مسیر | mtime | حجم | سایز)، نوشتن اتمیک و decode نمونه‌گیرانه
- بارگذاری تنبل «اول موارد نمایان» به‌طور طبیعی با LazyGrid؛ bump نسل تامبنیل بعد از هر rescan
- برطرف شدن خطاهای بیلد فاز ۲ (import Bitmap، API جدید `SevenZFile.getEntries()` در commons-compress 1.27)

معیار قبولی فاز ۲ (تست روی گوشی واقعی): پوشه ۱۰۰۰تایی بدون قفل‌شدن UI تامبنیل بگیرد — هنوز تست نشده.

## 0.2.0 — 2026-11-27

فاز ۱ — هسته دسته‌بندی (قلب برنامه؛ قابل استفاده واقعی برای عکس‌ها):

- مجوز کامل: MANAGE_EXTERNAL_STORAGE روی API 30+ با صفحه‌ی «All files access»؛ API ≤29 با READ/WRITE runtime و requestLegacyExternalStorage
- پوشه‌یاب: مسیر قابل تایپ + پیمایش شجره‌نامه‌ی پوشه‌ها + کارت گزینه‌ی «recursive»؛ یادآوری آخرین پوشه (candidate_folder / last_browse_dir)
- اسکن پوشه (و اختیاری زیرپوشه‌ها) روی Dispatchers.IO با شمارنده‌ی زنده‌ی «Found: {n}» و مرتب‌سازی natural مثل دسکتاپ
- گرید تصاویر (Coil) + کارت نوع برای بقیه‌ی فایل‌ها؛ انتخاب تکی با ضربه، چندانتخابی با لمس‌دراز، «انتخاب همه»
- مدیریت دسته‌ها: افزودن/ویرایش/حذف/جابه‌جایی با لمس‌دراز؛ ده دسته‌ی اول کلید ۰-۹ می‌گیرند (لمس + کیبورد سخت‌افزاری + Ctrl+Z)
- موتور انتقال امن: صف پس‌زمینه با ۲ کارگر، لغو همه، نام یکتا «name (1).ext»، ساخت انحصاری (CREATE_NEW)، chunk ۲MiB، fsync، تأیید حجم و فقط بعد از آن حذف مبدأ؛ انتقال هرگز بازنویسی نمی‌کند
- Undo آخرین دور انتقال (تا ۵۰ دور، فقط در حافظه) با سه وضعیت restored/failed/gone مثل دسکتاپ
- config.json در filesDir با schema کامل دسکتاپ + حفظ کلیدهای ناشناخته + پشتیبان config.json.corrupt
- ترجمه‌های en/fa از app_i18n.py با همان متن‌ها و جای‌نگهدارهای {x}؛ زبان ذخیره‌شده در config مقدم بر زبان دستگاه؛ RTL خودکار برای فارسی

معیار قبولی فاز ۱ (تست روی گوشی واقعی): جابه‌جایی ۵۰ عکس بین چند دسته و یک دور Undo کامل؛ خوانا بودن config.json تولیدشده در دسکتاپ.

## 0.1.0 — 2026-11-27

فاز ۰ — اسکلت و CI:

- اسکلت پروژه اندروید: Kotlin 2.0.21، AGP 8.7.3، Compose BOM 2024.12.01، minSdk 26، target/compileSdk 35
- ورک‌فلو `build-apk.yml` (JDK 17 + Gradle 8.10.2، `assembleDebug`، artifact به نام `SortView-debug-apk`)
- اولین اجرای سبز Actions روی main (کامیت 90e6da9)
- لایسنس GPL-3.0-or-later (دست‌نخورده) + ROADMAP با قرارداد سازگاری با دسکتاپ
- `desktop/` به مخزن مرجع mohammadjafari-dev/SortView (v1.10.3) اشاره می‌کند

## موارد باز / Open items

### فارسی

- کاندید `1.6.5` هنوز روی گوشی واقعی و نمونهٔ ویدیوی گزارش‌شده آزموده نشده است؛ نتیجهٔ این بررسی را کاربر پس از نصب اعلام می‌کند. تا آن زمان دقت تشخیص در دنیای واقعی تأییدشده محسوب نمی‌شود.
- برنامهٔ توسعهٔ بعدی و وضعیت هر قابلیت در [`TODOLIST.md`](TODOLIST.md) است؛ این بخش جایگزین فهرست کارها نیست.
- انتشار عمومی آینده به‌صورت snapshot تمیز Android با نام برنامه‌ریزی‌شدهٔ `v1.0.0` انجام می‌شود؛ مقصد دقیق جداگانه انتخاب خواهد شد. این کار با انتشار دسکتاپ `v1.10.3` ادغام نمی‌شود و برای کاندید فعلی tag/Release ساخته نشده است.

### English

- Candidate `1.6.5` has not yet been tested on a real device or against the reported video sample; the user will report that result after installing it. Real-world detection accuracy is not yet confirmed.
- The active development backlog is in [`TODOLIST.md`](TODOLIST.md).
- The planned public Android release is a clean-history snapshot labelled `v1.0.0`; its exact destination will be selected separately. It is independent of desktop `v1.10.3`, and the current candidate has no tag or Release.
