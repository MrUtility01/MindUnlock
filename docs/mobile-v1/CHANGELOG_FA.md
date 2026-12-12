# تاریخچه تصمیم و تحویل

## 2026-12-12 — A00 / handoff bootstrap
- مبنای نسخه سبک 0.6.35 از commit 1b0c30b139045074200a480649f674903459afef انتخاب شد؛ ساخت مبنا run 47667502457 موفق است.
- شاخه refactor/android-v1-lite ایجاد؛ main محفوظ؛ مستندات معماری/قرارداد/گیت و handoff ثبت شدند. CI شاخه مستقل بدون بازنویسی سورس یا انتشار؛ workflowهای میراثی فقط از این شاخه حذف می‌شوند.
- ZIP واقعی Windows 0.22.35 بررسی شد و fingerprint، قرارداد، تعداد catalog/reference و metadata انتشار ثبت شدند؛ هیچ DB یا محتوای خصوصی جدید منتشر نشد.
- هیچ APK جدید/آزمون عملکرد دستگاه یا تکمیل A02 در این commit ادعا نشده است. next_action در STATE.json.
- به‌روزرسانی‌های بعدی: تاریخ، SHA مبنا، scope، فایل‌ها، migration، تست واقعی و نتیجه، CI run، blocker، gate status و next_action را اضافه کنید. تاریخچه قبلی حذف نشود.

## ۲۰۲۶-۱۲-۱۲ — A00 / A02، بازطراحی خانه و مهاجرت محتوای تفکیک‌شده

- HEAD ورودی `6e0164bddcbe8bee303759db78403cf3f23520ff` و [اجرای موفق همان شاخه](https://github.com/MrUtility01/MindUnlock/actions/runs/48962840282) تطبیق داده شد. دریافت Gradle 8.9 در محیط محلی با خطای شبکه متوقف شد.
- خانه از StudyScreens جدا شد. DashboardViewModel، DashboardRepository، DashboardDao و StudyReadDao فقط شمارنده‌ها، عنوان‌های کوتاه، سه کار و آخرین نشست‌ها را می‌خوانند. تاریخ محلی و سررسید بعدی با توقف جمع‌آوری در پس‌زمینه محاسبه می‌شوند.
- مهاجرت غیرفعال مخصوص ساختار ترکیبی کنار گذاشته شد. ContentMigration برای محتوای مستقل ۱ به ۲ تنها نوع مرور مشتق‌شده و شاخص‌ها را اضافه می‌کند. UserDatabase روی ۱۵ می‌ماند. LegacyDatabaseMigrator هنگام برخورد کلید شخصی مقصد را حفظ می‌کند. فایل قدیمی دست‌نخورده می‌ماند.
- ReviewPolicy سؤال بدون کلید معتبر را کنار می‌گذارد. برای کارت معتبر بدون موعد، رفتار صف مرور ملاک است. سابقه فقط با تطابق هم‌زمان مطلب و فصل شمرده می‌شود.
- آزمون مهاجرت، برخورد کلید، تغییر زندهٔ داده و لغو اضافه شد. نتیجهٔ اجرای جدید و اندازه‌گیری مبنا در این نقطه هنوز تأیید نشده است. G00 و G02 بازند.
- [اجرای 48964082125](https://github.com/MrUtility01/MindUnlock/actions/runs/48964082125) برای `ec6365e` در KSP متوقف شد. ستون غیرتهی reviewKind در دو projection قدیمی نبود. مسیر متادیتا اصلاح و تابع صفحهٔ بدون مصرف حذف شد. آزمون‌های این اجرا به مرحلهٔ اجرا نرسیدند. جست‌وجوی آخرین مطالعه برای شروع از progress تنظیم و اسکریپت مقایسهٔ SQLite اضافه شد.

## 2026-12-12 — A05 / 0.6.36 reference candidate
- Concurrent A02 work advanced HEAD to ec75d853aa9397b93d78bd9f7cf730f75796b1fc; CI 48964245560 completed successfully. Preserved its dashboard, Room migrations, test and host benchmark changes. Rebased scope to reference only; earlier candidate 880f1f27cda3c36b5622dde32389b1ac4cd6718d not applied to branch. No force-push.
- Native offline reference reachable from home, dashboard error fallback and More. 18 original public-safe diagnostic cards, category/search/Persian normalization/copy, source URLs and caveats. Some source pages checked, not execution on targets; no Windows import, favorites or SRS yet. JUnit QuickReferenceTest added; CI pending at this commit. No DB schema change relative to ec75d85, no private payload or release. Main unchanged.
