<?php
/** Display controls consumed by current Android and web clients. */
declare(strict_types=1);
if (!defined('DIVAN')) { http_response_code(403); exit; }

final class AdDisplay
{
    public const NUMBERS = [
        'pro_gift_seconds' => ['مدت هدیهٔ سراسری Pro پس از تماشای کامل (ثانیه)', 600, 60, 86400],
        'slide_seconds' => ['زمان هر تصویر اسلایدر (ثانیه)', 5, 2, 30],
        'carousel_close_seconds' => ['زمان ظاهر شدن ضربدر اسلایدر (ثانیه)', 8, 0, 60],
        'idle_seconds' => ['مکث پیش از تمام‌صفحه (ثانیه)', 30, 15, 600],
        'gap_seconds' => ['حداقل فاصلهٔ دو تمام‌صفحه (ثانیه)', 120, 30, 3600],
    ];

    public const IDLE_GAMES = [
        'shalam' => 'شلم', 'menfi' => 'منفی', 'hezartaii' => 'هزارتایی', 'dolo' => 'دو لو گشنیز',
        'hokm' => 'حکم', 'builder' => 'بازی‌ساز',
        'mafia' => 'راوی مافیا', 'panto' => 'پانتومیم', 'spy' => 'جاسوس',
    ];
    public const IDLE_SECTIONS = [
        'home' => 'خانه برنامه', 'hub' => 'ورودی بازی', 'game_setup' => 'آماده‌سازی',
        'referee' => 'تابلوی داوری', 'score_entry' => 'ثبت عدد، امتیاز یا نوبت',
        'result' => 'نتیجه', 'history' => 'تاریخچه', 'ranking' => 'رتبه‌بندی', 'leagues' => 'لیگ‌ها',
        'players' => 'افراد و تیم‌ها', 'settings' => 'تنظیمات', 'about' => 'درباره', 'shop' => 'بخش Pro',
    ];

    private static function selection($input, array $choices): array
    {
        if (!is_array($input)) return array_keys($choices);
        return array_values(array_filter(array_keys($choices), static function ($key) use ($input) {
            return in_array($key, $input, true);
        }));
    }

    public static function settings(): array
    {
        $saved = (array)Settings::get('ad_display', []);
        $values = ['dual_banners' => true];
        foreach (self::NUMBERS as $key => [, $default, $min, $max]) {
            $values[$key] = max($min, min($max, (int)($saved[$key] ?? $default)));
        }
        $values['idle_games'] = self::selection($saved['idle_games'] ?? null, self::IDLE_GAMES);
        $values['idle_sections'] = self::selection($saved['idle_sections'] ?? null, self::IDLE_SECTIONS);
        return $values;
    }

    public static function validated(array $input): array
    {
        $values = ['dual_banners' => true];
        foreach (self::NUMBERS as $key => [$label, $default, $min, $max]) {
            $value = filter_var($input[$key] ?? $default, FILTER_VALIDATE_INT, ['options' => ['min_range' => $min, 'max_range' => $max]]);
            if ($value === false) throw new ApiError('ad_display', $label . ' باید بین ' . fa_digits($min) . ' و ' . fa_digits($max) . ' باشد.');
            $values[$key] = $value;
        }
        $saved = self::settings();
        foreach (['idle_games' => self::IDLE_GAMES, 'idle_sections' => self::IDLE_SECTIONS] as $key => $choices) {
            $values[$key] = self::selection($input[$key] ?? $saved[$key], $choices);
        }
        return $values;
    }

    public static function forClient(array $config): array
    {
        return !empty($config['enabled']) ? $config + ['display' => self::settings()] : $config;
    }
}
