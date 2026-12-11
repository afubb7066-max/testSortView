# Android Versioning & Release Policy | سیاست نسخه‌گذاری و انتشار اندروید

<div dir="rtl">

## فارسی

### دو برنامه، دو خط نسخه‌گذاری

این مخزن (`afubb7066-max/testSortView`) محل توسعه و آزمون **پورت اندروید** است. مخزن [`mohammadjafari-dev/SortView`](https://github.com/mohammadjafari-dev/SortView) برنامهٔ **دسکتاپ Windows با Python/PyQt6** است؛ تنها تگ/انتشار ثبت‌شدهٔ آن `v1.10.3` است. این دو مخزن محصول و تاریخچهٔ انتشار جدا دارند:

- نسخهٔ دسکتاپ مبنای شماره‌گذاری اندروید نیست؛ تغییر اندروید را با `v1.10.4` روی مخزن دسکتاپ منتشر نکنید.
- شمارهٔ PR یا نسخهٔ یک حساب/مخزن دیگر، مبنای انتخاب نسخهٔ این برنامه نیست. فقط Gradle metadata و tagهای مخزن اندروید بررسی شوند.
- به مخزن دسکتاپ، tag یا Release اندروید اضافه نمی‌شود و تاریخچهٔ آن بازنویسی نمی‌شود.

### وضعیت مخزن اندروید

- تگ‌های نامنطبق `v1.7.0` و `v1.7.1` هر دو به commit `3719ada` با `versionName = 1.6.5` و `versionCode = 24` اشاره می‌کنند. runهای Release `48166927835` و `48176245409` در گارد تطبیق پیش از build رد شدند؛ هر دو Release بدون APK asset هستند. هیچ‌کدام از این tagها را جابه‌جا یا دوباره استفاده نکنید.
- tagهای تاریخی `v1.6.2`، `v1.6.3` و `v1.6.4` متادیتای یکسان داشتند: `versionName = 1.6.2` و `versionCode = 23`. آن tagها نیز دست‌نخورده می‌مانند.
- آخرین Release پایدار امضاشده `v1.7.8` / `versionCode 32` است؛ tagهای `v1.7.2` تا `v1.7.8` immutable باقی می‌مانند.
- پیش‌انتشار آزمایشی امضاشدهٔ `v1.7.9` / `versionCode 33` موجود است و نباید بازنویسی شود.
- metadata سورس جاری: **`versionName = 1.7.10`, `versionCode = 34`**؛ تگ متناظر آزمون `v1.7.10` پس از موفقیت CI ساخته می‌شود. CI/Release جای پذیرش واقعی گوشی را نمی‌گیرد.
- پذیرش واقعی گوشی، از جمله چک‌لیست فاز ۱ و گیت Android 15، همچنان باز است.

### snapshot عمومی آینده

برنامهٔ کاربر این است که پس از آماده‌شدن و آزمون، خودش یک snapshot اندروید با نام نسخهٔ عمومی **`v1.0.0`** و تاریخچهٔ Git تمیز منتشر کند؛ سپس توسعهٔ بعدی در مخزن آزمون ادامه یابد. مخزن دقیق مقصد اندروید هنوز جداگانه باید انتخاب شود، چون مخزن رسمی فعلی دسکتاپ است.

اگر snapshot عمومی همان `applicationId` فعلی (`com.mohammadjafari.sortview`) را به‌کار ببرد، `versionCode` باید از آخرین نسخهٔ نصب‌شدنی بیشتر بماند؛ نام عمومی `1.0.0` مجوز برگرداندن `versionCode` به ۱ نیست. نسخهٔ نام‌گذاری‌شدهٔ آینده و مقصد آن پیش از انتشار باید در همان snapshot نهایی دوباره بررسی شوند.

### قواعد Release APK

1. منبع نسخهٔ برنامه `android/app/build.gradle.kts` است؛ برای هر انتشار، `versionName`، `versionCode` و مدخل کاربرپسند `CHANGELOG.md` را با هم تغییر دهید.
2. تگ اندروید باید دقیقاً `v<versionName>` باشد. `.github/workflows/release-apk.yml` این برابری را کنترل می‌کند و tag ناسازگار را پیش از build رد می‌کند.
3. هر tag منجر به انتشار عمومی باید با هر چهار Secret امضا ساخته شود: `SORTVIEW_KEYSTORE_B64`، `SORTVIEW_KEYSTORE_PASSWORD`، `SORTVIEW_KEY_ALIAS` و `SORTVIEW_KEY_PASSWORD`. workflow انتشار unsigned را برای tag رد می‌کند.
4. `workflow_dispatch` روی شاخه هرگز GitHub Release نمی‌سازد. برای APK بدون امضا، ورودی `unsigned_artifact` را روشن کنید؛ بدون این ورودی، نبود Secretها به APK unsigned منجر می‌شود، همهٔ Secretها به APK امضاشده، و تنظیم ناقص Secretها خطاست. ورودی unsigned روی tag رد می‌شود.
5. tagهای موجود را هرگز جابه‌جا یا بازنویسی نکنید. `v1.7.0` و `v1.7.1` نامنطبق و بدون asset باقی می‌مانند؛ `v1.7.2` تا `v1.7.8` Release امضاشده‌اند و `v1.7.9` پیش‌انتشار امضاشدهٔ آزمون است. metadata سورس جاری `1.7.10` / `versionCode 34` است؛ تگ آزمون `v1.7.10` پس از موفقیت CI ساخته می‌شود.

جزئیات workflow اجرایی در [`release-apk.yml`](release-apk.yml) نگه‌داری می‌شود و باید با `.github/workflows/release-apk.yml` یکسان بماند.

---

## English

### Separate products, separate version lines

This repository (`afubb7066-max/testSortView`) develops and tests the **Android port**. [`mohammadjafari-dev/SortView`](https://github.com/mohammadjafari-dev/SortView) is the **Windows desktop application written in Python/PyQt6**; its only registered tag/release is `v1.10.3`. They are separate products and release histories:

- The desktop version is not the Android version line. Do not publish Android work as desktop `v1.10.4`.
- PR numbers or versions from another account/repository do not determine this app's version. Check this Android repository's Gradle metadata and tags directly.
- Do not add Android tags/releases to the desktop repository or rewrite its history.

### Android repository state

- The mismatched `v1.7.0` and `v1.7.1` tags both point to commit `3719ada` with app metadata `versionName = 1.6.5`, `versionCode = 24`. Release runs `48166927835` and `48176245409` stopped at tag/version validation before building; neither Release has APK assets. Do not move or reuse either tag.
- Historical tags `v1.6.2`, `v1.6.3`, and `v1.6.4` all contain `versionName = 1.6.2`, `versionCode = 23`; they also remain immutable.
- The latest stable signed Release is `v1.7.8` / `versionCode 32`; tags `v1.7.2` through `v1.7.8` remain immutable.
- The signed test pre-release `v1.7.9` / `versionCode 33` already exists and must not be rewritten.
- Current source metadata is **`versionName = 1.7.10`, `versionCode = 34`**; the matching test tag `v1.7.10` will be created after CI succeeds. CI/Release does not replace real-device acceptance.
- Real-device acceptance, including the Phase 1 checklist and Android 15 gate, remains open.

### Future public snapshot

The user's plan is to publish a clean-history Android snapshot as public **`v1.0.0`** after the app is ready and tested, then continue later development in the test repository. The exact Android destination repository still needs to be selected separately because the current official repository is the desktop app.

If the public snapshot keeps the current `applicationId` (`com.mohammadjafari.sortview`), its `versionCode` must stay above the last installable build; choosing the public name `1.0.0` does not justify resetting `versionCode` to 1. Recheck the final name and destination in the release snapshot before publishing.

### Release APK rules

1. `android/app/build.gradle.kts` is the app-version source of truth. Update `versionName`, `versionCode`, and the user-facing `CHANGELOG.md` entry together.
2. An Android tag must be exactly `v<versionName>`. `.github/workflows/release-apk.yml` checks this and rejects a mismatch before building.
3. A public tag release requires all four signing secrets: `SORTVIEW_KEYSTORE_B64`, `SORTVIEW_KEYSTORE_PASSWORD`, `SORTVIEW_KEY_ALIAS`, and `SORTVIEW_KEY_PASSWORD`. Unsigned tagged releases are blocked.
4. `workflow_dispatch` on a branch never creates a GitHub Release. Set the `unsigned_artifact` input to force an unsigned APK; otherwise, no signing secrets produces an unsigned APK, all four secrets produce a signed APK, and partial signing configuration fails. The unsigned input is rejected on tags.
5. Never move or rewrite existing tags. Preserve the mismatched, asset-free `v1.7.0` and `v1.7.1` Releases; signed Releases exist for `v1.7.2` through `v1.7.8`, and signed test pre-release `v1.7.9` is already published. Current source metadata is `1.7.10` / `versionCode 34`; create the matching test tag `v1.7.10` only after CI succeeds.

Keep the executable workflow in [`release-apk.yml`](release-apk.yml) identical to `.github/workflows/release-apk.yml`.

</div>
