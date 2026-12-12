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
