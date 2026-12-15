<?php
/** Standalone panel contract check. No real accounts or database are used. */
declare(strict_types=1);
define('DIVAN', true);
require_once __DIR__ . '/../public/app/ad_display.php';
final class Settings {
    public static array $saved = [];
    public static function get(string $key, $fallback) { return self::$saved[$key] ?? $fallback; }
}
final class ApiError extends Exception { public function __construct($key, $message) { parent::__construct($message); } }
function fa_digits($n) { return (string)$n; }
function verify(bool $ok): void { if (!$ok) throw new RuntimeException('Unexpected gift settings'); }
Settings::$saved['ad_display'] = ['slide_seconds' => 8];
verify(AdDisplay::settings()['pro_gift_seconds'] === 600);
verify(AdDisplay::settings()['slide_seconds'] === 8);
foreach ([60, 600, 3600, 86400] as $duration) {
    Settings::$saved['ad_display'] = AdDisplay::validated(['pro_gift_seconds' => (string)$duration]);
    verify(AdDisplay::forClient(['enabled' => true])['display']['pro_gift_seconds'] === $duration);
}
foreach ([0, 59, 86401, 'abc'] as $invalid) {
    try {
        AdDisplay::validated(['pro_gift_seconds' => $invalid]);
        throw new RuntimeException('Invalid gift duration accepted');
    } catch (ApiError $e) {}
}
echo "Reward duration settings PASS\n";
