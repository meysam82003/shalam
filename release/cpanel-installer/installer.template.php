<?php
declare(strict_types=1);

const PAYLOAD = 'Divan-5.6.16-Deploy-Payload.zip';
const PAYLOAD_SHA256 = '@PAYLOAD_SHA256@';
const INSTALL_CODE_SHA256 = '@INSTALL_CODE_SHA256@';
const INSTALL_MARK = '@INSTALL_MARK@';
const RELEASE_FILES = @RELEASE_FILES@;
const PUBLIC_DIRECTORIES = [
    'divan', 'divan/admin', 'divan/api',
    'divan/assets', 'divan/assets/css', 'divan/assets/js',
    'play', 'downloads',
];

function page(string $message, bool $form = false, int $status = 200): void
{
    http_response_code($status);
    header('Content-Type: text/html; charset=UTF-8');
    header('Cache-Control: no-store');
    header("Content-Security-Policy: default-src 'none'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'");
    header('Referrer-Policy: no-referrer');
    header('X-Content-Type-Options: nosniff');

    $safe = htmlspecialchars($message, ENT_QUOTES | ENT_SUBSTITUTE, 'UTF-8');
    echo '<!doctype html><html lang="fa" dir="rtl"><meta charset="utf-8">';
    echo '<meta name="viewport" content="width=device-width, initial-scale=1">';
    echo '<title>به‌روزرسانی دیوان امتیاز</title><h1>استقرار دیوان امتیاز ۵.۶.۱۶</h1><pre dir="auto">', $safe, '</pre>';
    if ($form) {
        echo '<form method="post"><label for="key">کد یک‌بارمصرف نصب</label> ';
        echo '<input id="key" name="key" type="password" maxlength="64" required autocomplete="off" dir="ltr"> ';
        echo '<button type="submit">پشتیبان‌گیری و اعمال به‌روزرسانی</button></form>';
    }
    echo '</html>';
}

function requireStep(bool $ok, string $message): void
{
    if (!$ok) {
        throw new RuntimeException($message);
    }
}

/** All relative paths are fixed in the release manifest. Never traverse a symlink. */
function checkedPath(string $root, string $relative): string
{
    $current = $root;
    foreach (explode('/', $relative) as $part) {
        requireStep($part !== '' && $part !== '.' && $part !== '..', 'مسیر بسته نامعتبر است.');
        $current .= DIRECTORY_SEPARATOR . $part;
        clearstatcache(true, $current);
        requireStep(!is_link($current), 'پیوند نمادین در مسیر پیدا شد: ' . $relative);
    }
    return $current;
}

function fileMode(string $path): int
{
    $mode = @fileperms($path);
    requireStep($mode !== false, 'خواندن مجوز فایل یا پوشه ممکن نشد.');
    return (int)$mode & 0777;
}

function ensurePrivateDirectory(string $path): void
{
    requireStep(!is_link($path), 'مسیر پشتیبان پیوند نمادین است.');
    if (!is_dir($path)) {
        requireStep(@mkdir($path, 0700, true), 'ساخت پوشهٔ خصوصی پشتیبان ممکن نشد.');
    }
    requireStep(@chmod($path, 0700), 'ایمن‌کردن پوشهٔ خصوصی پشتیبان ممکن نشد.');
}

function writePrivate(string $path, string $contents): void
{
    $previous = umask(0077);
    try {
        requireStep(@file_put_contents($path, $contents, LOCK_EX) === strlen($contents), 'نوشتن پشتیبان خصوصی ممکن نشد.');
        requireStep(@chmod($path, 0600), 'ثبت مجوز فایل پشتیبان ممکن نشد.');
    } finally {
        umask($previous);
    }
}

function readerFor(string $path): callable
{
    if (class_exists('ZipArchive')) {
        $zip = new ZipArchive();
        requireStep($zip->open($path) === true, 'باز کردن ZIP ناموفق بود.');
        requireStep($zip->numFiles === count(RELEASE_FILES), 'تعداد فایل‌های ZIP با این نسخه هم‌خوانی ندارد.');
        return static function (string $rel, int $size) use ($zip): string {
            $bytes = $zip->getFromName($rel, $size + 1);
            requireStep(is_string($bytes) && strlen($bytes) === $size, 'فایل داخل بسته ناقص است: ' . $rel);
            return $bytes;
        };
    }
    if (class_exists('PharData')) {
        $zip = new PharData($path);
        return static function (string $rel, int $size) use ($zip): string {
            requireStep(isset($zip[$rel]) && $zip[$rel]->getSize() === $size, 'فایل داخل بسته ناقص است: ' . $rel);
            return $zip[$rel]->getContent();
        };
    }
    throw new RuntimeException('برای باز کردن ZIP، هاست باید افزونهٔ PHP Zip یا Phar را فعال داشته باشد.');
}

function writeStage(string $path, string $bytes, int $mode): void
{
    requireStep(@file_put_contents($path, $bytes) === strlen($bytes), 'نوشتن فایل موقت ممکن نشد.');
    requireStep(@chmod($path, $mode), 'تنظیم مجوز فایل موقت ممکن نشد.');
}

function addStage(array &$staged, string $rel, string $destination, string $bytes): void
{
    $temp = @tempnam(dirname($destination), '.divan-stage-');
    requireStep(is_string($temp) && dirname($temp) === dirname($destination), 'ساخت فایل موقت در مسیر مقصد ممکن نشد: ' . $rel);
    $staged[$rel] = $temp;
    writeStage($temp, $bytes, 0644);
}

function restoreFile(string $destination, string $previous, int $mode): bool
{
    $temp = @tempnam(dirname($destination), '.divan-restore-');
    if (!is_string($temp)) {
        return false;
    }
    $restored = @copy($previous, $temp) && @chmod($temp, $mode) && @rename($temp, $destination);
    if (!$restored) {
        @unlink($temp);
    }
    return $restored;
}

/** Only old deployment archives in public_html. Keep them recoverable outside the public directory. */
function archiveOldPackages(string $root, string $backup): array
{
    $moved = [];
    foreach (new DirectoryIterator($root) as $item) {
        if (!$item->isFile() || $item->isLink()) {
            continue;
        }
        $name = $item->getFilename();
        $pattern = '/^Divan-(\d+\.\d+\.\d+)-(?:Safe-Overlay|Server-PWA-Update|Deploy-Payload|01-Server-Upgrade|02-Web-Upgrade)\.zip$/iD';
        if (!preg_match($pattern, $name, $match) || !version_compare($match[1], '5.6.16', '<')) {
            continue;
        }
        if (@rename($item->getPathname(), $backup . '/archive-' . $name)) {
            $moved[] = $name;
        }
    }
    return $moved;
}

function deploy(string $root, string $state, string $payload): array
{
    $entry = static fn(string $name): string => checkedPath($root, $name);
    foreach (['divan/storage/config.php', 'divan/storage/install.lock', 'divan/api/index.php',
        'play/manifest.webmanifest', 'play/boot.js', 'play/play.css'] as $required) {
        requireStep(is_file($entry($required)), 'پایهٔ نصب پیدا نشد: ' . $required . ' . هیچ فایلی جایگزین نشد.');
    }
    foreach (['play/assets', 'play/fonts'] as $required) {
        requireStep(is_dir($entry($required)), 'پوشهٔ نسخهٔ فعلی پیدا نشد: ' . $required . ' . هیچ فایلی جایگزین نشد.');
    }
    $worker = $entry('play/sw.js');
    $marker = is_readable($worker) ? @file_get_contents($worker, false, null, 0, 2048) : false;
    requireStep(is_string($marker) && preg_match("/const VERSION = '(5\.6\.15-42|5\.6\.16-43)'/", $marker) === 1,
        'این نصب برای انتقال از ۵.۶.۱۵ یا ترمیم ۵.۶.۱۶ است. نسخهٔ پایه با play/sw.js تأیید نشد.');
    requireStep(is_file($payload) && is_readable($payload), 'ZIP نصب را کنار فایل PHP در public_html آپلود کنید.');
    requireStep(hash_file('sha256', $payload) === PAYLOAD_SHA256, 'ZIP همنام، بستهٔ درست و کامل این نصب نیست.');
    $read = readerFor($payload);

    $modeBefore = [];
    foreach (PUBLIC_DIRECTORIES as $rel) {
        $target = $entry($rel);
        requireStep(is_dir($target) || ($rel === 'downloads' && !file_exists($target)), 'پوشهٔ لازم پیدا نشد: ' . $rel);
        $modeBefore[$rel] = is_dir($target) ? fileMode($target) : null;
    }

    $backup = $state . '/backup-' . gmdate('Ymd-His') . '-' . bin2hex(random_bytes(5));
    ensurePrivateDirectory($backup);
    $originals = [];
    foreach (RELEASE_FILES as $rel => $info) {
        $target = $entry($rel);
        requireStep(is_dir(dirname($target)) || dirname($rel) === 'downloads', 'پوشهٔ مقصد پیدا نشد: ' . dirname($rel));
        requireStep(!file_exists($target) || is_file($target), 'مقصد یک فایل عادی نیست: ' . $rel);
        $originals[$rel] = is_file($target) ? fileMode($target) : null;
        if ($originals[$rel] !== null) {
            $previous = $backup . '/files/' . $rel;
            ensurePrivateDirectory(dirname($previous));
            requireStep(@copy($target, $previous) && @chmod($previous, 0600), 'گرفتن بکاپ فایل ممکن نشد: ' . $rel);
            requireStep(hash_file('sha256', $target) === hash_file('sha256', $previous), 'تطبیق نسخهٔ پشتیبان ممکن نشد: ' . $rel);
        }
    }
    writePrivate($backup . '/manifest.json', json_encode(['release' => '5.6.16', 'files' => $originals, 'directories' => $modeBefore], JSON_PRETTY_PRINT | JSON_THROW_ON_ERROR));

    $staged = [];
    $applied = [];
    $changedDirs = [];
    $mark = $state . '/' . INSTALL_MARK;
    try {
        foreach ($modeBefore as $rel => $oldMode) {
            $target = $entry($rel);
            if ($oldMode === null) {
                requireStep(@mkdir($target, 0755), 'ساخت پوشه ممکن نشد: ' . $rel);
                $changedDirs[$rel] = $oldMode;
                requireStep(@chmod($target, 0755), 'تنظیم مجوز پوشه ممکن نشد: ' . $rel);
            } elseif ($oldMode !== 0755) {
                requireStep(@chmod($target, 0755), 'تنظیم مجوز پوشه ممکن نشد: ' . $rel);
                $changedDirs[$rel] = $oldMode;
            }
        }
        foreach (RELEASE_FILES as $rel => [$size, $hash]) {
            $bytes = $read($rel, $size);
            requireStep(hash('sha256', $bytes) === $hash, 'تطبیق فایل داخل بسته ممکن نشد: ' . $rel);
            addStage($staged, $rel, $entry($rel), $bytes);
        }
        foreach ($staged as $rel => $temp) {
            requireStep(@rename($temp, $entry($rel)), 'جایگزینی فایل ممکن نشد: ' . $rel);
            $applied[] = $rel;
        }
        foreach (RELEASE_FILES as $rel => [$size, $hash]) {
            $target = $entry($rel);
            requireStep(hash_file('sha256', $target) === $hash && fileMode($target) === 0644, 'تأیید نهایی فایل ناموفق بود: ' . $rel);
        }
        foreach ($applied as $rel) {
            if (str_ends_with($rel, '.php') && function_exists('opcache_invalidate')) {
                @opcache_invalidate($entry($rel), true);
            }
        }
        writePrivate($mark, basename($backup));
    } catch (Throwable $e) {
        $errors = [];
        @unlink($mark);
        foreach (array_reverse($applied) as $rel) {
            $target = $root . '/' . $rel;
            $prior = $originals[$rel];
            $restored = $prior === null ? @unlink($target) : restoreFile($target, $backup . '/files/' . $rel, $prior);
            if (!$restored) {
                $errors[] = $rel;
            }
            if ($restored && str_ends_with($rel, '.php') && function_exists('opcache_invalidate')) {
                @opcache_invalidate($target, true);
            }
        }
        foreach (array_reverse($staged, true) as $temp) {
            if (is_file($temp)) {
                @unlink($temp);
            }
        }
        foreach (array_reverse($changedDirs, true) as $rel => $prior) {
            $target = $root . '/' . $rel;
            if (!($prior === null ? @rmdir($target) : @chmod($target, $prior))) {
                $errors[] = $rel;
            }
        }
        $result = $errors ? 'برگشت کامل نشد. مسیرهای نیازمند بررسی: ' . implode('، ', $errors)
            : 'تغییرات انجام‌شده برگشتند.';
        throw new RuntimeException($e->getMessage() . "\n" . $result . "\nپشتیبان: " . $backup);
    }

    clearstatcache(true, $payload);
    unset($read);
    try {
        $moved = archiveOldPackages($root, $backup);
    } catch (Throwable $e) {
        error_log('[divan deploy cleanup] ' . $e->getMessage());
        $moved = [];
    }
    $payloadMoved = @rename($payload, $backup . '/installed-payload.zip');
    $selfRemoved = @unlink(__FILE__);
    return [$backup, $moved, $payloadMoved, $selfRemoved];
}

$host = strtolower((string)($_SERVER['HTTP_HOST'] ?? ''));
$isSecure = in_array(strtolower((string)($_SERVER['HTTPS'] ?? '')), ['on', '1'], true);
if (!$isSecure || !in_array($host, ['divan-emtiaz.ir', 'www.divan-emtiaz.ir', 'divan-emtiaz.ir:443', 'www.divan-emtiaz.ir:443'], true)) {
    page('این فایل را از نشانی HTTPS دامنهٔ دیوان باز کنید.', false, 403);
    return;
}
if (($_SERVER['REQUEST_METHOD'] ?? '') === 'GET') {
    page("ابتدا ZIP مخصوص نصب را کنار این فایل در public_html آپلود کنید.\nاین فرم روی فایل‌های انتشار و مجوز مسیرهای عمومی کار می‌کند.", true);
    return;
}
if (($_SERVER['REQUEST_METHOD'] ?? '') !== 'POST') {
    page('روش درخواست معتبر نیست.', false, 405);
    return;
}
$key = $_POST['key'] ?? null;
if (!is_string($key) || strlen($key) > 64 || !hash_equals(INSTALL_CODE_SHA256, hash('sha256', trim($key)))) {
    page('کد نصب درست نیست.', true, 403);
    return;
}

ignore_user_abort(true);
@set_time_limit(90);
$lock = null;
try {
    $root = realpath(__DIR__);
    requireStep(is_string($root) && basename($root) === 'public_html', 'فایل PHP و ZIP را مستقیم در public_html قرار دهید.');
    $state = dirname($root) . '/.divan-deploy';
    ensurePrivateDirectory($state);
    $lockPath = checkedPath($state, 'deploy.lock');
    $lock = @fopen($lockPath, 'c');
    requireStep(is_resource($lock) && flock($lock, LOCK_EX | LOCK_NB), 'یک نصب دیگر در حال اجراست.');
    requireStep(!file_exists(checkedPath($state, INSTALL_MARK)), 'این نصب قبلاً انجام شده و کد مصرف شده است.');
    [$backup, $moved, $payloadMoved, $selfRemoved] = deploy($root, $state, checkedPath($root, PAYLOAD));
    $result = count(RELEASE_FILES) . " فایل جایگزین و بررسی شدند.\nپشتیبان فایل‌ها: " . $backup;
    $result .= "\nZIPهای قدیمی منتقل‌شده: " . count($moved);
    if (!$payloadMoved || !$selfRemoved) {
        $result .= "\nنصب کامل است. فایل موقت باقی‌مانده را از File Manager به بیرون public_html منتقل کنید.";
    }
    $result .= "\nوب‌اپ: /play/index.html\nپنل: /divan/admin/index.php\nAPK سایت: /downloads/Divan-5.6.16-Site.apk";
    page($result);
} catch (RuntimeException $e) {
    page($e->getMessage(), false, 500);
} catch (Throwable $e) {
    error_log('[divan deploy] ' . get_class($e) . ': ' . $e->getMessage());
    page('اجرای نصب به خطا خورد. جزئیات در Errors هاست و پشتیبان‌های خصوصی قابل بررسی است.', false, 500);
} finally {
    if (is_resource($lock)) {
        flock($lock, LOCK_UN);
        fclose($lock);
    }
}
