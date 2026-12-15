<?php
/** Isolated exercise of the production ProRewards state machine. Does not test SQL or locking. */
declare(strict_types=1);
define('DIVAN', true);
require_once __DIR__ . '/../public/app/ad_display.php';
require_once __DIR__ . '/../public/app/engagement.php';

final class Settings {
    public static array $display = [];
    public static function get(string $key, $fallback) { return $key === 'ad_display' ? self::$display : $fallback; }
}
final class ApiError extends Exception {
    public function __construct(public string $reason, string $message) { parent::__construct($message); }
}
final class Devices {
    public static function clean(?string $device): ?string { return $device; }
}
final class Clock {
    public static int $time = 1800000000;
    public static function now(): int { return self::$time; }
    public static function sql(?int $t = null): string { return gmdate('Y-m-d H:i:s', $t ?? self::$time); }
}
final class Crypto {
    public static function hash(string $token): string { return hash('sha256', $token); }
}
final class Ads {
    public static function configFor(string $store, bool $pro): array {
        return ['enabled' => true, 'placements' => [['active' => true, 'formats' => ['rewarded'], 'key' => 'rewarded_offer']],
            'ads' => [['id' => 7, 'format' => 'rewarded', 'media' => ['kind' => 'video'],
                'placements' => ['rewarded_offer'], 'reward_seconds' => 30]]];
    }
}
final class Monetization {
    public static function publicConfig(bool $pro): array { return []; }
}
final class Db {
    public static array $devices = [], $watches = [], $grants = [];
    public static function tx(callable $fn) { return $fn(); }
    public static function run(string $query, array $args): void {
        if (!str_contains($query, 'INSERT IGNORE INTO {reward_devices}')) throw new LogicException($query);
        self::$devices[$args[0]] ??= ['user_id' => $args[1], 'claimed_at' => 0];
    }
    public static function value(string $query, array $args): int {
        if (!str_contains($query, 'MAX(claimed_at)')) throw new LogicException($query);
        $max = 0;
        foreach (self::$devices as $r) if ($r['user_id'] === $args[0]) $max = max($max, $r['claimed_at']);
        return $max;
    }
    public static function one(string $query, array $args): ?array {
        if (str_contains($query, '{users}')) return ['id' => $args[0]];
        if (str_contains($query, '{reward_devices}')) return self::$devices[$args[0]] ?? null;
        if (!str_contains($query, '{reward_watches}')) throw new LogicException($query);
        $row = self::$watches[$args[0]] ?? null;
        return $row && $row['user_id'] === $args[1] && $row['device'] === $args[2] ? $row : null;
    }
    public static function insert(string $table, array $row): void {
        if ($table === 'reward_watches') self::$watches[$row['token_hash']] = $row + ['abandoned_at' => null];
        elseif ($table === 'user_grants') self::$grants[] = $row;
        else throw new LogicException($table);
    }
    public static function update(string $table, array $row, string $filter, array $args): void {
        if ($table === 'reward_devices') self::$devices[$args[0]] = $row + self::$devices[$args[0]];
        elseif ($table === 'reward_watches') self::$watches[$args[0]] = $row + self::$watches[$args[0]];
        else throw new LogicException($table);
    }
}
function checkCase(bool $ok, string $case): void {
    if (!$ok) throw new RuntimeException($case);
    echo "PASS $case\n";
}
function refused(string $reason, callable $call, string $case): void {
    try { $call(); } catch (ApiError $e) { checkCase($e->reason === $reason, $case); return; }
    throw new RuntimeException($case);
}
$a = ['id' => 1];
$b = ['id' => 2];
$one = ['device_id' => str_repeat('a',64)];
$two = ['device_id' => str_repeat('b',64)];
$token = ProRewards::start($a, $one, 7)['watch_token'];
refused('incomplete_watch', fn() => ProRewards::claim($a, $one, $token), 'premature callback');
Clock::$time += 31;
refused('incomplete_watch', fn() => ProRewards::claim($b, $one, $token), 'wrong account');
refused('incomplete_watch', fn() => ProRewards::claim($a, $two, $token), 'wrong phone');
checkCase(ProRewards::status(1, $one['device_id'])['next_at'] === 0, 'start and playback failure consume no opportunity');
$start = Clock::now();
ProRewards::claim($a, $one, $token);
ProRewards::claim($a, $one, $token);
checkCase(count(Db::$grants) === 1 && Db::$grants[0]['feature_k'] === 'pro' &&
    Db::$grants[0]['expires_at'] === Clock::sql($start + 600), 'one global 600s grant measured from acceptance');
checkCase(ProRewards::status(1, $one['device_id'])['next_at'] === $start + 86400, 'rolling day');
refused('reward_cooldown', fn() => ProRewards::start($b, $one, 7), 'different account same phone');
refused('reward_cooldown', fn() => ProRewards::start($a, $two, 7), 'same account different phone');
$cancel = ProRewards::start($b, $two, 7)['watch_token'];
ProRewards::abandon($b, $two, $cancel);
Clock::$time += 31;
ProRewards::abandon($b, $two, $cancel);
refused('reward_cooldown', fn() => ProRewards::claim($b, $two, $cancel), 'cancel cannot award');
checkCase(ProRewards::status(2, $two['device_id'])['next_at'] === $start + 86400, 'cancel retry cannot extend cooldown');
Settings::$display = ['pro_gift_seconds' => 900];
Clock::$time = $start + 86400;
$next = ProRewards::start($a, $one, 7)['watch_token'];
Clock::$time += 30;
ProRewards::claim($a, $one, $next);
checkCase(count(Db::$grants) === 2 && Db::$grants[0]['expires_at'] === Clock::sql($start + 600)
    && Db::$grants[1]['expires_at'] === Clock::sql(Clock::now() + 900), 'configuration changes affect fresh grants only');
