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

- نسخهٔ هم‌زمان ۰٫۶٫۳۶ در 7a64f30 حفظ شد. [اجرای 48964587661](https://github.com/MrUtility01/MindUnlock/actions/runs/48964587661) با ۱۶۶ آزمون موفق تأیید شد.
- [اجرای 48964245560](https://github.com/MrUtility01/MindUnlock/actions/runs/48964245560) برای `ec75d853aa9397b93d78bd9f7cf730f75796b1fc` موفق شد. ۱۶۴ آزمون بدون شکست یا صرف‌نظر، اعتبار امضا و بررسی مجوزهای APK انجام شد. Debug برابر ۱۹٬۸۸۲٬۸۳۳ بایت بود. نتیجهٔ گوشی در دست نیست.

## ۲۰۲۶-۱۲-۱۲ — A02، خواندن و جست‌وجو

- ReaderGallery، ReaderMedia و DAOها فقط مطلب، نشانک، پیشرفت و تصویر جاری را با تطابق دقیق مسیر می‌خوانند. محدودیت ۵۰ مرجع با اعلام صریح، بررسی اندازه، SHA-256 و مسیر و نمونه‌برداری پیش از نمایش اضافه شد. فیلدهای زمان‌بندی با ثبت باز شدن بازنویسی نمی‌شوند.
- ContentBrowser و ContentSearch جایگزین انباشتن صفحه‌های فصل و آرشیو شدند. کلید پایدار فصل، ترتیب و UID با ۳۰ ردیف + یک ردیف پیش‌نگر، جست‌وجوی پیشوندی فارسی و انگلیسی، فیلترهای تمرین و آزمون و جمع‌آوری متناسب با چرخهٔ حیات اضافه شدند. عبارت فقط به شکل حداکثر ده واژهٔ نقل‌قول‌شده به MATCH می‌رسد.
- نمایهٔ مشتق‌شدهٔ mu_search_v1 مستقل از قرارداد مبادله است. در اولین جست‌وجوی متنی با تراکنش و دسته‌های ۲۵۶تایی ساخته می‌شود. کلید عددی پایدار و نمای نرمال‌شده برای FTS4 به کار رفت. متن شخصی وارد نمایه نمی‌شود.
- اجرای میزبان `python3 -B android/ci/fts_check.py` و `python3 -B android/ci/study_benchmark.py` موفق بود. اثر نمایه و توزیع زمان‌ها در BENCHMARK_SQLITE.json ثبت شد. اجرای Room این تغییرها باید با SHA جدید بررسی شود.
- [اجرای 48964862341](https://github.com/MrUtility01/MindUnlock/actions/runs/48964862341) برای `42be330aa8cb9cf822a402a7d25c873680b360f2` با ۱۷۲ آزمون موفق شد. تست‌ها شامل FTS در Room، تعویض عبارت، بازگشت تراکنش، تصویر، پیوند نمادین، هش و دسترسی تک‌مطلب هستند.

## ۲۰۲۶-۱۲-۱۲ — A02، صف و صفحه‌های وابسته به محتوا

- StudyQueueRepository برای مرور، فلش‌کارت و آزمون فقط رکورد جاری را می‌خواند. پاسخ و زمان مرور در یک تراکنش ثبت می‌شوند. سؤال نامعتبر یا تأییدنشده در آزمون نمره نمی‌گیرد.
- StudyPagesRepository فهرست نشانک و سناریو را با ۳۰ ردیف و یک ردیف پیش‌نگر می‌خواند. پنج پیش‌نمایش پروژه با صفحه‌بندی جدا نمایش داده می‌شود. در صورت حذف محتوای محلی، نشانک همچنان قابل شناسایی و مدیریت است. متن کامل سناریو از مسیر مطالعه در دسترس است.
- ProgressRepository گزارش را با جمع‌های SQL، ۷ روز، ۵ نشست و صفحهٔ ۲۰ فصلی می‌سازد. معیار زمان گزارش مطابق LearningAnalytics فاصلهٔ زمانی شروع و پایان است. خلاصهٔ خانه طبق رفتار پیشین زمان فعال را نمایش می‌دهد.
- StudyPagesTest شامل مقایسه با مرجع، ۱۱۰۱ نشانک، کلید پاسخ نامعتبر، ثبت هم‌زمان مطالعه و پاسخ است. نتیجه در اجرای SHA این تغییر بررسی شود.
- [اجرای 48965310735](https://github.com/MrUtility01/MindUnlock/actions/runs/48965310735) برای `d4972c2` در تبدیل کد Compose با خطای irJoinKeyChain شکست خورد. به جای گسترش آرایه در key، یک کلید ساختاری از ورودی‌ها ساخته شد. آزمون‌های این اجرا شروع نشدند.
- در LearningRepository خواندن فصل‌ها به ۳۰، جلسه‌ها و عنوان‌های شخصی به ۵ و وضعیت مراحل به ۹ محدود شد. درخت برای هر صفحه تا ۵۰ شناسه را با وجود واقعی ردیف تأییدشده بررسی می‌کند. مسیرهای قدیمی فهرست به همان درخت هدایت شدند. محدودیت انتخاب منبع نقشه ذهنی ۵۰ شد. خود گراف همچنان نیازمند محدودسازی است.
- [اجرای 48965537500](https://github.com/MrUtility01/MindUnlock/actions/runs/48965537500) برای `5113cd10a06f53fb83ee866fd6fa89a857f59fd7` با ۱۷۷ آزمون موفق شد. بیلد، اعتبار امضا و بررسی مجوزها انجام شدند. APK برابر ۱۹٬۹۱۵٬۶۰۱ بایت بود.

## ۲۰۲۶-۱۲-۱۲ — A00 و A02، فهرست کد و داده‌های شخصی

- گزارش INVENTORY_FA.md با mobile_inventory.py از سورس ساخته شد. مسیرهای ناوبری، رابط‌های Room، سقف خروجی، نقاط خواندن کامل، وابستگی‌های مستقیم و فایل‌های بزرگ بررسی شدند. کنترل مستقل هش ۵۱۱۰ شناسه، والد و ترتیب و رگرسیون مسیرهای پرمصرف به CI اضافه شد.
- صفحه‌های یادداشت، دفتر روزانه، صندوق، موضوعات بعدی و برنامه‌ریز از PersonalPagesDao هر بار ۱۰ ردیف و یک ردیف پیش‌نگر می‌گیرند. شمارش و سه تمرکز روزانه در SQL انجام می‌شود. برای تاریخ تقویم، انتهای روز مرز غیرشامل است.
- NoteFiles خواندن فایل انتخابی را به ۱ میبی‌بایت و UTF-8 معتبر محدود می‌کند. خروجی متنی تمام یادداشت‌ها در یک تراکنش و دسته‌های ۱۰تایی از متن اصلی گرفته می‌شود. پیش‌نمایش ۴۰۰ حرفی در ویرایش یا خروجی دخالت ندارد. ویرایش با کنترل زمان نسخه و حذف با تأیید کاربر انجام می‌شود.
- چهار آزمون برای مرزهای صفحه و تاریخ، جست‌وجو، رقابت ویرایش، پیوندها، متن بلند و ورودی معیوب اضافه شد. نتیجهٔ اجرای این تغییر باید از CI همان SHA ثبت شود.
- [اجرای 48966238893](https://github.com/MrUtility01/MindUnlock/actions/runs/48966238893) برای `9f2b868` در KSP آزمون به دلیل شکست خط رشتهٔ Markdown متوقف شد. مقدار با نویسهٔ صریح خط جدید جایگزین شد.

## ۲۰۲۶-۱۲-۱۲ — A02، نقشهٔ ذهنی و بررسی مالکیت شناسه

- نقشه در هر صفحه ۱۶ گره، حداکثر ۴۸ خط و یک خط پیش‌نگر دریافت می‌کند. فهرست پیوندهای هر گره با عنوان طرف مقابل و انتخاب مبدأ و مقصد بین صفحه‌ها مستقل هستند. جهت خطوط با چینش راست‌به‌چپ هماهنگ شد. عملیات پاک‌سازی قبلی در تراکنش بازیابی بدون خواندن کامل گراف انجام می‌شود.
- بررسی تصادم دوره فقط شناسه و مالک فصل را در دسته‌های ۵۰تایی تا اولین تعارض می‌خواند. دو آزمون برای نقشهٔ ۴۰ گره‌ای با ۹۹ پیوند و تصادم در ردیف ۱۱۱ اضافه شد. نتیجهٔ CI در اجرای این شاخه بررسی شود.

## 2026-12-12 — A05 / 0.6.37 reference candidate
- Input HEAD e38fc402b9349b7e9c2388c1935a98fccab1076a; preserved concurrent A02 improvements, including personal pages and NoteFiles. Native reference 18→48, 30 original diagnostic entries across Run, network, SMB, printer, Linux, SQL, RouterOS, Cisco, Wireshark. Source links partially reviewed; not run on real targets.
- Reference: pre-normalized in-memory search index, 120ms debounce/Dispatchers.Default, lazy compact cards, details, daily local card, four-card manual comparison, category counts, direct bottom navigation, local favorites in preferences with explicit exclusion from existing JSON backup; delete-all clears key. No new dependency or DB schema change. JUnit assertions extended; CI pending, device/upgrade not tested. No merge or release.
