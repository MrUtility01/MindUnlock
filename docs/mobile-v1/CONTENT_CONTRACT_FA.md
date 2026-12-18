# قرارداد مشترک محتوا — snapshot Windows 0.22.35 / Android 0.6.35

این سند توصیف کد واقعی مبنا و الزامات مهاجرت است، نه ادعای اینکه اندروید همه این APIها را پشتیبانی می‌کند. منبع: app.py، mindunlock/routers/roadmap_content.py، fieldbook.py، mindunlock/services/engineering_delivery.py، static/reference/cards.json، config/MindUnlock-Catalog.csv در ZIP ویندوز 0.22.35.

## شناسه و catalog
- موضوع اصلی t23766e43d59؛ عنوان مسیر پیشرفت فناوری اطلاعات؛ 5110 node ثابت.
- chapter_id = roadmap- + node_id؛ node_id = path- + 24 hex ابتدای SHA256 متن JSON آرایه [parent_id,title,occurrence] با ensure_ascii=False و separators پیش‌فرض Python (فاصله پس از comma). occurrence برای عنوان تکراری زیر همان parent از 1. line شمارش خط فیزیکی 1-based، depth و parent دقیق حفظ شوند.
- Android asset: android/app/src/main/assets/mindunlock-roadmap.txt؛ RoadmapCatalog.kt پارسر و canonical hash. canonical JSON آرایه node با کلیدهای depth,id,line,parent_id,title به ترتیب sort_keys و UTF-8 compact، SHA256 8a83855a041711bc46bbe02cd57992d80583a6cce75051cf6ab7f197ff7ba7ee.
- SHA256 **بایت CSV** ویندوز جداست: c935ac41a53ab5f6cfdcec30a63017e6043a581fd46b497662c2bdba9508d643. این دو هش قابل جایگزینی نیستند.

## Sync read-only v2 (کد موجود ویندوز)
GET /api/sync/roadmap/catalog → format mindunlock-roadmap-catalog-v1, topic_id, topic_title, catalog_sha256, nodes[] شامل id,parent_id,title,depth,line,chapter_id,item_count (فقط verified).
GET /api/sync/manifest?roadmap_only=true → format network-learning-sync-v2, ok, generated_at, topics[], chapters[] با id,title,topic_id,topic_title,order_num,group_name,description,item_count,content_hash؛ media_files[] path,size,sha256,url. صرفاً فصل‌های canonical دارای verified. hash فصل شامل metadata و آیتم‌ها از query canonical؛ SHA256 JSON sort_keys compact؛ metadata_json رشته اصلی، source_uid و created_at. ترتیب digest با ترتیب response فصل الزاماً برابر نیست.
GET /api/sync/chapter/{chapter_id} → format network-learning-sync-chapter-v2, ok, chapter, items[] (فقط verified؛ metadata_json به metadata تبدیل شده). Media endpoint /media/{path}. Cookie nl_session با 15 دقیقه اعتبار در کد مبنا؛ نه credential ثابت، نه ارسال به Git.
محدودیت: v2 فعلی fieldbook/tips/quick reference و همه lab packageها را منتقل نمی‌کند؛ source_uid محلی ممکن است در فصل‌های مختلف تکرار شود. راه‌حل v3 پیشنهادی: identity namespace با mapping نسخه‌دار/alias برای داده شخصی، manifest typed برای هر رکورد و فایل، snapshot digest با قرارداد مشترک canonicalization، staging و activation اتمیک، selective sync و rollback. تا پیاده‌سازی و آزمون هر دو طرف v3 را «موجود» نخوان. API v2 را خراب نکن. محتوای review_required را به verified ارتقا نده؛ سیاست نمایش مطالعه draft با نشان صریح، رسمی فقط verified.

## بسته درس JSON
format mindunlock-roadmap-parts-v1, parts[1..50]. هر Part:
node_id معتبر، part_id الگوی [A-Za-z0-9_-]{1,80}، order 1..10000، title 2..300 chars، markdown 30..100000 chars، tips حداکثر 50، questions حداکثر 30.
Question: question 5..1500، options 2..6 distinct nonempty، correct_index عدد صحیح صفرمبنا و در محدوده واقعی options، explanation 5..4000. محدودیت batch 1.5M chars در model_dump_json. کلید (node_id, part_id)، digest برای تکرار دقیق/تعارض؛ سؤال‌ها و درس واردشده review_required هستند.
نمونه مصنوعی در fixtures/roadmap_parts.example.json.

## Fieldbook
format mindunlock-fieldbook-v1, cases[1..50]. key همان regex؛ node_id معتبر (برای بسته P اجباری)، kind problem/experience/checklist/concept/command/lab/interview/comparison/decision؛ level basic/intermediate/advanced؛ title 3..250، symptom 5..6000، environment <=2000، cause <=6000، diagnosis/solution 5..12000، verification 5..8000، prevention/rollback <=8000، reference <=3000، tags <=500. تکرار (owner, key) با محتوای برابر؛ تضاد نباید overwrite شود. نمونه مصنوعی در fixtures/fieldbook.example.json.

## ZIP تحویل P01/P02/P03
Root Manifest.json و Lab_Map.json اجباری. Manifest format mindunlock-content-delivery-v1، catalog_sha256 = raw CSV SHA، worker یکی از P01/P02/P03، batch str/int مطابق regex شناسه، files[] شامل path,bytes (int),sha256؛ تمام فایل‌ها به جز Manifest.json دقیقاً پوشش داده شوند. محدوده CSV zero-based نیمه‌باز: P01 [0,1886)، P02 [1886,3533)، P03 [3533,5110). Import/ فقط JSON دو نوع بالا، <=5MB هر فایل و <=100 فایل؛ node_id در محدوده، کلید تکراری داخل ZIP رد شود.
Lab_Map format mindunlock-lab-map-v1، labs[] <=200؛ هر lab node_id، type یکی از interactive/script/diagram/analysis/reference، entry و readme اختیاری، files[] (1..300) مسیر کامل واقعاً موجود تحت Labs/{node_id}/، entry در files و readme اگر داده شده در files. آرشیو <=32MiB، expanded <=64MiB، <=1500 عضو و هر فایل <=32MiB، رد فایل رمزگذاری‌شده، نام case-insensitive تکراری، مسیر traversal/absolute/device/reserved Windows، symlink و تعارض file/dir؛ UTF-8 JSON بدون duplicate key/NaN. هیچ اجرای خودکار. QA/Docs/Progress به عنوان درس وارد نشوند. نسخه Windows فعلی commit هر JSON مستقل دارد؛ atomicity کل ZIP هنوز gap است.

## مرجع سریع
Windows static/reference/cards.json آرایه؛ card شامل id,title,group,node_id,node_title,risk,commands[] {shell,text},description,verification,warning,source,references[],review,case (Fieldbook record). id ثابت و یکتا، node معتبر، case.key جدا. ریسک read/change را بدون ادعای ایمنی مطلق نمایش بده؛ copy/download نه execute. منتخب و مرور user-owned و مستقل از کارت قابل جایگزینی. نمونه مصنوعی در fixtures/reference.example.json. Lab HTML و فایل‌ها manifest شوند؛ WebView شبکه و bridge خام نداشته باشد، ورودی نامطمئن isolate و export به تأیید کاربر.

## قواعد سازگاری
fixtureهای این شاخه ساختگی و حداقلی‌اند؛ اجرای سازگاری با Windows واقعی مستلزم ZIP مجاز محلی و تست است. فایل private/publication را با Git عمومی همگام نکن. قرارداد جدید باید JSON schema، نمونه‌ها، test vectors و migration داشته باشد. متن قدیمی بدون review علمی معادل محتوای تأییدشده نیست.

## بازبینی ۰٫۲۲٫۳۷ و اندروید ۰٫۶٫۳۸

اثر انگشت پنج تابع API و مقایسهٔ هر دو بخش فهرست با دو بسته در [آزمون قرارداد](../../android/ci/windows_v2_check.py) و [گزارش](A08_SYNC_FA.md) ثبت شده‌اند. وضعیت ورود configured و authenticated بولی و هنگام ورود username لازم است. پاسخ ورود ok و username و تأیید دوبارهٔ وضعیت لازم دارد. endpoint دانشنامه فیلد ok ندارد. پاسخ فهرست و فصل به ok بولی درست و format دقیق نیاز دارد. فصل فقط رکوردهای دارای chapter_id منطبق و source_uid پایدار و source_status برابر verified را می‌پذیرد. شناسهٔ عددی داخلی جایگزین شناسهٔ پایدار نیست. مورد فاقد هویت معتبر نیاز به اصلاح در مبدأ دارد.

نمونهٔ [windows-v2.json](../../android/app/src/test/resources/windows-v2.json) دلیل محدودیت هش را نشان می‌دهد. قالب روی شبکه تغییر نکرده است. سطح‌های ریسک واقعی کارت‌ها read و info و change و remote هستند. فرض دو سطح برای واردسازی بعدی کافی نیست.

## بازبینی ۱۴ دسامبر ۲۰۲۶ · کارت و مرور

- ورودی اندروید همان آرایهٔ `static/reference/cards.json` است. سازگاری آن با نسخه‌های ۰٫۲۲٫۳۵ و ۰٫۲۲٫۵۲ روی میزبان بررسی شد. قراردادهای P01 تا P03 و پاسخ‌های شبکه تغییری نکرده‌اند. حداکثر ۲۰۰۰ کارت در ۵ میبی‌بایت UTF-8 و ۶۴ کیبی‌بایت به‌ازای هر رکورد پس از مرتب‌سازی کلیدها پذیرفته می‌شود. در خواندن تدریجی نیز بودجهٔ ۸۰ کیبی‌بایتی پیش از هر رکورد اعمال می‌شود. طول و شکل کلیدها و فیلدهای مجاز در [رمزگشای Kotlin](../../android/app/src/main/java/com/mindunlock/app/reference/ReferenceCodec.kt) مشخص است.
- شناسه‌های مستقل کارت و تجربه با پیشوند `win:` ذخیره می‌شوند. عنوان کوتاه انتهای مسیر یا مسیر کامل باید با شناسهٔ سرفصل بخواند. فقط ریسک `info` می‌تواند بدون دستور باشد. `overlaps` صرفاً فهرستی از شناسه‌ها و `asset` و `lab` فقط نام هستند. برنامه نشانی HTTPS را برای کپی نشان می‌دهد. اتصال، دریافت پیوست و اجرای متن انجام نمی‌شود.
- SHA-256 فایل خام بین پیش‌نمایش و ثبت کنترل می‌شود. هش هر رکورد از JSON فشردهٔ UTF-8 با کلیدهای مرتب و ترتیب اصلی آرایه‌ها محاسبه می‌شود. این اثر انگشت برای تشخیص تغییر محلی است. اصالت ناشر و درستی محتوای فایل را تضمین نمی‌کند. ورود یکسان بی‌اثر است. تضاد تازه در زمان ثبت به بازگشت کامل انتخاب‌های آن نوبت می‌انجامد.
- منتخب‌ها و سوابق مرور از طریق [قالب مستقل نسخهٔ ۱](REFERENCE_STATE_V1_FA.md)، [طرح JSON بدنه](reference-state-v1.schema.json)، [نمونهٔ ساختگی](fixtures/reference-state-v1.example.json) و [آزمون رفت‌وبرگشت](../../android/app/src/test/java/com/mindunlock/app/reference/ReferenceLearningTest.kt) تعریف شدند. ورودی واقعی فایل رمزگذاری‌شده است. برنامه علاوه بر طرح، یکتایی شناسه میان همهٔ مرورها، نوع دقیق عدد، نبود کلید تکراری، بودجهٔ ورودی و صحت رمز را بررسی می‌کند. نسخهٔ ۳ پشتیبان شخصی همچنان فقط همان ۱۵ مجموعهٔ قبلی را پوشش می‌دهد.

## بررسی تکمیلی ۱۵ دسامبر ۲۰۲۶

آرایهٔ کارت‌های ویندوز ۰٫۲۲٫۵۶ با همین قرارداد روی میزبان بررسی شد. ۶۳۳ کارت در ۲۷۸ سرفصل، ۶۲۳ دستور و ۷۰ کارت آموزشی بدون دستور شناسایی شدند. اثر انگشت دادهٔ خام برای تشخیص نسخهٔ فایل در اندروید ثبت شد. تغییر حتی یک بایت می‌تواند برچسب نسخه را نامشخص کند. اعتبارسنجی محتوای فایل در هر حالت انجام می‌شود. هیچ دادهٔ خصوصی از بسته منتقل نشد. [جزئیات بررسی](REFERENCE_CHECK.json)
