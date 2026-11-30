# راهنمای ساخت، آزمون و انتشار وزن‌یار

## آماده‌سازی

۱. JDK 17، Android SDK Platform 36 و Android SDK Platform-Tools را نصب کنید.
۲. پروژه را از ریشه در Android Studio باز کنید. Gradle Wrapper در سورس است و وابستگی‌ها در اولین ساخت دریافت می‌شوند.
۳. مسیر SDK را در Android Studio تنظیم کنید یا از متغیر `ANDROID_HOME` استفاده کنید. `local.properties` مختص دستگاه توسعه‌دهنده است.

## ساخت و تست روی ویندوز

```powershell
.\gradlew.bat :app:assembleDebug :app:lintDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```

در لینوکس و macOS، `./gradlew` را جایگزین `.\gradlew.bat` کنید. برای آزمون دستگاهی، یک گوشی با USB debugging و مجوز ADB یا یک شبیه‌ساز روشن لازم است. APK اشکال‌زدایی در `app/build/outputs/apk/debug/` قرار می‌گیرد. گزارش آزمون‌ها را در `app/build/reports/androidTests/connected/` ببینید.

برای آزمون دستی، در یک دستگاه آزمایشی حالت هواپیما را روشن کنید و پروفایل، ساخت برنامه، ثبت و ویرایش وعده، ثبت دستی غذای ناشناخته، تعویض برنامه با حفظ سابقه و ثبت وزن را بررسی کنید. در آزمون ارتقا، نسخهٔ جدید را با همان گواهی روی نسخهٔ قبلی نصب کنید و ماندگاری داده‌ها را بررسی کنید. [نتایج ثبت‌شده](FEATURE_STATUS.md)

## نسخهٔ انتشار

۱. `versionCode` و `versionName` را در `app/build.gradle.kts` افزایش دهید. شناسهٔ بسته `ir.vaznyar.app` است.
۲. در Android Studio گزینهٔ **Generate Signed Bundle / APK** را بزنید و همان کلید انتشار پروژه را برای به‌روزرسانی انتخاب کنید. مسیر ساخت بدون امضا با دستور `./gradlew :app:assembleRelease` در دسترس است. خروجی release در `app/build/outputs/apk/release/` قرار می‌گیرد.
۳. امضای APK را با `apksigner verify --verbose --print-certs <APK>` بررسی کنید و اثرانگشت گواهی را با نسخهٔ قبلی مقایسه کنید.
۴. نصب تمیز و ارتقا را روی دستگاه آزمایشی بررسی کنید. برای انتشار عمومی، کانال توزیع و قالب APK یا AAB را مطابق نیاز همان کانال انتخاب کنید.

کلید خصوصی، گذرواژه و تنظیمات محلی امضا را در محل امن خارج از Git نگه دارید.

## ساختار پروژه

| مسیر | محتوا |
|---|---|
| `app/src/main/java/ir/vaznyar/app` | رابط Compose، منطق دامنه و ذخیره‌سازی Room |
| `app/src/main/assets` | دادهٔ بانک آفلاین همراه اپ |
| `app/src/androidTest` | آزمون‌های دستگاهی محاسبه، بانک، برنامه و ماندگاری تاریخچه |
| `food-data` | اسکریپت تولید، ورودی‌ها و راهنمای منابع بانک |
| `docs` | طرح، تصمیم‌ها، طراحی رابط و وضعیت تست |

[بازسازی بانک غذا](../food-data/SOURCES.md) · [طرح پروژه](PROJECT_BLUEPRINT.md) · [ادامهٔ کار](HANDOFF.md)
