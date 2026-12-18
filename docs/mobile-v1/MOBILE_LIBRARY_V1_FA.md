# Mobile private knowledge library v1 — 0.6.41 candidate

این قرارداد مکمل Windows Sync v2 است؛ آن را جایگزین یا مخرب نمی‌کند. منبع ویندوز 0.22.69 از بسته محلیِ مجاز استخراج شد، نه از مخزن عمومی. هیچ محتوای خصوصی، DB، حساب، رمز، یادداشت، APK خصوصی یا فایل کاربر در Git ثبت نشد.

## قالب
ZIP با دقیقاً manifest.json، records.jsonl و blobs/{sha256}. manifest: format=mindunlock-mobile-library-v1؛ windows_version؛ catalog_sha256 (canonical، نه هش CSV)؛ record_count؛ counts بر اساس kind؛ records_bytes و records_sha256؛ blobs[] از sha256 و bytes. هر خط JSON یک شیء id,node,kind,title,status,body,data,parent است. node rows دقیقاً همان 5110 شناسه و parent/title/depth محلی‌اند. tip.data.lesson_id به درس همان node اشاره می‌کند. فایل‌ها فقط با نام digest در ZIP خوانده می‌شوند و با SAF به درخواست کاربر ذخیره می‌شوند. داده‌های علمی review_required بدون ارتقا حفظ می‌شوند.

سقف 64MiB آرشیو، 128MiB داده بازشده، 50k رکورد، 256KiB هر خط، 2048 blob و 32MiB هر blob. JSON سخت‌گیر، کنترل شمارش، یکتایی و هش. پایگاه SQLite از داده متنی اعتبارسنجی‌شده ساخته می‌شود؛ SQLite خارجی باز نمی‌شود. فعال‌سازی pointer با AtomicFile و نگهداری یک نسل قبلی، داده شخصی در Room مستقل. هیچ اجرای script، HTML، شبکه یا فرمان خودکار.

## ادغام
تب مطالعه به دانشنامه آفلاین جدید می‌رود. مسیر قدیمی verified و برنامه‌ریز، SRS، GitHub و sync v2 محفوظ. جست‌وجوی محتوای این snapshot، فهرست درختی و فیلتر نوع، صفحه 30تایی، نمایش درس و نکات و تجربه، کارت و دانلود کد، سؤال و سناریو با ذخیره پاسخ آموزشی، پیوست، نشانک، یادداشت و هایلایت در سطح بند با anchor محتوایی. یادداشت و پیشرفت به کلید library:... در UserDatabase متصل‌اند؛ از snapshot مستقل‌اند. برچسب‌های نمای یادداشت از صفحه فعلی استخراج و با جست‌وجوی متن فیلتر می‌شوند. آرشیو جدید هنوز وارد جدول verified یا SRS رسمی نشده؛ گزارش جامع/آزمون رسمی/همگام‌سازی دوطرفه/بازبینی علمی، HTML تعاملی کامل، نمودارها و UI دستگاه واقعی بازند.

برای ساخت خصوصی، فایل ZIP محتوای شخصی را فقط در مسیر android/app/src/main/assets/private-mobile-library.zip قرار دهید (gitignore). در اولین باز کردن تب مطالعه، اگر نسل فعال نیست و asset وجود دارد، واردسازی محلی خودکار انجام می‌شود. بدون asset، SAF یک بار کافی است. GitHub CI فقط fixture مصنوعی دارد. APK عمومی حاوی دانشنامه خصوصی نیست.

## شواهد
مبنا HEAD 09145f73fe2e63f20c06c6bb1f14ca4d6f8b4216، نسخه 0.6.40؛ آخرین CI سبز مستند 4d9504d/run 49533143612. بررسی میزبان ویندوز 31 enrichment و 16157 رکورد: node 5110, lesson 1121, question 2910, tip 4056, case 1430, reference 886, scenario 402, lab_package 123, asset 119. 1047 node دارای درس؛ 242 blob؛ archive SHA256 c8e331c1ae9ffd978708384e9e04d81d817bd5c1d5df6a7f5ee0b75dbf221c8e. اندازه آرشیو 5591850 بایت. همه رکوردهای canonical، درس و سؤال بدون جعل verified؛ فصل‌های دستی قدیمی از خروجی جدید حذف نمایشی شده‌اند، نه از نسخه ویندوز. تست Kotlin fixture افزوده شده؛ نتیجه CI باید از SHA جدید خوانده شود. ساخت و نصب APK خصوصی و آزمون گوشی فعلاً انجام نشده. هیچ انتشار یا merge به main.
