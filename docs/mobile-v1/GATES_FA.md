# Gateهای مهندسی و شواهد

همه معیارهای عددی هدف پیشنهادی هستند؛ تا اندازه‌گیری واقعی، وضعیت open/untested. برای تست هر release: commit SHA، مدل دستگاه/OS/RAM، نوع build، تعداد و اندازه رکوردها، سناریو و زمان/P50/P95/PSS، log و نتیجه. تست واحد/CI و emulator جای گوشی واقعی را نمی‌گیرند.

| Gate | شرط پذیرش |
|---|---|
| G00 | inventory کامل source+dependencies+DB+workflows، تصمیم و ریسک ثبت، build baseline تکرارپذیر |
| G01 | بدون صوت/ASR/TTS/mic، بدون download خودکار سنگین؛ tracked-source unit/build success، APK inspection |
| G02 | dataset 100k ترکیبی با متن واقعی‌نما و رکوردهای طولانی و چندرسانه؛ query page <=50، عدم full table materialization در UI؛ I/O خارج main، cancel؛ EXPLAIN/index، benchmark و migration بدون حذف |
| G03 | 360/412/600/840dp، فونت 1–1.5، RTL صحیح و code LTR، dark/light، rotation و process death، screen reader؛ مسیر اصلی <=3 انتخاب از خانه |
| G04 | 5110 node با hash دقیق، parent/order و status واقعی؛ درس/QA/attachment مجزا، restore scroll anchor، جست‌وجو/یادداشت/هایلایت |
| G05 | reference import و reimport exact no duplicate، conflict reject، source/status/risk visible، favorite و review پایدار، query bounded |
| G06 | quiz رسمی verified only، practice draft clearly flagged، key validation، scoring و timer مقاوم به restart، bank mistakes و SRS |
| G07 | lab offline فقط مجاز، هیچ bridge/remote execute/file traversal، malicious HTML/URL reject، progress/download/result |
| G08 | test ZIP bombs، duplicate key، hash/ID/range mismatch، symlink، partial import/crash، reimport، cancellation و resume؛ activation اتمیک محتوا/فایل‌ها یا journal+recovery اثبات‌شده؛ v2 backward compatibility |
| G09 | roundtrip backup/restore با migration همه نسخه‌های پشتیبانی‌شده، FK/integrity، امضای APK و update identity، بدون loss، no plaintext secrets in Git/log؛ fail closed auth/TLS policy |
| G10 | حداقل یک گوشی 4GB RAM یا کمتر و Android 8+ سازگار و یک دستگاه جدید؛ 60 دقیقه مطالعه/مرور/سوییچ/آفلاین بدون ANR/OOM/crash؛ cold launch P95 هدف <2s در دستگاه مرجع مشخص؛ PSS مطالعه معمول هدف <150MiB؛ search P95 <500ms پس از index warm؛ idle بدون polling/background CPU غیرضروری؛ APK پایه هدف <20MB (معیار ABI/build مشخص)، اندازه محتوا جدا؛ باتری و دیسک اندازه‌گیری |
| G11 | تمام معیارهای لازم سبز و گزارش محدودیت‌ها، APK artifact واقعی، امضا و تست upgrade از نسخه کاربر، rollback، release notes و hash؛ هیچ ادغام/انتشار صرفاً بر مبنای compile |

## وضعیت پذیرش در handoff
G00 open (ممیزی اولیه)، G01 partial (حذف صوت و CI مبنا موفق؛ بررسی APK و دستگاه باز)، G02–G11 open. وضعیت CI جدید باید از run مربوط به commit خودش خوانده شود. هیچ هدف performance به عنوان نتیجه اعلام نشده است.

## ارزیابی ۱۳ دسامبر ۲۰۲۶

شواهد [اجرای ۴۸۹۶۷۹۹۶۶۷۸](https://github.com/MrUtility01/MindUnlock/actions/runs/48967996678) مربوط به آخرین تغییر کد در 4b64b01 است. [خروجی ماشینی](BUILD_EVIDENCE.json) و [گزارش تحویل](A00_A02_FA.md) دامنهٔ آزمون و ریسک‌های باقی‌مانده را مشخص می‌کنند.

| معیار | وضعیت و شاهد | برای پذیرش کامل |
|---|---|---|
| G00 | پذیرفته در دامنهٔ ممیزی شاخه. منبع، نسخه و workflow، مسیرها، پایگاه، وابستگی‌های مستقیم و زمان اجرا، خطرها و ساخت‌های موفق متعدد مستندند | هنگام تغییر ساخت یا وابستگی، فهرست و اثرانگشت را دوباره تولید کنید. بازتولید فرایند ساخت به معنی یکسان بودن بایت‌های امضای موقت نیست |
| G01 | جزئی. بررسی سورس، DEX و ZIP، نبود مجوز میکروفون و مدل همراه، کنترل وابستگی و تأیید امضای APK در CI | مشاهدهٔ شروع و رفتار شبکه روی دستگاه و آزمون نبود دانلود ناخواسته |
| G02 | جزئی. دو بنچمارک ۱۰۰ هزار مطلب، صفحه‌بندی، تغییر زنده، لغو، مهاجرت Room و حفاظت از داده | رسانهٔ کامل، سنجش حافظه و رشتهٔ اصلی، پایگاه در نسخه‌های مختلف Android، وقفه و فشار حافظه |
| G03 و G04 | رابط فارسی، تم روشن، درخت ثابت و جست‌وجو در سورس و آزمون پایه | UI تطبیقی، راهبری، دسترس‌پذیری، بازیابی محل مطالعه و تفکیک کامل محتوا |
| G05 تا G07 | بخشی از کارت‌های مرجع و مقایسه، صف مرور، کلید معتبر، خودارزیابی و مراحل آزمایشگاه پوشش دارند | انتقال بانک واقعی، بازیابی منتخب‌ها، آزمون زمان‌دار پایدار، بانک خطا و محیط ایزولهٔ آزمایشگاه |
| G08 و G09 | جزئی. لغو و خرابی تصویر، برگشت تراکنش، کنترل نشست، بازیابی شخصی و شبیه‌سازی خطای SQLite | ZIP، تطبیق دقیق قرارداد Windows v2، چرخهٔ خرابی و راه‌اندازی دوباره، TLS واقعی، امضا و به‌روزرسانی با دادهٔ موجود |
| G10 و G11 | باز. نسخهٔ Debug بازرسی شد. شمارهٔ تولید و Release صادر نشده است | اجرای سناریوهای دستگاه و ارتقا، ارزیابی بودجه‌های بالا و تصمیم انتشار |

## ارزیابی تکمیلی ۰٫۶٫۳۸

[آزمون‌های ساخت 49078911251](https://github.com/MrUtility01/MindUnlock/actions/runs/49078911251) و [گزارش بازبینی](A08_SYNC_FA.md) شواهد جدید G01، G02، G08 و G09 هستند. نتیجهٔ ۲۲۵ آزمون، مهاجرت‌های پایگاه محتوا تا ۳، بررسی API ۲۶ و ۳۵ با Robolectric، پشتیبان ۱۰٬۱۲۰ رکوردی، فهرست ۱۰۰ هزار رسانه و بازگشایی پایگاه تأیید شد. پذیرش کامل این معیارها همچنان به دستگاه، انتقال زنده، ZIP، سنجش منابع و آزمون ارتقا نیاز دارد. وضعیت G00 باقی است و معیار تازه‌ای بسته نشد.

## ارزیابی ۱۵ دسامبر ۲۰۲۶

در [اجرای 49492054106](https://github.com/MrUtility01/MindUnlock/actions/runs/49492054106) و [گزارش A05](A05_REFERENCE_FA.md)، G00 پذیرفته، G01 تا G09 دارای شواهد جزئی، G10 و G11 باز هستند. G03 فقط برای چند مسیر رابط مرجع در چیدمان RTL با اندازهٔ آزمایشی ۳۶۰×۸۰۰ روی API ۳۵ شاهد دارد. انطباق همهٔ صفحات، قلم بزرگ، حالت تاریک، دسترس‌پذیری، چرخش و مرگ فرایند بازند.

برای G05، مهاجرت Room، ۶۳۳ کارت مصنوعی، تضاد، لغو، بازخوانی، مرور، منتخب‌ها و بازیابی رمزگذاری‌شده پوشش دارند. ورود سه فایل واقعی با SQL مهاجرت در میزبان بررسی شد. آزمون عملی انتخابگر سند گوشی، محتوای واقعی در Android، پایداری پس از توقف فرایند و زمان جست‌وجو هنوز لازم است. G09 به علت تفاوت گواهی Debug و فقدان آزمون ارتقای درجا پذیرش کامل نگرفته است.
