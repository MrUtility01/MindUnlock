# A00 — ممیزی اولیه مبنا (2026-12-12)

## شواهد Git
- مخزن عمومی MrUtility01/MindUnlock؛ default main = 7e334a207a0184a5850aef25138c18ecb51c9479 در زمان ممیزی.
- مبنای انتخابی refactor: review/mobile-lite-no-tts @ 1b0c30b139045074200a480649f674903459afef؛ versionName 0.6.35 / versionCode 50، minSdk 26، applicationId com.mindunlock.app؛ Debug suffix .debug.
- مقایسه API از مبنای Lite به main: diverged، main یک commit جلو و سه commit عقب؛ فایل تغییرکرده در سمت main نسبت به merge-base فقط index.html بود. پیش از هر merge دوباره بررسی شود.
- ساخت [47667502457](https://github.com/MrUtility01/MindUnlock/actions/runs/47667502457) موفق؛ job verify و اجرای android/ci/build_review_candidate.sh و upload artifact موفق. run قبلی 47667012996 شکست خورده بود. این شواهد مربوط به commit مبنا هستند.
- 77 فایل Kotlin در android در مبنا؛ StudyScreens.kt حدود 207213 بایت/3229 خط، GrowthPathScreen.kt حدود 53635 بایت، MainActivity.kt حدود 32908 بایت، GitHubContentSyncRepository.kt حدود 41932 بایت. در main فایل StudyScreens.kt حدود 3559 خط است.
- حذف وابستگی sherpa-onnx و RECORD_AUDIO در Lite با بررسی build.gradle.kts و Manifest تأیید شد. اسکریپت CI جست‌وجوی ارجاع‌های صوتی و build واقعی دارد؛ بررسی APK/گوشی هنوز لازم است.
- UserDatabase Room schema version 15، migrationهای 1→15 و تست‌های migration/backup موجودند؛ هیچ‌کدام را حذف یا reset نکن. AppDatabase schema version 1 در annotation؛ وجود کد MIGRATION_1_2 به معنی ثبت و اجرای آن نیست؛ مسیر ساخت/بازشدن DB را ممیزی کن.
- DashboardScreen در StudyScreens.kt چند Flow کامل شامل chapters، observeDashboardItems، progress، sessions، feedback، tasks، inbox و laterTopics جمع می‌کند. AppDatabase observeAll، observeByTypes، observeForChapter و observeDashboardItems بدون limit هستند؛ بعضی queryهای page موجودند. ReaderScreen نیز تمام bookmark/media را مشاهده می‌کند. خطر RAM/recomposition/OOM؛ علت قطعی بدون profile نیست.
- AndroidManifest usesCleartextTraffic=true؛ محدودسازی ارتباط و Threat Model لازم. نه TLS جدید ادعا شده و نه آزمون واقعی گوشی.
- CI قدیمی android.yml سورس را در build بازنویسی می‌کند و contents:write دارد؛ build-growth-path.yml نیز contents:write دارد. در شاخه بازمهندسی حذف شوند/شده‌اند، در تاریخچه/main محفوظ بمانند. ساخت فقط tracked source.
- RoadmapCatalog.kt و asset آفلاین دارای 5110 عنوان و SHA ثابت؛ sync v2 و guard تطبیق catalog وجود دارند. برخورد source_uid بین فصل‌ها، پاسخ حجیم، partial import، نیاز به migration و parity مرجع/fieldbook/tips باز هستند.

## مبنای ویندوز
آرشیو واقعی MindUnlock_Personal_0.22.35_ReferenceOperations.zip در محیط تحویل بررسی شد؛ CRC موفق؛ 828 عضو، SHA256 b172757503a5572ea63ade8e32337c57d3c85c814844eb424c8856f3571b750d.
CSV واقعی 5110 ردیف و فایل static/reference/cards.json 348 کارت دارد؛ 9 HTML در static/reference/labs (blocking, capacity, log-triage, packets, sql-lab, subnet, triage, vlan, wifi).
طبق RELEASE_CANDIDATE.json همین بسته: 612 سرفصل دارای درس، 628 بخش، 2267 سؤال، 2389 نکته، 1430 fieldbook، 123 بسته و 894 فایل آزمایشگاهی، 4498 عنوان فاقد درس مستقیم. این شمارش‌های انتشار از manifest هستند و تأیید علمی یا شمارش مستقیم DB در این ممیزی نیستند. کارت‌های مرجع در JSON static هستند و لزوماً در SQLite کاربر درج نشده‌اند.
نسخه و checksum برای بازیابی مالک ثبت می‌شوند؛ فایل کامل، DB و محتوای خصوصی در Git قرار نمی‌گیرند.

## شکاف‌های فوری
B01 داشبورد و projectionهای بدون حد؛ B02 Reader/media/bookmark فراگیر؛ B03 page/query + FTS فارسی/انگلیسی؛ B04 collision شناسه sync؛ B05 عملیات import قطع‌شده و rollback؛ B06 cleartext و auth؛ B07 تست migration دستگاه و backup؛ B08 UI و پیش‌نیازها؛ B09 parity quick reference/fieldbook/tips/labs؛ B10 بودجه RAM/APK/battery و benchmark؛ B11 حذف مسیرهای UI و workflow میراثی؛ B12 محتوای جدید فقط با بسته واقعی؛ B13 امضا، applicationId و تست به‌روزرسانی.

## تفاوت با وضعیت فعلی

گزارش بالا تصویر تاریخی مبنا است. داده‌های روزآمد در [گزارش A00 و A02](A00_A02_FA.md)، [فهرست کد](INVENTORY_FA.md) و [وضعیت](STATE.json) ثبت شده‌اند. در این شاخه اکنون نسخهٔ برنامه ۰٫۶٫۳۷ با کد ۵۲ است. مهاجرت محتوای ۱ به ۲ فعال است. نسخهٔ شخصی ۱۵ باقی مانده و شمارهٔ نسخهٔ ZIP ویندوز و هش قرارداد تغییری نکرده‌اند. تعداد کارت‌های بومی ۴۸ است. نمونهٔ خصوصی ویندوز در این نوبت وارد نشده است.

## مبنای پس از همگام‌سازی در ۱۳ دسامبر ۲۰۲۶

[نسخهٔ آزمایشی ۰٫۶٫۳۸](A08_SYNC_FA.md) با کد ۵۳، پایگاه محتوا ۳، پایگاه کاربر ۱۵، پشتیبان ۳ و همگام‌سازی ۲ مبنای جدید است. هش دانشنامه و ترتیب ۵۱۱۰ سرفصل و ۴۸ کارت بومی ثابت‌اند. سورس سرویس و فهرست دو ZIP ویندوز ۰٫۲۲٫۳۵ و ۰٫۲۲٫۳۷ بدون اجرا بررسی شدند. فهرست کارت‌های نسخهٔ دوم ۴۱۴ ورودی دارد. مرجع نسخه‌بندی و شواهد جدید در [STATE.json](STATE.json) و [BUILD_0_6_38.json](BUILD_0_6_38.json) ثبت شد. ساخت‌های پیشین شواهد تاریخی‌اند.

## مبنای پس از A05 در ۱۵ دسامبر ۲۰۲۶

[ساخت ۰٫۶٫۳۹](BUILD_0_6_39.json) با کد ۵۴، ۲۴۹ آزمون موفق، پایگاه محتوای ۴، پایگاه شخصی ۱۵، پشتیبان شخصی ۳ و فایل مستقل مرور مرجع ۱ ثبت شد. همگام‌سازی ویندوز ۲ و فهرست ۵۱۱۰ سرفصل و ۴۸ کارت همراه ثابت‌اند. از ویندوز ۰٫۲۲٫۵۶ روی میزبان ۶۳۳ کارت در ۲۷۸ سرفصل بررسی شد. این کارت‌ها در APK نیستند. [گزارش مرجع](A05_REFERENCE_FA.md) محدودیت امضا و راه آزمایش را شرح می‌دهد.

## مبنای ۰٫۶٫۴۰

[اجرای 49519778503](https://github.com/MrUtility01/MindUnlock/actions/runs/49519778503) روی `c5defaf` با 261 آزمون موفق و بدون رد یا پرش. اندازهٔ بسته 11352737 بایت است. [گزارش](BUILD_0_6_40.json) و [دامنهٔ آزمون](A03_ADAPTIVE_FA.md) مبنای مقایسهٔ بعدی هستند. نسخهٔ طرح پایگاه‌داده تغییری نکرد.
