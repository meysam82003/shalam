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
foreach (Features::defaults() as [$key, $title, $description, $section]) {
    // Count each palette below. Do not double count its container.
    if ($key === 'themes' || $key === 'leagues') continue; // The legacy league switch is for pre-5.6.21 clients.
    addRow($key, $title, $section, Features::initialMode($key) === 'pro', 'Android + web',
        str_starts_with($key, 'board.') ? 'رایگان روی وای‌فای اندروید' : '—');
}
foreach (Catalog::items('themes') as $id => $title)
    addRow("themes.$id", $title, 'ظاهر', in_array($id, $premium, true));
$free = count(array_filter($rows, fn($r) => $r[3] === 'رایگان'));
$total = count($rows);
echo "# ممیزی دسترسی شاخهٔ توسعه ۵.۶.۲۱\n\n";
echo "این شمارش اولیه مربوط به امکانات موجود در کد نصب تازه است. تنظیمات واقعی پنل و خریدها ممکن است متفاوت باشند. هر قابلیت مستقل پنل، هر پوسته و هر بازی جدید یک واحد است. مسیر ورود، اتصال، تعداد بازیکن و دکمه‌ها واحد جداگانه نیستند. بازی‌های ناتمامِ فاقد مسیر اجرا در شمارش نیامده‌اند. برچسب وب به معنی وجود کد مشترک است و آزمون دستگاه را تضمین نمی‌کند.\n\n";
printf("از %d مورد، %d رایگان (%.1f٪) و %d ویژه (%.1f٪) است. کلید قدیمی لیگ دوباره شمرده نشده است. این نسبت با اضافه شدن سایر بازی‌ها باید دوباره بررسی شود.\n\n", $total, $free, $free * 100 / $total, $total-$free, ($total-$free)*100/$total);
echo "| شناسه | عنوان | گروه | پیش‌فرض | محیط | میزبان |\n|---|---|---|---|---|---|\n";
foreach ($rows as $row) echo '| ' . implode(' | ', $row) . " |\n";
