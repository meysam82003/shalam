<?php
/** Installs a signed, versioned overlay inside an existing Divan deployment. */
declare(strict_types=1);

if (!defined('DIVAN')) { http_response_code(403); exit; }

final class HostUpdate
{
    public const SIGNING_CONTEXT = "DIVAN-HOST-UPDATE-v1\n";
    public const MAX_UPLOAD = 48 * 1024 * 1024;
    private const MAX_TOTAL = 96 * 1024 * 1024;
    private const MAX_FILE = 24 * 1024 * 1024;
    private const CERT_SHA256 = 'bdf49332de48f6e06e3d55c380a11479243ab404291151df8de1f9f4bf25d0aa';

    public static function upload(): string
    {
        $file = $_FILES['package'] ?? [];
        $path = $file['tmp_name'] ?? null;
        if (($file['error'] ?? null) !== UPLOAD_ERR_OK || !is_string($path) || !is_uploaded_file($path)) {
            throw new RuntimeException('فایل ZIP کامل دریافت نشد. اندازهٔ فایل و سقف بارگذاری PHP هاست را بررسی کنید.');
        }
        return $path;
    }

    /** Restricted to the server code, web app and presentation files maintained in the project. */
    public static function allowed(string $path): bool
    {
        if (strlen($path) > 200 || !preg_match('~^[A-Za-z0-9][A-Za-z0-9_.-]*(?:/[A-Za-z0-9][A-Za-z0-9_.-]*)*$~D', $path)) return false;
        if (in_array($path, ['index.html', 'download.html', 'pro.html', 'about.html', 'contact.html',
            'privacy.html', 'terms.html', 'refund.html', 'robots.txt', 'sitemap.xml', 'favicon.svg'], true)) return true;
        if (preg_match('~^divan/(?:app/(?:admin/)?[a-z][a-z0-9_]*|(?:admin|api|transfer)/index|pay/(?:buy|start|return|state|webhook)|index|site|cron|push-cron)\.php$~D', $path)) return true;
        if (preg_match('~^play/(?:index\.html|manifest\.webmanifest|(?:boot|host|divan|sw)\.js|play\.css)$~D', $path)) return true;
        return preg_match('~^(?:divan/assets|site-assets|play/(?:assets|fonts|icons|res|vendor))/[^/].*\.(?:png|webp|jpg|jpeg|gif|svg|ico|woff2?|ttf|css|js|json|mp3|wav|ogg|tsv)$~Di', $path) === 1;
    }

    private static function check(bool $valid, string $message): void
    {
        if (!$valid) throw new RuntimeException($message);
    }

    private static function path(string $root, string $name, bool $create = false): string
    {
        $parts = explode('/', $name);
        $leaf = array_pop($parts);
        foreach ($parts as $part) {
            $root .= '/' . $part;
            clearstatcache(true, $root);
            self::check(!is_link($root), 'یک پوشهٔ مقصد پیوند نمادین است.');
            if ($create && !is_dir($root)) self::check(@mkdir($root, 0755), 'ساخت پوشهٔ مقصد ممکن نشد.');
            self::check(is_dir($root), 'پوشهٔ مقصد پیدا نشد.');
        }
        $target = $root . '/' . $leaf;
        clearstatcache(true, $target);
        self::check(!is_link($target) && (!file_exists($target) || is_file($target)), 'یکی از مقصدها فایل عادی نیست.');
        return $target;
    }

    private static function privateDir(string $path): void
    {
        self::check(!is_link($path), 'پوشهٔ پشتیبان پیوند نمادین است.');
        if (!is_dir($path)) self::check(@mkdir($path, 0700) || is_dir($path), 'هاست اجازهٔ ساخت پوشهٔ خصوصی پشتیبان را نمی‌دهد.');
        self::check((fileperms($path) & 0077) === 0 || @chmod($path, 0700), 'ایمن‌کردن پوشهٔ پشتیبان ممکن نشد.');
    }

    private static function put(string $path, string $bytes, int $mode = 0600): void
    {
        $perm = umask(0077);
        try {
            self::check(@file_put_contents($path, $bytes) === strlen($bytes) && @chmod($path, $mode),
                'نوشتن فایل موقت یا پشتیبان ممکن نشد.');
        } finally { umask($perm); }
    }

    private static function replaceJson(string $path, array $data): void
    {
        $temp = $path . '.' . bin2hex(random_bytes(6));
        try {
            self::put($temp, json_encode($data, JSON_THROW_ON_ERROR));
            self::check(@rename($temp, $path), 'ثبت وضعیت نصب ممکن نشد.');
        } finally { if (is_file($temp)) @unlink($temp); }
    }

    private static function readJson(string $path, int $limit = 400000): array
    {
        if (!is_file($path)) return [];
        $raw = @file_get_contents($path, false, null, 0, $limit + 1);
        self::check(is_string($raw) && strlen($raw) <= $limit, 'وضعیت نصب قابل خواندن نیست.');
        $data = json_decode($raw, true);
        self::check(is_array($data), 'وضعیت نصب معتبر نیست.');
        return $data;
    }

    private static function documentRoot(): string
    {
        $root = realpath(dirname(App::$root));
        $served = realpath((string)($_SERVER['DOCUMENT_ROOT'] ?? ''));
        self::check($root !== false && $root === $served && realpath(App::$root) === $root . '/divan',
            'نصب خودکار برای چیدمان فعلی هاست دردسترس نیست. دامنه باید پوشه‌های divan و play را کنار هم داشته باشد.');
        self::check(is_dir($root . '/play') && !is_link($root . '/play') && !is_link($root . '/divan'), 'مسیرهای سایت و وب‌اپ آماده نیستند.');
        return $root;
    }

    /** Bootstrap may fall back to Phar only after the entire archive's trusted digest matches. */
    private static function archive(string $upload, string $folder, ?string $pinned): array
    {
        $size = @filesize($upload);
        self::check($size !== false && $size > 0 && $size <= self::MAX_UPLOAD, 'اندازهٔ بستهٔ به‌روزرسانی معتبر نیست.');
        if ($pinned !== null) self::check(hash_equals($pinned, (string)hash_file('sha256', $upload)), 'این نصاب با این نسخهٔ ZIP جفت نیست.');
        if (class_exists('ZipArchive')) {
            $zip = new ZipArchive();
            self::check($zip->open($upload, ZipArchive::CHECKCONS) === true, 'ساختار ZIP معتبر نیست.');
            $names = [];
            for ($i = 0; $i < $zip->numFiles; $i++) {
                $name = $zip->getNameIndex($i);
                $stat = $zip->statIndex($i);
                self::check(is_string($name) && $stat !== false && !isset($names[$name]), 'ZIP ورودی تکراری یا نامعتبر دارد.');
                $os = $attr = 0;
                if ($zip->getExternalAttributesIndex($i, $os, $attr) && $os === 3) {
                    self::check((($attr >> 16) & 0170000) === 0100000, 'ZIP باید تنها فایل‌های عادی داشته باشد.');
                }
                $names[$name] = (int)$stat['size'];
                self::check(count($names) <= 1503, 'تعداد فایل‌های ZIP بیشتر از حد پشتیبانی است.');
            }
            return [$names, static function (string $name, int $size) use ($zip): string {
                $bytes = $zip->getFromName($name, max(1, $size + 1));
                self::check(is_string($bytes) && strlen($bytes) === $size, 'محتوای فایل داخل ZIP ناقص است.');
                return $bytes;
            }];
        }
        self::check($pinned !== null && class_exists('PharData'), 'برای نصب از داخل پنل، افزونهٔ ZipArchive در PHP هاست را فعال کنید.');
        $zipPath = $folder . '/package.zip';
        self::check(@copy($upload, $zipPath), 'کپی بسته ممکن نشد.');
        @chmod($zipPath, 0600);
        $zip = new PharData($zipPath);
        $names = [];
        foreach (new RecursiveIteratorIterator($zip) as $entry) {
            $name = substr($entry->getPathname(), strlen('phar://' . $zipPath . '/'));
            $names[$name] = $entry->getSize();
        }
        return [$names, static function (string $name, int $size) use ($zip): string {
            $bytes = $zip[$name]->getContent();
            self::check(strlen($bytes) === $size, 'محتوای فایل داخل ZIP ناقص است.');
            return $bytes;
        }];
    }

    private static function manifest(array $names, callable $read, string $fingerprint): array
    {
        foreach (['manifest.json' => 256000, 'signature.bin' => 4096, 'signer.der' => 8192] as $entry => $max) {
            self::check(isset($names[$entry]) && $names[$entry] > 0 && $names[$entry] <= $max, 'شناسنامهٔ امضاشدهٔ بسته ناقص است.');
        }
        $raw = $read('manifest.json', $names['manifest.json']);
        $cert = $read('signer.der', $names['signer.der']);
        self::check(hash_equals($fingerprint, hash('sha256', $cert)), 'گواهی بسته با امضای رسمی دیوان هم‌خوانی ندارد.');
        $pem = "-----BEGIN CERTIFICATE-----\n" . chunk_split(base64_encode($cert), 64, "\n") . "-----END CERTIFICATE-----\n";
        self::check(function_exists('openssl_verify') && openssl_verify(self::SIGNING_CONTEXT . $raw,
            $read('signature.bin', $names['signature.bin']), $pem, OPENSSL_ALGO_SHA256) === 1, 'امضای دیجیتال بسته معتبر نیست.');
        $manifest = json_decode($raw, true);
        self::check(is_array($manifest) && ($manifest['format'] ?? null) === 1 && is_int($manifest['serial'] ?? null)
            && is_int($manifest['base'] ?? null) && is_string($manifest['version'] ?? null)
            && preg_match('/^\d{1,3}\.\d{1,3}\.\d{1,3}$/D', $manifest['version']) === 1
            && is_array($manifest['files'] ?? null) && count($manifest['files']) > 0 && count($manifest['files']) + 3 === count($names),
            'ساختار شناسنامهٔ بسته معتبر نیست.');
        $total = 0;
        foreach ($manifest['files'] as $name => $info) {
            self::check(is_string($name) && self::allowed($name) && is_array($info) && is_int($info['size'] ?? null)
                && $info['size'] >= 0 && $info['size'] <= self::MAX_FILE && isset($names['files/' . $name])
                && $info['size'] === $names['files/' . $name] && is_string($info['sha256'] ?? null)
                && preg_match('/^[a-f0-9]{64}$/D', $info['sha256']) === 1, 'بسته یکی از مسیرهای مجاز یا اندازهٔ فایل‌ها را رعایت نکرده است.');
            $total += $info['size'];
            self::check($total <= self::MAX_TOTAL, 'حجم بازشدهٔ بسته بیش از ظرفیت نصاب است.');
        }
        return $manifest;
    }

    private static function rollback(string $root, string $backup, array $files): void
    {
        foreach (array_reverse($files, true) as $name => $info) {
            self::check(self::allowed($name), 'مسیر ثبت‌شده برای بازیابی معتبر نیست.');
            $target = self::path($root, $name);
            if ($info['mode'] === null) {
                if (is_file($target)) self::check(hash_file('sha256', $target) === $info['new'] && @unlink($target), 'بازگرداندن یکی از فایل‌های تازه ممکن نشد.');
                continue;
            }
            if (is_file($target) && hash_file('sha256', $target) === $info['old']) {
                self::check((fileperms($target) & 0777) === $info['mode'] || @chmod($target, $info['mode']), 'بازگرداندن مجوز فایل ممکن نشد.');
                continue;
            }
            self::check(is_file($target) && hash_file('sha256', $target) === $info['new'], 'یکی از فایل‌ها بیرون از نصاب تغییر کرده است. گزارش پشتیبان را بررسی کنید.');
            $source = self::path($backup, (string)$info['index']);
            self::check(is_file($source) && hash_file('sha256', $source) === $info['old'], 'فایل پشتیبان برای بازیابی سالم نیست.');
            $temp = $backup . '/restore-' . $info['index'];
            self::check(@copy($source, $temp) && @chmod($temp, $info['mode']) && @rename($temp, $target), 'جایگزینی فایل پشتیبان ممکن نشد.');
            if (function_exists('opcache_invalidate')) @opcache_invalidate($target, true);
        }
    }

    public static function install(string $upload, ?string $pinned = null): array
    {
        $root = self::documentRoot();
        if ($pinned !== null) {
            $worker = self::path($root, 'play/sw.js');
            $marker = is_readable($worker) ? @file_get_contents($worker, false, null, 0, 2048) : false;
            self::check(is_string($marker) && preg_match("/const VERSION = '(5\.6\.16-43|5\.6\.17-44)'/", $marker) === 1,
                'این نصب یک‌باره برای وب‌اپ ۵.۶.۱۶ یا ۵.۶.۱۷ ساخته شده است.');
        }
        return self::apply($root, $upload, $pinned, self::CERT_SHA256, static function (): string {
            $backup = Backup::create('manual', 'پیش از به‌روزرسانی سایت، پنل و وب‌اپ');
            return (string)$backup['file'];
        });
    }

    /** Isolated filesystem integration tests can provide their own root and signing certificate. */
    public static function apply(string $root, string $upload, ?string $pinned, string $fingerprint, callable $databaseBackup): array
    {
        self::check(realpath($root) === $root && basename($root) !== '', 'مسیر نصب معتبر نیست.');
        $state = dirname($root) . '/.divan-deploy';
        self::privateDir($state);
        $lockPath = self::path($state, 'deploy.lock');
        self::check(function_exists('flock'), 'قفل فایل روی این هاست در دسترس نیست.');
        $mask = umask(0077);
        try {
            $lock = @fopen($lockPath, 'c+b');
            if ($lock === false && is_file($lockPath)) $lock = @fopen($lockPath, 'rb');
        } finally { umask($mask); }
        self::check(is_resource($lock), 'دسترسی به فایل قفل ممکن نشد.');
        try {
            $busy = 0;
            self::check(flock($lock, LOCK_EX | LOCK_NB, $busy), $busy === 1
                ? 'یک به‌روزرسانی دیگر در حال اجراست. پس از پایان آن دوباره تلاش کنید.' : 'هاست نتوانست قفل نصب را بگیرد.');
            $record = self::path($state, 'host-release.json');
            $journal = self::path($state, 'host-pending.json');
            $current = self::readJson($record);
            $pending = self::readJson($journal);
            if ($pending) {
                self::check(($pending['root'] ?? null) === $root && preg_match('/^host-update-[a-f0-9]{20}$/D', (string)($pending['backup'] ?? '')) === 1
                    && is_array($pending['files'] ?? null), 'گزارش نصب قبلی معتبر نیست.');
                if (($current['serial'] ?? 0) < $pending['serial']) self::rollback($root, $state . '/' . $pending['backup'], $pending['files']);
                self::check(@unlink($journal), 'ثبت پایان بازیابی نصب قبلی ممکن نشد.');
            }
            $work = $state . '/host-update-' . bin2hex(random_bytes(10));
            self::privateDir($work);
            $prepared = [];
            try {
                [$names, $read] = self::archive($upload, $work, $pinned);
                $manifest = self::manifest($names, $read, $fingerprint);
                self::check($manifest['serial'] > ($current['serial'] ?? 0), 'این به‌روزرسانی قبلاً نصب شده یا از نسخهٔ فعلی قدیمی‌تر است.');
                self::check($manifest['base'] === ($current['serial'] ?? 0) && ($pinned !== null || $manifest['base'] > 0), 'این بسته برای نسخهٔ نصب‌شده ساخته نشده است.');
                $rootDevice = @stat($work)['dev'] ?? null;
                $index = 0;
                foreach ($manifest['files'] as $name => $info) {
                    $target = self::path($root, $name, true);
                    self::check($rootDevice !== null && (@stat(dirname($target))['dev'] ?? null) === $rootDevice, 'پوشهٔ پشتیبان و مقصد روی فایل‌سیستم یکسان نیستند.');
                    $bytes = $read('files/' . $name, $info['size']);
                    self::check(hash_equals($info['sha256'], hash('sha256', $bytes)), 'یکی از فایل‌ها با نسخهٔ رسمی هم‌خوانی ندارد.');
                    self::put($work . '/new-' . $index, $bytes);
                    $exists = is_file($target);
                    $oldHash = null;
                    $mode = null;
                    if ($exists) {
                        $oldHash = hash_file('sha256', $target);
                        $mode = fileperms($target) & 0777;
                        $old = $work . '/' . $index;
                        $mask = umask(0077);
                        try { $copied = @copy($target, $old); } finally { umask($mask); }
                        self::check($copied && @chmod($old, 0600) && hash_file('sha256', $old) === $oldHash,
                            'نسخهٔ پشتیبان یکی از فایل‌ها تأیید نشد.');
                    }
                    $prepared[$name] = ['index' => $index++, 'old' => $oldHash, 'mode' => $mode, 'new' => $info['sha256']];
                }
                unset($read);
                if (is_file($work . '/package.zip')) @unlink($work . '/package.zip');
                $db = $databaseBackup();
                $before = ['root' => $root, 'serial' => $manifest['serial'], 'backup' => basename($work), 'files' => $prepared, 'database' => $db];
                self::replaceJson($work . '/backup.json', $before);
                self::replaceJson($journal, $before);
                try {
                    // The service worker activates the new web version only after the new scripts are in place.
                    $order = array_keys($prepared);
                    if (isset($prepared['play/sw.js'])) {
                        $order = array_values(array_diff($order, ['play/sw.js']));
                        $order[] = 'play/sw.js';
                    }
                    foreach ($order as $name) {
                        $source = $work . '/new-' . $prepared[$name]['index'];
                        $target = self::path($root, $name);
                        self::check(@chmod($source, 0644) && @rename($source, $target), 'جایگزینی یکی از فایل‌ها ناموفق بود.');
                        self::check(hash_file('sha256', $target) === $prepared[$name]['new'], 'بررسی فایل نصب‌شده ناموفق بود.');
                        if (function_exists('opcache_invalidate')) @opcache_invalidate($target, true);
                    }
                    $result = ['serial' => $manifest['serial'], 'version' => $manifest['version'], 'files' => count($prepared),
                        'backup' => basename($work), 'database' => $db, 'installed_at' => gmdate('c')];
                    self::replaceJson($record, $result);
                } catch (Throwable $e) {
                    self::rollback($root, $work, $prepared);
                    @unlink($journal);
                    throw new RuntimeException('نصب انجام نشد و فایل‌های قبلی بازگردانده شدند. ' . $e->getMessage(), 0, $e);
                }
                @unlink($journal);
                return $result;
            } finally {
                foreach (glob($work . '/new-*') ?: [] as $temp) @unlink($temp);
                if (is_file($work . '/package.zip')) @unlink($work . '/package.zip');
                if (!is_file($work . '/backup.json')) {
                    foreach (glob($work . '/*') ?: [] as $temp) if (is_file($temp)) @unlink($temp);
                    @rmdir($work);
                }
            }
        } finally { fclose($lock); }
    }

    public static function latest(): array
    {
        return self::readJson(self::path(dirname(self::documentRoot()) . '/.divan-deploy', 'host-release.json'));
    }
}
