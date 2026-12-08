<?php
declare(strict_types=1);

const PAYLOAD = 'Divan-5.6.16-Deploy-Repair.zip';
const PAYLOAD_SHA256 = '@PAYLOAD_SHA256@';
const INSTALL_CODE_SHA256 = '@INSTALL_CODE_SHA256@';
const INSTALL_MARK = '@INSTALL_MARK@';
const RELEASE_FILES = @RELEASE_FILES@;
const PUBLIC_DIRECTORIES = [
    'divan', 'divan/admin', 'divan/api',
    'divan/assets', 'divan/assets/css', 'divan/assets/js',
    'play',
];

function page(string $message, bool $form = false, int $status = 200, bool $handledFailure = false): void
{
    $nonce = base64_encode(random_bytes(18));
    // Keep the diagnosis visible even when the host substitutes its own 5xx page.
    http_response_code($handledFailure ? 200 : $status);
    if ($handledFailure) {
        header('X-Divan-Install-Status: ' . $status);
    }
    header('Content-Type: text/html; charset=UTF-8');
    header('Cache-Control: no-store');
    header("Content-Security-Policy: default-src 'none'; style-src 'nonce-$nonce'; script-src 'nonce-$nonce'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'");
    header('Referrer-Policy: no-referrer');
    header('X-Content-Type-Options: nosniff');

    $error = $status >= 400;
    $result = !$error && !$form;
    $heading = 'ترمیم دیوان امتیاز';
    if ($error) {
        $heading = 'نصب انجام نشد';
    } elseif ($result) {
        $heading = 'به‌روزرسانی انجام شد';
    }
    $message = htmlspecialchars($message, ENT_QUOTES | ENT_SUBSTITUTE, 'UTF-8');
    $heading = htmlspecialchars($heading, ENT_QUOTES | ENT_SUBSTITUTE, 'UTF-8');
    $state = $error ? 'error' : ($result ? 'success' : 'info');
    $role = $error ? 'alert' : 'status';
    echo <<<HTML
<!doctype html>
<html lang="fa" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>$heading | دیوان امتیاز</title>
<style nonce="$nonce">
:root {
    color-scheme: dark;
    font: 16px/1.8 Tahoma, "Segoe UI", Arial, sans-serif;
    --ink: #f9f4e9;
    --muted: #bbb7ca;
    --gold: #f2ce86;
    --panel: #211b2e;
    --line: #473957;
}
* { box-sizing: border-box; }
body {
    min-height: 100vh;
    margin: 0;
    padding: clamp(24px, 8vh, 80px) 18px;
    color: var(--ink);
    background: radial-gradient(ellipse at 86% 0%, #3b2945 0, transparent 60%), #130f1c;
}
main {
    max-width: 520px;
    margin: 0 auto;
    border: 1px solid var(--line);
    border-radius: 22px;
    overflow: hidden;
    background: var(--panel);
    box-shadow: 0 24px 70px #100a1891;
}
header, section { padding: clamp(20px, 6vw, 36px); }
header {
    border-block-start: 4px solid var(--gold);
    border-block-end: 1px solid var(--line);
    background: linear-gradient(150deg, #332440, #241d33);
}
header p { color: var(--gold); margin: 0 0 7px; font-size: .88rem; font-weight: 700; }
h1 { margin: 0; font-size: clamp(1.38rem, 5vw, 1.96rem); line-height: 1.55; }
section { display: grid; gap: 20px; }
.notice {
    margin: 0;
    padding: 14px 16px;
    white-space: pre-wrap;
    overflow-wrap: anywhere;
    border-radius: 13px;
    border: 1px solid var(--line);
    background: #1b1628;
    color: #e4ddec;
}
.notice.error { border-color: #9c5261; background: #361f2b; color: #ffd9df; }
.notice.success { border-color: #357862; background: #172f2a; color: #cef4e4; }
form { display: grid; gap: 10px; }
label { font-weight: 700; }
input, button, .links a { font: inherit; border-radius: 11px; }
input { width: 100%; padding: 10px 13px; border: 1px solid #665575; background: #191422; color: var(--ink); }
input::placeholder { color: var(--muted); }
button, .links a {
    padding: 10px 16px;
    border: 1px solid transparent;
    font-weight: 700;
    text-align: center;
}
button { background: var(--gold); color: #261b11; cursor: pointer; }
button:disabled { opacity: .7; cursor: wait; }
:focus-visible { outline: 2px solid #f4d28e; outline-offset: 3px; }
.links { display: flex; flex-wrap: wrap; gap: 10px; }
.links a { text-decoration: none; background: #31243e; border-color: #5b456c; color: var(--ink); flex: 1 1 170px; }
#activity { color: var(--muted); margin: 0; }
#activity:not([hidden])::before {
    content: "";
    display: inline-block;
    width: .8em; height: .8em;
    margin-inline-end: .5em;
    border: 2px solid #6f607f;
    border-top-color: var(--gold);
    border-radius: 50%;
    animation: spin .9s linear infinite;
}
@keyframes spin { to { transform: rotate(360deg); } }
@media (prefers-reduced-motion: reduce) { #activity::before { animation: none !important; } }
</style>
</head>
<body>
<main>
<header>
<p>دیوان امتیاز · نسخهٔ ۵.۶.۱۶</p>
<h1>$heading</h1>
</header>
<section>
<p class="notice $state" role="$role">$message</p>
HTML;

    if ($form) {
        echo <<<HTML
<form method="post" id="install-form">
<label for="key">کد یک‌بارمصرف نصب</label>
<input id="key" name="key" type="password" maxlength="64" required autocomplete="off" dir="ltr">
<button type="submit" id="install-button">پشتیبان‌گیری و نصب</button>
<p id="activity" role="status" hidden>در حال بررسی فایل‌ها و اجرای به‌روزرسانی…</p>
</form>
<script nonce="$nonce">
const form = document.getElementById('install-form');
const button = document.getElementById('install-button');
const indicator = document.getElementById('activity');
form.addEventListener('submit', () => {
    button.disabled = true;
    form.setAttribute('aria-busy', 'true');
    indicator.hidden = false;
});
window.addEventListener('pageshow', () => {
    button.disabled = false;
    form.removeAttribute('aria-busy');
    indicator.hidden = true;
});
</script>
HTML;
    } elseif ($result) {
        echo '<nav class="links" aria-label="بررسی نتیجهٔ نصب"><a href="/play/index.html">باز کردن وب‌اپ</a><a href="/divan/admin/index.php">باز کردن پنل مدیریت</a></nav>';
    }
    echo '</section></main></body></html>';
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

/** A lock is held by an open file handle, so leaving the file on disk does not keep it locked. */
function acquireDeployLock(string $state)
{
    $path = checkedPath($state, 'deploy.lock');
    if (!function_exists('flock')) {
        throw new RuntimeException('تابع flock در PHP هاست فعال نیست. برای نصب ایمن، این تابع را در تنظیمات PHP هاست فعال کنید.');
    }
    if (file_exists($path) && !is_file($path)) {
        throw new RuntimeException('مسیر قفل نصب یک فایل عادی نیست: ' . $path);
    }

    $previous = umask(0077);
    try {
        $handle = @fopen($path, 'c+b');
        // On local Linux filesystems an existing readable lock can also be held without opening it for writing.
        if ($handle === false && is_file($path)) {
            $handle = @fopen($path, 'rb');
        }
    } finally {
        umask($previous);
    }
    requireStep(is_resource($handle), 'PHP به فایل قفل دسترسی ندارد: ' . $path . '. مالکیت و مجوز این فایل را در هاست بررسی کنید.');

    for ($attempt = 0; $attempt < 5; $attempt++) {
        $wouldBlock = 0;
        if (@flock($handle, LOCK_EX | LOCK_NB, $wouldBlock)) {
            return $handle;
        }
        if ($wouldBlock !== 1) {
            fclose($handle);
            throw new RuntimeException('هاست نتوانست روی فایل قفل بگیرد: ' . $path . '. پشتیبانی flock روی فایل‌سیستم هاست را بررسی کنید.');
        }
        if ($attempt < 4) {
            usleep(250000);
        }
    }

    fclose($handle);
    throw new RuntimeException('یک درخواست دیگر قفل نصب را در اختیار دارد. پس از پایان آن، دوباره تلاش کنید.', 423);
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
        requireStep(is_dir($target), 'پوشهٔ لازم پیدا نشد: ' . $rel);
        $modeBefore[$rel] = fileMode($target);
    }

    $backup = $state . '/backup-' . gmdate('Ymd-His') . '-' . bin2hex(random_bytes(5));
    ensurePrivateDirectory($backup);
    $originals = [];
    foreach (RELEASE_FILES as $rel => $info) {
        $target = $entry($rel);
        requireStep(is_dir(dirname($target)), 'پوشهٔ مقصد پیدا نشد: ' . dirname($rel));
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
            if ($oldMode !== 0755) {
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
            if (substr($rel, -4) === '.php' && function_exists('opcache_invalidate')) {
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
            if ($restored && substr($rel, -4) === '.php' && function_exists('opcache_invalidate')) {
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
            if (!@chmod($target, $prior)) {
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
if (PHP_VERSION_ID < 70400) {
    page('برای ترمیم، نسخهٔ PHP دامنه در MultiPHP Manager باید ۷٫۴ یا بالاتر باشد.', false, 500, true);
    return;
}
if (($_SERVER['REQUEST_METHOD'] ?? '') === 'GET') {
    page("فایل Divan-5.6.16-Deploy-Repair.zip را کنار این فایل در public_html بگذارید و کد نصب را وارد کنید.\nقبل از به‌روزرسانی، از فایل‌هایی که تغییر می‌کنند پشتیبان گرفته می‌شود.", true);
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

$lock = null;
try {
    if (function_exists('ignore_user_abort')) {
        @ignore_user_abort(true);
    }
    if (function_exists('set_time_limit')) {
        @set_time_limit(90);
    }
    $root = realpath(__DIR__);
    requireStep(is_string($root) && basename($root) === 'public_html', 'فایل PHP و ZIP را مستقیم در public_html قرار دهید.');
    $state = dirname($root) . '/.divan-deploy';
    ensurePrivateDirectory($state);
    $lock = acquireDeployLock($state);
    requireStep(!file_exists(checkedPath($state, INSTALL_MARK)), 'این نصب قبلاً انجام شده و کد مصرف شده است.');
    [$backup, $moved, $payloadMoved, $selfRemoved] = deploy($root, $state, checkedPath($root, PAYLOAD));
    $result = count(RELEASE_FILES) . " فایل جایگزین و بررسی شدند.\nپشتیبان فایل‌ها: " . $backup;
    $result .= "\nZIPهای قدیمی منتقل‌شده: " . count($moved);
    if (!$payloadMoved || !$selfRemoved) {
        $result .= "\nنصب کامل است. فایل موقت باقی‌مانده را از File Manager به بیرون public_html منتقل کنید.";
    }
    page($result);
} catch (RuntimeException $e) {
    $locked = $e->getCode() === 423;
    page($e->getMessage(), true, $locked ? 423 : 500, true);
} catch (Throwable $e) {
    error_log('[divan deploy] ' . get_class($e) . ': ' . $e->getMessage());
    page('اجرای نصب به خطا خورد. جزئیات در Errors هاست و پشتیبان‌های خصوصی قابل بررسی است.', true, 500, true);
} finally {
    if (is_resource($lock)) {
        flock($lock, LOCK_UN);
        fclose($lock);
    }
}
