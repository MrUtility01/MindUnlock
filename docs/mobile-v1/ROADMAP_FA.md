# نقشه راه مهندسی MindUnlock Mobile 1.0

هدف نهایی: موبایل مرجع روزمره کار و مطالعه؛ ویندوز مرکز مدیریت و تولید دانش. طراحی مجدد در همین مخزن و شاخه مستقل با مهاجرت قابل برگشت. مرحله‌ها gateمحور هستند؛ برای هر مرحله مالکیت داده، خروجی، آزمون و تصمیم ثبت شود.

| مرحله | کار اجرایی و خروجی | معیار پایان |
|---|---|---|
| A00 | ممیزی DAG کد، نسخه‌ها، build، dependency و مسیرهای DAO؛ inventory همه screenها، فرایندها و storage؛ ADR و risk register | inventory کامل، آزمون مبنا و ثبت gap با شاهد |
| A01 | حذف صوت و مدل سنگین، مسیرهای بلااستفاده، مجوز غیرضروری؛ CI tracked source، APK size analysis | بدون صوت/میکروفون، build + unit، بررسی APK و startup |
| A02 | Repository/ViewModel و DAO projection کوچک؛ dashboard aggregate، pagination keyset/Paging، محدود کردن media/progress/session؛ FTS با normalization؛ indexes و migration | benchmark 100k داده مصنوعی واقع‌گرایانه، تست migration و cancellation، عدم OOM |
| A03 | طراحی دوباره ناوبری پنج بخش، RTL/LTR، تم روشن/تیره اختیاری، typography، accessibility، adaptive layout؛ حذف دسترسی‌های تکراری | تست مسیرهای اصلی، فونت 1.0–1.5، عرض 360–840dp، rotation و process recreation |
| A04 | درخت canonical 5110، جست‌وجوی عنوان/محتوا، وضعیت مستقیم/زیرفصل/خالی/نیازمند بازبینی؛ Reader بخش‌بندی، outline، highlight چندرنگ، یادداشت/کپی/دانلود و ادامه دقیق | تمام شناسه‌ها ثابت، بازگشت به anchor معتبر، lazy load، عدم نمایش QA به عنوان درس |
| A05 | بانک مرجع روزانه، فرمان/خطا/نکته/تجربه؛ فیلتر برند/OS/ریسک/برچسب، منتخب، مقایسه تا 4، جست‌وجوی فارسی/انگلیسی؛ کارت با source/review و پیوند سرفصل | import 348 کارت موجود پس از دریافت بسته مجاز، idempotent، بدون اجرا/دانلود خودکار، offline |
| A06 | فلش‌کارت دسته‌ای و SRS، مرور نکته‌ها، آزمون آموزشی با کلید معتبر و برچسب review_required؛ رسمی verified only، آزمون زمان‌دار و بانک خطا | حفظ پاسخ و زمان پس از restart، review schedule deterministic، آزمون داده ناقص و کلید غلط |
| A07 | آزمایشگاه‌ها، مراحل و شواهد، خواندن HTML آفلاین ایزوله، دیاگرام zoom، فایل همراه SAF و export؛ محاسبات شبکه/RAID/VLSM و تحلیل مصنوعی | نمونه سالم/معیوب، webview isolation، عدم دسترسی شبکه/فایل غیرمجاز، ثبت پیشرفت و حفظ هش |
| A08 | ورود ZIP تولید P01/P02/P03 و همگام‌سازی انتخابی Windows؛ preview، manifest/hash، staging، atomic activation، resume/rollback، تصادم UID و قرارداد v3 | fixtures واقعیِ مجاز + مصنوعی، تست تکرار/قطع/خرابی/حجم/path traversal، سازگاری v2 |
| A09 | backup شخصی و محتوای انتخابی، encryption اختیاری استاندارد، SAF، restore غیرمخرب، migration و export، auth و TLS | تست roundtrip و rollback، اعتبارسنجی integrity/FK، عدم انتشار اسرار |
| A10 | profiling دستگاه کم‌رم، Macrobenchmark، memory/battery/disk، 100k رکورد کوتاه و بلند، fuzz/import، تست شبکه قطع‌شده | تمام بودجه‌های GATES با داده و دستگاه مستند، 0 crash/ANR/OOM در سناریوی پذیرش |
| A11 | بررسی نسخه/امضا/upgrade و rollback، بسته debug ثم release signed، release notes فارسی و SHA | تمام gateها سبز، مالک تأیید نصب/مهاجرت؛ هیچ merge/release خودکار |

## طرح لایه‌ها
UI (Compose/Nav) → ViewModel state/events → domain use case → repository → Room/SAF/Sync client. جداسازی logical ابتدا؛ ماژول Gradle فقط با شواهد کاهش coupling یا زمان build. content store قابل تعویض و personal store پایدار. مدل داده: شناسه catalog ثابت، item identity composite/namespace، ارتباط parent، source status، version/digest، attachment manifest، user-owned notes/progress/bookmarks/reviews/lab sessions. هیچ تبدیل هویتی بدون جدول alias/migration.

## UX هدف
خانه: جست‌وجو، ادامه مطالعه، دانشنامه، مرجع، مرور، تمرین؛ ناوبری خانه/مطالعه/مرجع/مرور/شخصی. هر سرفصل تب‌های واقعی آموزش، دستورات، نکته، عیب‌یابی، آزمایشگاه، آزمون، فلش‌کارت، پیوست. فقط محتوای موجود؛ صفر با برچسب واضح. اسناد QA جدا، پاسخ‌نامه بعد از تمرین. لینک دقیق فایل و راهنمای صفر تا اجرا. کد LTR، کپی و دانلود، هشدار قبل از دستورات تغییردهنده، هیچ اجرای خودکار. نقشه دانش با ارتباط واقعی و منع چرخه پیش‌نیاز؛ پیشرفت مطالعه، آزمون و عملی جدا، درصد ساختگی ممنوع.

## غنی‌سازی مرجع و محتوا
حوزه‌های Windows Run/CMD/PowerShell، Linux، MikroTik، Cisco، FortiGate، Wireshark، SQL Server قدیمی/جدید، AD/DNS، SMB/VPN/Print، VMware/Hyper-V، Issabel/Asterisk، امنیت و Backup. کارت شامل محیط/نسخه، کاربرد، syntax، خروجی و تفسیر، ریسک/rollback، منابع و تاریخ بررسی. خبر و مطالب روز فقط با منبع و تاریخ؛ offline daily از بانک محلی، fetch به درخواست کاربر. OCR تصاویر اختیاری و بعد از بودجه عملکرد، به‌صورت import دستی + بازبینی، نه مدل سنگین اجباری. 3 جریان تولید P01/P02/P03 حفظ شوند؛ موبایل تولیدکننده دانشنامه نیست. غنی‌سازی با part_id مستقل، بدون بازنویسی درس موجود. آزمایشگاه عملی/آفلاین، نکته و آزمون واقعی؛ خروجی و نتیجه آزمون اجراشده جدا از مورد انتظار.

## تصمیم‌های ثبت‌شده
ADR-001 بازمهندسی به جای حذف مخزن؛ ADR-002 حفظ Room/Kotlin/Compose مگر دلیل آزموده؛ ADR-003 Windows authoritative برای محتوا، mobile personal data مستقل؛ ADR-004 آفلاین و بدون صوت؛ ADR-005 CI بدون بازنویسی سورس و انتشار؛ ADR-006 مخزن عمومی فقط کد/قرارداد/fixture مصنوعی؛ ADR-007 حفظ main تا Gate انتشار. تصمیم‌های جدید append شوند.
