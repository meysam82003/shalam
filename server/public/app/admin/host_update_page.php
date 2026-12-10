<?php
declare(strict_types=1);

if (!defined('DIVAN')) { http_response_code(403); exit; }
require_once dirname(__DIR__) . '/host_update.php';

final class HostUpdatePage
{
    public static function show(?string $bootstrapHash = null, ?string $bootstrapFile = null): void
    {
        if (!Admin::owner() || Admin::$native) {
            http_response_code(403);
            exit('این بخش فقط برای مدیر اصلی در پنل وب در دسترس است.');
        }
        if (empty($_SERVER['HTTPS']) || strtolower((string)$_SERVER['HTTPS']) === 'off') {
            http_response_code(403);
            exit('این بخش را از نشانی HTTPS پنل باز کنید.');
        }
        $bootstrap = $bootstrapHash !== null;
        $mode = $bootstrap ? 'فعال‌سازی به‌روزرسانی پنل' : 'به‌روزرسانی سایت و وب‌اپ';
        $latest = [];
        $error = '';
        if ($_SERVER['REQUEST_METHOD'] === 'POST') {
            $csrf = $_POST['csrf'] ?? null;
            if (!is_string($csrf) || empty($_SESSION['csrf']) || !hash_equals($_SESSION['csrf'], $csrf)) {
                http_response_code(403);
                exit('نشست منقضی شده است. صفحه را دوباره باز کنید.');
            }
            if (function_exists('ignore_user_abort')) @ignore_user_abort(true);
            if (function_exists('set_time_limit')) @set_time_limit(90);
            try {
                $latest = HostUpdate::install(HostUpdate::upload(), $bootstrapHash);
                try {
                    Admin::audit('host_update', 'deployment', $latest['serial'], $mode, null, $latest);
                } catch (Throwable $e) { error_log('[divan host update audit] ' . $e->getMessage()); }
                Admin::flash('نسخهٔ ' . $latest['version'] . ' نصب شد و پشتیبان فایل‌ها و دیتابیس ثبت شدند.');
                if ($bootstrapFile !== null && !@unlink($bootstrapFile)) {
                    Admin::flash('به‌روزرسانی فعال شد. فایل نصاب موقت را از File Manager بردارید.', 'warn');
                }
                Admin::redirect('p=hostupdate');
            } catch (RuntimeException $e) {
                $error = $e->getMessage();
            } catch (Throwable $e) {
                error_log('[divan host update] ' . $e->getMessage());
                $error = 'به‌روزرسانی کامل نشد. پیام خطا در گزارش PHP هاست ثبت شد.';
            }
        }
        if (!$bootstrap) {
            try { $latest = HostUpdate::latest(); }
            catch (RuntimeException $e) { if ($error === '') $error = $e->getMessage(); }
        }
        Admin::layout($mode, static function () use ($bootstrap, $latest, $error) {
            if ($error !== '') echo '<div class="alert bad" role="alert">' . e($error) . '</div>';
            ?>
            <section class="ad-hero">
              <div><h2><?= $bootstrap ? 'نصب یک‌باره' : 'به‌روزرسانی سایت، پنل و وب‌اپ' ?></h2>
                <p>پیش از جایگزینی فایل‌ها، از دیتابیس و فایل‌های قبلی نسخهٔ پشتیبان گرفته می‌شود.</p></div>
              <?php if (!empty($latest['version'])): ?>
                <b class="badge ok">نسخهٔ نصب‌شده <?= e((string)$latest['version']) ?></b>
              <?php endif; ?>
            </section>
            <form method="post" enctype="multipart/form-data" class="card">
              <?= Admin::csrfField() ?>
              <h2>بستهٔ رسمی به‌روزرسانی</h2>
              <p class="hint">فایل ZIP نسخه را از بخش انتشار GitHub دریافت کنید. پنل امضای بسته و سازگاری آن با نسخهٔ فعلی را بررسی می‌کند.</p>
              <label for="deploy-package">انتخاب ZIP</label>
              <input id="deploy-package" type="file" name="package" accept=".zip,application/zip" required>
              <?php if (!class_exists('ZipArchive') && !$bootstrap): ?>
                <p class="alert warn">برای بارگذاری در این صفحه، افزونهٔ ZipArchive در PHP هاست لازم است.</p>
              <?php endif; ?>
              <p><button class="btn gold" <?= !class_exists('ZipArchive') && !$bootstrap ? 'disabled' : '' ?>>پشتیبان‌گیری و نصب</button></p>
            </form>
            <?php if (!empty($latest['backup'])): ?>
              <section class="card"><h2>آخرین نصب موفق</h2>
                <p><?= e((string)$latest['files']) ?> فایل به‌روزرسانی شد.</p>
                <p>پشتیبان فایل‌ها <bdi dir="ltr"><?= e((string)$latest['backup']) ?></bdi></p>
                <p>پشتیبان دیتابیس <bdi dir="ltr"><?= e((string)$latest['database']) ?></bdi></p>
              </section>
            <?php endif;
        }, 'hostupdate');
    }
}
