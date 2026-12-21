# پذیرش ۵.۶.۲۱ — دامنهٔ جدید مالک

پرامپت: owner-scope-5.6.21-card-first.md. ماتریس قبلی بدون تغییر بایگانی است.

مبنای Sol: 96bf41ac1848eda37f07ca5a71dc3fa743fe77ed. انتشار ممنوع تا پذیرش و اجازه مالک.

## وضعیت بندهای قدیمی بر اساس دامنه جدید

| دامنه | تعداد |
|---|---:|
| CONDITIONAL_NARD | 8 |
| LEGACY_PRESERVATION | 3 |
| OUT_OF_SCOPE_NEW_GAME | 37 |
| PACK_B_INTEGRATION | 6 |
| SOL_SCOPED | 361 |

## بندهای جدید / اصلاح‌شده

| بند | الزام | وضعیت |
|---|---|---|
| HEZ-01 | Unique physical cards; configurable decks/jokers/seats, six cards first, one central face; team mode | PARTIAL |
| HEZ-02 | Fixed dealer; next completed hand starter is right of previous starter, first to right of dealer | PARTIAL |
| HEZ-03 | 2/4/6 packets; switch from stock to top of middle only between complete shares | PARTIAL |
| HEZ-04 | Partial stock or insufficient middle: stop and await referee; no mixed share | PARTIAL |
| HEZ-05 | DROP irreversible; all initially exposed matching top series including own and ally plus contiguous middle; no cascading into covered | PARTIAL |
| HEZ-06 | Scoring 5/10/20/40 and -50 if no captured series, team aggregation, leftover middle unscored | PARTIAL |
| HEZ-07 | Tie/target: owner confirmed pause and referee decision | PARTIAL |
| HEZ-08 | Actual local/AI UI, gestures, table, history, backup, league, Pro | PARTIAL |
| HEZ-09 | Secure private network projection, host checkpoint, reconnect and two physical phones | PARTIAL |
| HEZ-10 | Complete browser play, real Android play and five-level AI strength benchmark | PARTIAL |
| CARD-TABLE-GATE | میز واقعی یکپارچه، صندلی‌ها دور میز، دست خود پایین، حرکت جاری وسط، نوبت واضح؛ سری روباز هزارتایی جلوی صندلی؛ تأیید مالک پس از تست ظاهر | NOT RUN |
| DOLO-01 | قواعد تأییدشدهٔ دولو و آزمون موتور/Codec؛ حداقل دو نفر نهایی هنوز نیازمند تأیید است | PARTIAL |
| B-01 | Contract and individual integration of Hearts, Rummy, War, Blackjack, Poker, Bluff, Solitaire (B owns engines/UI) | NOT RUN |
| NARD-GATE | Actual APK visual test and owner approval before listing in final catalog | NOT RUN |

## شواهد این بسته
- بازآزمون سورس مشترک 343b3b6: مرورگر بدون اینترنت، قرعه جام و ثبت حضوری و قهرمان و بازیابی نتیجه PASS؛ بازی واقعی تک‌نفره با ۲۶ حرکت بازیکن و ذخیره/ادامه و مرور نیز PASS.
- داوری حضوری جام: ثبت امتیاز هر نفر، کنترل مجموع، توقف تساوی و تصمیم داور، اتصال به قهرمان جام، تاریخچه، باشگاه و ادغام نسخه پشتیبان؛ ساخت داخلی اندروید و ۳۳۷ تست PASS. تست واقعی UI جام در انتظار اجراست.
- سنجش قدرت ۱۹۲ بازی جفت‌شده: معمولی ۴۲ برد از ۴۸ مقابل آسان؛ حرفه‌ای ۲۴ مقابل معمولی، استاد ۲۳ مقابل حرفه‌ای و سلطان ۲۰ مقابل استاد. برتری پایدار سطوح بالاتر تأیید نشد؛ PARTIAL. نتایج و کد بازتولید در JSON و tools/benchmarks/HezarBotProbe.kt.
- جام دیجیتال: میز واحد برای اعضای دو تیم، مسابقات دوره‌ای/حذفی/گروهی، تساوی و بازی تعیین‌کننده، قفل ترکیب اتاق و ادغام نسخه پشتیبان؛ ساخت داخلی اندروید و مجموعهٔ ۳۳۵ تست PASS. داوری حضوری جام و تست UI لیگ هنوز بازند.
- ساخت داخلی اندروید و مجموعهٔ کامل ۳۳۲ آزمون JVM پس از اتصال موتور شبکه: PASS، بدون خطا یا آزمون ردشده.
- مرورگر واقعی و آفلاین: ۲۶ حرکت بازیکن مقابل ربات، ذخیره و ادامه، نتیجه و مرور عمومی بدون دست خصوصی؛ PASS روی درخت 1f99646c.
- شش تست هدفمند شبکه شامل TCP رمزنگاری‌شده و اتصال مجدد همان صندلی، رد پیام قدیمی، محرمانگی ۱۲ صندلی، توافق جایگزین و انتقال نتیجه؛ PASS. گوشی واقعی و هات‌اسپات NOT RUN.

- بستهٔ محلی جدید: ۳۲۶ آزمون JVM و ساخت APK داخلی پاس، ۶۴۹ بررسی PHP/MariaDB روی محیط ایزوله پاس. تست واقعی UI و شبکه باز است.
- ساخت داخلی اندروید و ۳۱۹ آزمون JVM روی درخت کامیت 7359b2f پاس، بدون خطا/رد/پرش. دستگاه فیزیکی و امضای انتشار انجام نشده‌اند.

- ۹ آزمون هدفمند JVM هزارتایی پاس. بدون تست دستگاه واقعی، UI کامل، اتصال، یا پذیرش نهایی.
- قانون هم‌زمانی غارت و ثابت بودن دست‌دهنده از پاسخ مالک.
- مالک تأیید کرد: در تساوی پس از رسیدن به هدف، توقف و تصمیم داور؛ بدون اعلام خودکار برنده.
- سقف دیجیتال ۱۲ نفر/۴ دسته/۲۴ جوکر فعلاً محدودیت منابع، نه قاعده بازی.
- کاتالوگ، زیرساخت و یکپارچه‌سازی B هنوز نیازمند کار.
- تمام ۴۱۵ شناسه و ۱۰۱ گروه در JSON حفظ شده‌اند.

## دستور تکمیلی مالک — ۲۱ دسامبر ۲۰۲۶
- شلم و منفی فقط مرجع منطق چیدمان هستند، نه طرح نهایی یا تأییدشده. پنل‌ها و دکمه‌های جدا به معنی میز واقعی نیستند. جزئیات بازطراحی با مالک هماهنگ شود؛ توسعهٔ موتور در این فاصله متوقف نشود.
- دولو: ۵۲ ورق بدون جوکر، پخش مساوی، حذف پایین‌ترین رتبه‌ها به‌جز دوی گشنیز، حرکت به راست، رعایت خال، حکم با دارنده و اولین حرکت با هر ورق مجاز. موفقیت با رسیدن به عدد یا بیشتر؛ مجموع اعلام‌ها می‌تواند بیشتر از تعداد دست‌ها باشد. پرسش «کی می‌خواهد بیشتر از حداقل بخواند؟». حداقل‌های قابل تغییر ۳ برای ۳–۴ نفر، ۲ برای ۵–۶ نفر، ۱ برای ۷ نفر به بالا؛ حداقل دو نفر نهایی هنوز تأیید نشده است.
- بازبینی پیش از ادامه: HEAD گیت‌هاب 7e91fe7، فایل‌های نیمه‌تمام محلی قبلی هنگام از دسترس خارج شدن محیط push نشده بودند. شواهد جدید فقط پس از اجرای مجدد مستند شوند.

- بازیابی موتور دولو: ۹ آزمون هدفمند JVM پاس؛ تطبیق وابستگی‌های قواعد و Codec با سورس HEAD، تبدیل دقیق خال، کنترل پخش و مهره، اعلام مستقل، امتیاز، حذف، تساوی و ذخیره/بازپخش. حداقل دو نفر نهایی بدون تعیین صریح تنظیم نشده و اعلام مسدود می‌ماند. بیلد کامل و UI/شبکه/لیگ این بسته هنوز اجرا نشده‌اند.
