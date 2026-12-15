# دیوان امتیاز ۵.۶.۲۱، ناقص و منتشرنشده

مبنای بررسی کد ۵.۶.۲۰ با کد ۴۷ روی 1a6992d است. نسخه تولید، گواهی و پایگاه داده اصلی دست‌نخورده می‌مانند. شناسه‌های دامنه و بندهای سند در [فهرست پذیرش](acceptance-5.6.21.json) ثبت شده‌اند. شماره L شماره خط سند مالک است. نتیجه آزمون جزئی دلیلی برای پذیرش کل بند نیست.

## ممیزی مبنا

| دامنه | وضعیت در مبنا | شواهد |
|---|---|---|
| امتیازشمار چهار بازی | موجود | GameModels، GameEngines، GameStore، MenfiDeal، ScreenShalam و ScreenMenfi |
| پانتومیم، جاسوس و راوی | موجود، نیازمند اتصال | PantoEngine، SpyEngine، MafiaFlow |
| لیگ، افراد، آمار، قوانین و تاریخچه | نیازمند توسعه | LeagueEngine، PersonStats، StatsEngine، RulePresets، ScreenHistory |
| انتقال | ناقص برای بازی زنده | GameTransfer و ScreenTransfer انتقال داده دارند. نشستی برای حرکت زنده پیدا نشد. |
| بازی دیجیتال ورق، تخته، ربات، بازی‌ساز و باشگاه | جدید | ScreenHome برای چهار بازی به SetupScreen داوری می‌رود. |
| هویت و پوسته | موجود | RoyalTheme، RoyalAvatars و ThemeTest با ۱۸ پوسته |
| هدیه | نیازمند توسعه | ProRewards در engagement.php یک ساعت می‌دهد. قفل حساب و دستگاه با دریافت یا خروج تأییدشده شروع می‌شود. MafiaTrial جداست. |
| خروجی | نیازمند آزمون | app/build.gradle سه فروشگاه و حداقل API 21 دارد. direct پسوند site دارد. webapp همان کد اصلی را با TeaVM می‌سازد. |

مسیر فایل‌های Kotlin در app/src/main/java/com/meysam/divanemtiaz است. آزمون‌ها در app/src/test/java/com/meysam/divanemtiaz هستند. گیت نهایی به همه بندهای سند، نصب با امضای قبلی، آزمون چند گوشی، رگرسیون داده و اعتبارسنجی همه خروجی‌های یک کامیت وابسته است.
