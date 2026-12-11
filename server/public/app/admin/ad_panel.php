<?php
/** Shared labels and readiness checks for the advertising pages. */
declare(strict_types=1);
if (!defined('DIVAN')) { http_response_code(403); exit; }

final class AdPanel
{
    public const PRIMARY = ['home_carousel', 'sticky_top', 'sticky_bottom', 'home_inline', 'between_games', 'rewarded_offer'];
    public const METHODS = [
        'home_carousel' => ['اسلایدر خانه', 'داخل قاب دفتر امتیاز، بالای فهرست بازی‌ها.', 'playlist'],
        'sticky_bottom' => ['بنر ثابت', 'بالا یا پایین صفحه، بر اساس جایگاه‌هایی که در کمپین فعال می‌کنید.', 'banner_wide'],
        'between_games' => ['تمام‌صفحه', 'پس از بی‌عملی در صفحات مجاز، با امکان بستن.', 'interstitial'],
        'rewarded_offer' => ['ویدئوی جایزه‌دار', 'در بخش Pro، بعد از انتخاب و تأیید بازیکن.', 'rewarded'],
    ];
    private const PLACES = [
        'home_carousel' => ['اسلایدر دفتر امتیاز', 'خانه، داخل قاب دفتر امتیاز', 'carousel'],
        'home_inline' => ['میان بخش‌های خانه', 'خانه، میان آمار و بازی‌ها', 'inline'],
        'home_bottom' => ['پایین خانه', 'خانه، بعد از فهرست بازی‌ها', 'bottom'],
        'home_corner' => ['گوشه خانه', 'خانه، گوشهٔ پایین صفحه', 'corner'],
        'history_inline' => ['تاریخچه', 'میان فهرست بازی‌های ثبت‌شده', 'inline'],
        'hub_inline' => ['ورودی بازی‌ها', 'صفحهٔ اصلی مافیا، پانتومیم یا جاسوس', 'inline'],
        'result_bottom' => ['نتیجه بازی', 'پایین نتیجهٔ بازی پایان‌یافته', 'bottom'],
        'ranking_inline' => ['رتبه‌بندی', 'پایین فهرست رتبه‌بندی', 'bottom'],
        'settings_bottom' => ['تنظیمات', 'پایین محتوای تنظیمات', 'bottom'],
        'referee_idle' => ['بی‌عملی در داوری', 'جایگاه سازگار با کمپین‌های قبلی تمام‌صفحه', 'modal'],
        'between_games' => ['تمام‌صفحه پس از بی‌عملی', 'روی صفحهٔ مجاز، پس از بی‌عملی', 'modal'],
        'rewarded_offer' => ['ویدئوی جایزه‌دار Pro', 'بخش Pro، بعد از تأیید کاربر', 'reward'],
        'sticky_bottom' => ['بنر سرتاسری پایین', 'لبهٔ پایین صفحه، به‌جز بخش‌هایی که مستثنا می‌کنید', 'bottom-bar'],
        'sticky_top' => ['بنر سرتاسری بالا', 'لبهٔ بالای صفحه، به‌جز بخش‌هایی که مستثنا می‌کنید', 'top-bar'],
        'pay_before' => ['پیش از پرداخت', 'صفحهٔ وب پیش از پرداخت', 'inline'],
        'pay_after' => ['پس از پرداخت', 'صفحهٔ وب پس از پرداخت', 'inline'],
        'site_top' => ['سایت، بالای خانه', 'زیر معرفی بالای سایت', 'inline'],
        'site_middle' => ['سایت، میان خانه', 'میان بخش‌های معرفی سایت', 'inline'],
        'site_bottom' => ['سایت، انتهای خانه', 'پیش از بخش دریافت برنامه', 'bottom'],
        'site_pages' => ['سایت، صفحه‌های دیگر', 'بالای صفحه‌هایی مثل Pro و دریافت برنامه', 'inline'],
    ];

    public const TARGETS = Ads::BANNER_TARGETS;

    public static function previewPages(array $placement): array
    {
        switch ($placement['k']) {
            case 'sticky_top':
            case 'sticky_bottom':
                $blocked = Ads::stickyExclusions($placement['screens'] ?? null);
                $pages = array_intersect_key(self::TARGETS, Ads::ZONES + ['game_setup' => true, 'shop' => true]);
                if (!in_array('referee', $blocked, true)) {
                    foreach (['shalam', 'menfi', 'hezartaii', 'dolo', 'panto'] as $game) {
                        if (!in_array($game, $blocked, true)) $pages[$game . '_board'] = 'تابلوی ' . self::TARGETS[$game];
                    }
                }
                return array_diff_key($pages, array_flip($blocked));
            case 'hub_inline':
                return array_intersect_key(self::TARGETS, array_flip(['panto','spy','mafia']));
            case 'referee_idle':
            case 'between_games':
                return ['shalam_board' => 'تابلوی شلم', 'menfi_board' => 'تابلوی منفی', 'panto_board' => 'پانتومیم'];
            case 'result_bottom':
                return ['shalam_result' => 'نتیجهٔ شلم', 'menfi_result' => 'نتیجهٔ منفی', 'panto_result' => 'نتیجهٔ پانتومیم', 'spy_result' => 'نتیجهٔ جاسوس'];
            default:
                return [];
        }
    }

    public static function place(array $placement): array
    {
        return self::PLACES[$placement['k']] ?? [$placement['title'], $placement['title'], 'inline'];
    }

    public static function creativeSize(string $key, int $width, int $height): string
    {
        if (in_array($key, ['referee_idle', 'between_games', 'rewarded_offer'], true)) return '۱۰۸۰ × ۱۹۲۰ عمودی یا ۱۹۲۰ × ۱۰۸۰ افقی';
        if ($key === 'home_carousel') return '۱۲۸۰ × ۷۲۰ افقی';
        return fa_digits(($width * 3) . ' × ' . ($height * 3));
    }

    public static function title(string $key): string
    {
        return self::PLACES[$key][0] ?? $key;
    }

    public static function tabs(string $active): void
    {
        if (Admin::$native) return;
        $tabs = ['ads' => 'کمپین‌های مستقیم', 'placements' => 'نقشه و جایگاه‌ها', 'media' => 'رسانه‌ها', 'iranads' => 'شبکه‌های ایرانی', 'adnetwork' => 'قواعد نمایش'];
        ?>
        <nav class="ad-tabs" aria-label="بخش‌های تبلیغات">
          <?php foreach ($tabs as $key => $label): if (!Admin::can($key)) continue; ?>
            <a href="index.php?p=<?= e($key) ?>" <?= $active === $key ? 'aria-current="page"' : '' ?>><?= e($label) ?></a>
          <?php endforeach; ?>
        </nav>
        <?php
    }

    public static function badge(bool $on): string
    {
        return $on ? '<span class="badge ok">روشن</span>' : '<span class="badge warn">خاموش</span>';
    }

    public static function availability(array $ad, array $placements, bool $enabled, string $priority, bool $siteEnabled, bool $payEnabled): array
    {
        $now = Clock::now();
        if (empty($ad['active'])) return ['paused', 'خاموش', ''];
        if (!empty($ad['ends_at']) && Clock::ts($ad['ends_at']) <= $now) return ['ended', 'پایان‌یافته', 'warn'];
        if (!empty($ad['starts_at']) && Clock::ts($ad['starts_at']) > $now) return ['scheduled', 'زمان‌بندی‌شده', 'info'];
        if (!Ads::insideHours($ad, $now)) return ['scheduled', 'خارج از ساعت نمایش', 'info'];
        if (isset($ad['total_cap']) && (int)($ad['impressions_total'] ?? 0) >= (int)$ad['total_cap']) return ['blocked', 'سقف نمایش پر شده', 'warn'];

        $browserSlots = $appSlots = false;
        foreach (explode(',', (string)$ad['placements']) as $key) {
            $slot = $placements[$key] ?? null;
            if ($slot === null || !$slot['active']) continue;
            if ($slot['screen'] === 'site') {
                $browserSlots = $browserSlots || $siteEnabled;
                continue;
            }
            if ($slot['screen'] === 'pay') {
                $browserSlots = $browserSlots || $payEnabled;
                continue;
            }
            if (in_array($ad['format'], explode(',', $slot['formats']), true) && ($key !== 'home_carousel' || in_array($ad['mkind'] ?? null, ['image','gif','video'], true))
                && ($slot['position'] !== 'sticky' || count(Ads::stickyExclusions($slot['screens'] ?? null)) < count(self::TARGETS))) $appSlots = true;
        }
        if ($browserSlots || ($appSlots && $enabled && $priority !== 'network_only' && !empty($ad['stores']))) return ['ready', 'آمادهٔ نمایش', 'ok'];
        if ($appSlots && !$enabled) return ['blocked', 'کلید سراسری خاموش', 'warn'];
        if ($appSlots && $priority === 'network_only') return ['blocked', 'منبع روی فقط شبکه', 'warn'];
        return ['blocked', 'جایگاه قابل نمایش ندارد', 'warn'];
    }
}
