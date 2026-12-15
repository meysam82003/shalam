<?php
/** Audit the clean-install policy. An edited production panel is intentionally never queried. */
declare(strict_types=1);
define('DIVAN', true);
require_once __DIR__ . '/../server/public/app/domain.php';
require_once __DIR__ . '/../server/public/app/catalog.php';
$seed = file_get_contents(__DIR__ . '/../server/public/app/migrations.php');
if (!preg_match("/'pro_items' => .+?=== 'themes' \\? '([a-z,]+)'/", $seed, $match))
    throw new RuntimeException('Review the palette seed before updating this audit.');
$premium = explode(',', $match[1]);
$rows = [];
function addRow(string $id, string $title, string $group, bool $pro, string $devices = 'Android + web', string $host = '—'): void {
    global $rows;
    if (isset($rows[$id])) throw new RuntimeException("Duplicate ID $id");
    $rows[$id] = [$id, $title, $group, $pro ? 'Pro' : 'رایگان', $devices, $host];
}
if (!str_contains($seed, "['mafia','teams','leagues','rankings']")) throw new RuntimeException('Review feature defaults');
foreach (Features::defaults() as [$key, $title, $description, $section]) {
    // Count each palette below. Do not double count its container.
    if ($key === 'themes') continue;
    addRow($key, $title, $section, str_starts_with($key, 'mafia') || in_array($key, ['teams','leagues','rankings'], true));
}
foreach (Catalog::items('themes') as $id => $title)
    addRow("themes.$id", $title, 'ظاهر', in_array($id, $premium, true));
foreach (['shalam'=>'شلم','menfi'=>'منفی','hokm'=>'حکم'] as $id => $title)
    addRow("play.$id", $title, 'ورق', false);
addRow('referee.hokm','ثبت امتیاز حکم','داوری',false);
addRow('party.truth','جرئت یا حقیقت','دورهمی',false);
foreach (['three'=>'دوز','four'=>'چهار در خط','flip'=>'اتللو'] as $id => $title)
    addRow("board.$id", $title, 'فکری', false, 'Android + web', 'رایگان روی وای‌فای اندروید');
$free = count(array_filter($rows, fn($r) => $r[3] === 'رایگان'));
$total = count($rows);
echo "# ممیزی دسترسی شاخهٔ توسعه ۵.۶.۲۱\n\n";
echo "این شمارش اولیه مربوط به امکانات موجود در کد نصب تازه است. تنظیمات واقعی پنل و خریدها ممکن است متفاوت باشند. هر قابلیت مستقل پنل، هر پوسته و هر بازی جدید یک واحد است. مسیر ورود، اتصال، تعداد بازیکن و دکمه‌ها واحد جداگانه نیستند. بازی‌های ناتمامِ فاقد مسیر اجرا در شمارش نیامده‌اند. برچسب وب به معنی وجود کد مشترک است و آزمون دستگاه را تضمین نمی‌کند.\n\n";
printf("از %d مورد، %d رایگان (%.1f٪) و %d ویژه (%.1f٪) است. نسبت ۶۰/۴۰ و سیاست لیگ پایه هنوز به پذیرش نرسیده‌اند.\n\n", $total, $free, $free * 100 / $total, $total-$free, ($total-$free)*100/$total);
echo "| شناسه | عنوان | گروه | پیش‌فرض | محیط | میزبان |\n|---|---|---|---|---|---|\n";
foreach ($rows as $row) echo '| ' . implode(' | ', $row) . " |\n";
