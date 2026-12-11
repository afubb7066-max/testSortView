# SortView — Android | پورت اندروید سورت‌ویو

<div dir="rtl">

## فارسی

این مخزن محل توسعه و آزمون نسخهٔ اندروید SortView است؛ برنامه با Kotlin و Jetpack Compose ساخته می‌شود. مخزن دسکتاپ [SortView](https://github.com/mohammadjafari-dev/SortView) یک برنامهٔ جداگانهٔ Python/PyQt6 برای Windows است و فقط مرجع رفتاری/طراحی این پورت محسوب می‌شود.

- معرفی و وضعیت معماری: [`ROADMAP.md`](ROADMAP.md) و [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- سیاست نسخه‌گذاری و انتشار اندروید: [`docs/VERSIONING.md`](docs/VERSIONING.md)
- تاریخچهٔ تغییرات: [`CHANGELOG.md`](CHANGELOG.md)
- سورس مرجع دسکتاپ: [`desktop/`](desktop/)
- مجوز: GPL-3.0-or-later — Copyright (c) 2026 Mohammad Jafari

### نسخه و وضعیت فعلی

- **آخرین پیش‌انتشار امضاشده برای آزمون:** [`v1.7.9`](https://github.com/afubb7066-max/testSortView/releases/tag/v1.7.9)، `versionCode = 33`، با APK قابل نصب؛ آخرین نسخهٔ پایدار پیش از آن `v1.7.8` است.
- **نسخهٔ سورس شاخهٔ جاری:** `versionName = 1.7.10`, `versionCode = 34`؛ تگ متناظر آزمون `v1.7.10` پس از موفقیت CI ساخته می‌شود. پذیرش روی گوشی واقعی همچنان جداگانه لازم است.
- **تگ‌های نامنطبق:** `v1.7.0` و `v1.7.1` هر دو به commit `3719ada` با metadata `1.6.5/24` اشاره می‌کنند. runهای `48166927835` و `48176245409` پیش از build رد شدند و هیچ‌کدام APK ندارند. هر دو tag حفظ می‌شوند و جابه‌جا یا دوباره استفاده نمی‌شوند.
- خط نسخه‌گذاری Android مستقل از دسکتاپ است؛ `v1.10.3` دسکتاپ به معنی انتشار اندروید با `v1.10.4` نیست.
- **انتشار عمومی آینده:** برنامهٔ کاربر انتشار یک snapshot تمیز به‌عنوان Android `v1.0.0` پس از آماده‌شدن و آزمون روی دستگاه است. مخزن دقیق اندروید برای آن snapshot جداگانه تعیین می‌شود؛ مخزن دسکتاپ فعلی جایگزین یا بازنویسی نخواهد شد.
- آزمون‌های JVM و CI برای بررسی build و منطق پلتفرم‌خنثی‌اند؛ تأیید روی گوشی واقعی و نمونهٔ ویدیوی گزارش‌شده هنوز انجام نشده است.

### قابلیت‌ها

گالری تامبنیل پوشه‌های گوشی، دسته‌بندی با یک ضربه، انتقال بدون بازنویسی و با نام یکتا، Undo، فید رسانه با ریل چپ/راست، انتقال بازه‌ای، میان‌برهای اختیاری قابل‌سفارشی‌سازی با دکمه‌های ثابت ارسال و واگرد و ناوبری ابتدا/انتها در سربرگ، حالت‌های Peek و Immersive، بازکردن انواع فایل با برنامه‌های سیستم، پیش‌نمایش عکس/ویدیو/صدا/PDF/متن، مجموعه‌های دسته، فیلترها، چند تم، فارسی/انگلیسی، و اسکن سلامت فایل با نتیجه‌های «قطعاً خراب» و «مشکوک». موارد مشکوک به‌طور خودکار انتخاب نمی‌شوند.

### گرفتن APK برای آزمون

برای بیلدهای توسعه، از تب **Actions → Build APK** آخرین اجرای موفق را باز کنید و artifact با نام `SortView-debug-apk` را دریافت کنید. این APK برای آزمون است، نه انتشار امضاشده. بیلد موفق به‌تنهایی به معنی تأیید رفتار روی گوشی واقعی نیست.

### سیاست انتشار

ورک‌فلو `Release APK` در همین مخزن وجود دارد. انتشار tag‌شده فقط وقتی انجام می‌شود که نام تگ `v<versionName>` با `android/app/build.gradle.kts` برابر باشد و هر چهار Secret امضا تنظیم شده باشند. اجرای دستی روی شاخه هرگز GitHub Release نمی‌سازد؛ برای artifact بدون امضا، ورودی `unsigned_artifact` را روشن کنید (حتی اگر Secretها در مخزن تنظیم‌اند). جزئیات در [`docs/VERSIONING.md`](docs/VERSIONING.md) آمده است.

### بیلد و تست محلی

```bash
gradle -p android assembleDebug
gradle -p android testDebugUnitTest
gradle -p android assembleRelease
```

برای بیلد محلی، Gradle و JDK 17 باید نصب باشند؛ مخزن در حال حاضر Gradle Wrapper ندارد.

---

## English

This repository is the development and test home for the SortView Android app, built with Kotlin and Jetpack Compose. The [desktop SortView repository](https://github.com/mohammadjafari-dev/SortView) is a separate Python/PyQt6 Windows application and serves only as a behavioral/design reference for this port.

- Project plan and architecture: [`ROADMAP.md`](ROADMAP.md) and [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- Android versioning and release policy: [`docs/VERSIONING.md`](docs/VERSIONING.md)
- Change history: [`CHANGELOG.md`](CHANGELOG.md)
- Desktop reference source: [`desktop/`](desktop/)
- License: GPL-3.0-or-later — Copyright (c) 2026 Mohammad Jafari

### Current version and status

- **Latest signed test pre-release:** [`v1.7.9`](https://github.com/afubb7066-max/testSortView/releases/tag/v1.7.9), `versionCode = 33`, with an installable APK; the preceding stable release is `v1.7.8`.
- **Current source version:** `versionName = 1.7.10`, `versionCode = 34`; the matching test tag `v1.7.10` will be created after CI succeeds. Real-device acceptance remains separate.
- **Mismatched tags:** `v1.7.0` and `v1.7.1` both point to commit `3719ada` with app metadata `1.6.5/24`. Release runs `48166927835` and `48176245409` were rejected before building, and neither Release has an APK. Both tags remain untouched and will not be reused.
- Android and desktop use independent version lines; desktop `v1.10.3` does not make this an Android `v1.10.4` release.
- **Future public release:** the user's plan is a clean Android snapshot labelled `v1.0.0`, after the app is ready and tested on a device. The exact Android destination repository is to be selected separately; the existing desktop repository will not be overwritten or rewritten.
- JVM tests and CI validate builds and platform-neutral logic; real-device validation and the reported video sample have not yet been confirmed.

### Features

Folder thumbnail gallery, one-tap categorization, non-overwriting transfers with unique names, undo, a media feed with a physically left/right rail, range transfers, editable optional shortcuts with fixed Send/Undo controls and first/last navigation in the header, Peek/Immersive modes, system-app opening for file types, photo/video/audio/PDF/text previews, category sets, filters, multiple themes, English/Persian localization, and file-integrity scans that distinguish “definitely corrupt” from “suspect.” Suspect items are never auto-selected.

### Download a test APK

For development builds, open the latest successful **Actions → Build APK** run and download the `SortView-debug-apk` artifact. This is a test build, not a signed public release. A successful build alone does not establish real-device behavior.

### Release policy

The `Release APK` workflow is present in this repository. A tagged release is allowed only when the tag `v<versionName>` matches `android/app/build.gradle.kts` and all four signing secrets are configured. A manual branch run never creates a GitHub Release; set the `unsigned_artifact` input to build an unsigned APK even when repository secrets exist. See [`docs/VERSIONING.md`](docs/VERSIONING.md) before any release action.

### Local build and tests

```bash
gradle -p android assembleDebug
gradle -p android testDebugUnitTest
gradle -p android assembleRelease
```

Gradle and JDK 17 are required locally; this repository currently has no Gradle Wrapper.

</div>
