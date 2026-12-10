<?php
/** Divan Emtiaz — admin panel entry point. */

declare(strict_types=1);

require dirname(__DIR__) . '/app/bootstrap.php';
if (!App::installed()) { header('Location: ../install/'); exit; }
require_once App::$root . '/app/admin/core.php';
require_once App::$root . '/app/admin/pages_sales.php';
require_once App::$root . '/app/admin/pages_config.php';
require_once App::$root . '/app/admin/iran_ads.php';
require_once App::$root . '/app/admin/push_page.php';

Db::pdo();
Migrations::run();
Admin::start();
if (Admin::$me === null) Admin::login();

// Housekeeping without a cron job: at most once an hour, on an admin visit.
if ((int)Settings::get('last_daily_at', 0) < Clock::now() - 3600) {
    Settings::set('last_daily_at', Clock::now());
    try { Backup::daily(); } catch (Throwable $e) { error_log('[divan] daily ' . $e->getMessage()); }
}

$page = (string)($_GET['p'] ?? 'dashboard');
if ($page === 'logout') {
    if ($_SERVER['REQUEST_METHOD'] !== 'POST') { header('Location: index.php'); exit; }
    Admin::checkPost(true);
    Audit::log('admin', (int)Admin::$me['id'], 'admin_logout', 'admin', Admin::$me['id']);
    Admin::logout();
    header('Location: index.php');
    exit;
}

$pages = [
    'dashboard' => [SalesPages::class, 'dashboard'],
    'users' => [SalesPages::class, 'users'],
    'user' => [SalesPages::class, 'user'],
    'subscriptions' => [SalesPages::class, 'subscriptions'],
    'transactions' => [SalesPages::class, 'transactions'],
    'transaction' => [SalesPages::class, 'transaction'],
    'support' => [SalesPages::class, 'support'],
    'ticket' => [SalesPages::class, 'ticket'],
    'gifts' => [SalesPages::class, 'gifts'],
    'promos' => [SalesPages::class, 'promos'],
    'reports' => [SalesPages::class, 'reports'],
    'plans' => [ConfigPages::class, 'plans'],
    'campaigns' => [ConfigPages::class, 'campaigns'],
    'features' => [ConfigPages::class, 'features'],
    'ads' => [ConfigPages::class, 'ads'],
    'ad' => [ConfigPages::class, 'ad'],
    'placements' => [ConfigPages::class, 'placements'],
    'media' => [ConfigPages::class, 'media'],
    'adnetwork' => [ConfigPages::class, 'adnetwork'],
    'iranads' => [IranAdsPage::class, 'show'],
    'notices' => [ConfigPages::class, 'notices'],
    'push' => [PushPage::class, 'show'],
    'appupdates' => [AppUpdates::class, 'panel'],
    'hostupdate' => static function (): void {
        require_once App::$root . '/app/admin/host_update_page.php';
        HostUpdatePage::show();
    },
    'site' => [ConfigPages::class, 'site'],
    'stores' => [ConfigPages::class, 'stores'],
    'bridge' => [ConfigPages::class, 'bridge'],
    'paymethods' => [ConfigPages::class, 'paymethods'],
    'backups' => [ConfigPages::class, 'backups'],
    'audit' => [ConfigPages::class, 'audit'],
    'admins' => [ConfigPages::class, 'admins'],
    'account' => [ConfigPages::class, 'account'],
];
if (!isset($pages[$page])) $page = 'dashboard';
Admin::require($page);
Admin::checkPost($page === 'account');
try {
    call_user_func($pages[$page]);
} catch (ApiError $e) {
    if ($_SERVER['REQUEST_METHOD'] === 'POST' && $e->status !== 404) {
        if ($page === 'ad' && !isset($_POST['action'])) {
            ConfigPages::keepAdDraft((int)($_GET['id'] ?? 0), $_POST);
        }
        Admin::flash($e->getMessage(), 'bad');
        header('Location: index.php?' . http_build_query($_GET));
    } else {
        http_response_code($e->status);
        Admin::layout('خطا در باز کردن صفحه', function () use ($e) {
            echo '<div role="alert" class="alert bad">' . e($e->getMessage()) . '</div>';
        }, $page, ['<a href="index.php?p=dashboard" class="btn ghost">داشبورد</a>']);
    }
}
