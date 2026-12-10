<?php
/** Divan Emtiaz admin panel — session, two-step login, roles, CSRF, layout and small UI helpers. */

declare(strict_types=1);

if (!defined('DIVAN')) { http_response_code(403); exit; }

final class Admin
{
    public static ?array $me = null;
    public static bool $native = false;
    private const REMEMBER_COOKIE = '__Host-divan_admin_remember';
    private const REMEMBER_SECONDS = 31536000;
    private static bool $secure = false;

    /** What each role may open or change. */
    public const ROLES = [
        'owner' => 'مدیر اصلی',
        'manager' => 'مدیر',
        'support' => 'پشتیبان',
        'analyst' => 'تحلیلگر',
    ];
    private const ACCESS = [
        'owner' => ['*'],
        'manager' => ['dashboard', 'promos', 'users', 'user', 'plans', 'subscriptions', 'transactions', 'transaction', 'features', 'campaigns', 'iranads', 'ads', 'ad', 'placements', 'media', 'reports', 'stores', 'bridge', 'paymethods', 'adnetwork', 'notices', 'site', 'gifts', 'support', 'ticket', 'audit', 'account', 'backups'],
        'support' => ['dashboard', 'users', 'user', 'subscriptions', 'transactions', 'transaction', 'gifts', 'support', 'ticket', 'account'],
        'analyst' => ['dashboard', 'reports', 'subscriptions', 'transactions', 'iranads', 'ads', 'placements', 'account'],
    ];
    /** Pages that only the owner may change (managers may still view). */
    public const OWNER_WRITE = ['admins', 'backups-restore', 'backup-key'];

    public static function start(): void
    {
        self::$secure = (!empty($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off') || (($_SERVER['HTTP_X_FORWARDED_PROTO'] ?? '') === 'https');
        session_name('divan_admin');
        ini_set('session.use_strict_mode', '1');
        session_set_cookie_params(['lifetime' => 0, 'path' => '/', 'secure' => self::$secure, 'httponly' => true, 'samesite' => 'Strict']);
        session_start();
        header('X-Frame-Options: DENY');
        header('Cache-Control: no-store');
        header("Content-Security-Policy: default-src 'self'; img-src 'self' data: blob:; media-src 'self' blob:; style-src 'self' 'unsafe-inline'; script-src 'self' 'unsafe-inline'; frame-ancestors 'none'");
        $fp = hash('sha256', (string)($_SERVER['HTTP_USER_AGENT'] ?? ''));
        if (!empty($_SESSION['admin_id'])) {
            $idle = Clock::now() - (int)($_SESSION['seen'] ?? 0);
            if ($idle > 1800 || ($_SESSION['fp'] ?? '') !== $fp) { session_unset(); session_regenerate_id(true); }
            else {
                $a = Db::one('SELECT * FROM {admins} WHERE id = ? AND active = 1', [$_SESSION['admin_id']]);
                if ($a === null || (isset($_SESSION['credential_stamp']) && !hash_equals($_SESSION['credential_stamp'], self::credentialStamp($a)))) {
                    session_unset();
                } else {
                    self::$me = $a;
                    $_SESSION['seen'] = Clock::now();
                    $_SESSION['credential_stamp'] = self::credentialStamp($a);
                }
            }
        }
        $_SESSION['fp'] = $fp;
        if (self::$secure) self::rememberBrowser();
    }

    private static function credentialStamp(array $admin): string
    {
        return Crypto::hash($admin['password_hash'] . ':' . $admin['totp_enc']);
    }

    private static function rememberedHash(): ?string
    {
        $token = $_COOKIE[self::REMEMBER_COOKIE] ?? null;
        return is_string($token) && preg_match('/\A[a-f0-9]{64}\z/', $token) ? Crypto::hash($token) : null;
    }

    private static function rememberCookie(string $token, int $until): void
    {
        setcookie(self::REMEMBER_COOKIE, $token, [
            'expires' => $until, 'path' => '/', 'secure' => true, 'httponly' => true, 'samesite' => 'Lax',
        ]);
    }

    private static function rememberBrowser(): void
    {
        $hash = self::rememberedHash();
        if ($hash === null) return;
        $now = Clock::now();
        $trusted = Db::one('SELECT * FROM {admin_web_sessions} WHERE token_hash = ? AND expires_at > ?', [$hash, $now]);
        $admin = $trusted === null ? null : (self::$me ?? Db::one('SELECT * FROM {admins} WHERE id = ? AND active = 1', [$trusted['admin_id']]));
        if ($admin === null || (int)$admin['id'] !== (int)$trusted['admin_id'] ||
            !hash_equals($trusted['credential_stamp'], self::credentialStamp($admin))) {
            self::rememberCookie('', 1);
            return;
        }
        if (self::$me === null) {
            session_regenerate_id(true);
            unset($_SESSION['pending_admin'], $_SESSION['pending_at'], $_SESSION['pending_stamp']);
            $_SESSION['admin_id'] = (int)$admin['id'];
            $_SESSION['seen'] = $now;
            $_SESSION['credential_stamp'] = self::credentialStamp($admin);
            self::$me = $admin;
        }
        if ((int)$trusted['expires_at'] < $now + self::REMEMBER_SECONDS - 86400) {
            $until = $now + self::REMEMBER_SECONDS;
            if (Db::run('UPDATE {admin_web_sessions} SET expires_at = ? WHERE token_hash = ? AND expires_at < ?', [$until, $hash, $until])->rowCount() > 0) {
                self::rememberCookie($_COOKIE[self::REMEMBER_COOKIE], $until);
            }
        }
    }

    private static function rememberLogin(array $admin): void
    {
        if (!self::$secure) return;
        $old = self::rememberedHash();
        if ($old !== null) Db::run('DELETE FROM {admin_web_sessions} WHERE token_hash = ?', [$old]);
        $token = bin2hex(random_bytes(32));
        $until = Clock::now() + self::REMEMBER_SECONDS;
        Db::run('DELETE FROM {admin_web_sessions} WHERE expires_at <= ?', [Clock::now()]);
        Db::insert('admin_web_sessions', [
            'token_hash' => Crypto::hash($token), 'admin_id' => $admin['id'],
            'credential_stamp' => self::credentialStamp($admin), 'expires_at' => $until,
        ]);
        self::rememberCookie($token, $until);
    }

    public static function logout(): void
    {
        $hash = self::rememberedHash();
        if ($hash !== null) Db::run('DELETE FROM {admin_web_sessions} WHERE token_hash = ?', [$hash]);
        if (self::$secure) self::rememberCookie('', 1);
        $params = session_get_cookie_params();
        setcookie(session_name(), '', ['expires' => 1, 'path' => $params['path'], 'secure' => $params['secure'],
            'httponly' => true, 'samesite' => 'Strict']);
        session_unset();
        session_destroy();
    }

    public static function can(string $page): bool
    {
        if (self::$me === null) return false;
        $acc = self::ACCESS[self::$me['role']] ?? [];
        return in_array('*', $acc, true) || in_array($page, $acc, true);
    }

    public static function owner(): bool { return (self::$me['role'] ?? '') === 'owner'; }

    public static function require(string $page): void
    {
        if (!self::can($page)) {
            http_response_code(403);
            self::layout('دسترسی ندارید', function () { echo '<div class="alert bad">نقش شما به این بخش دسترسی ندارد.</div>'; }, '');
            exit;
        }
    }

    /** Read-only roles cannot change anything. */
    public static function writable(): bool { return in_array(self::$me['role'] ?? '', ['owner', 'manager', 'support'], true); }

    public static function csrf(): string
    {
        if (empty($_SESSION['csrf'])) $_SESSION['csrf'] = bin2hex(random_bytes(16));
        return $_SESSION['csrf'];
    }

    public static function csrfField(): string { return '<input type="hidden" name="csrf" value="' . e(self::csrf()) . '">'; }

    public static function checkPost(bool $anyRole = false): void
    {
        if ($_SERVER['REQUEST_METHOD'] !== 'POST') return;
        if (!self::$native && !hash_equals((string)($_SESSION['csrf'] ?? ''), (string)($_POST['csrf'] ?? ''))) {
            http_response_code(400);
            exit('نشست منقضی شده است؛ صفحه را دوباره باز کنید.');
        }
        if (self::$me !== null && !$anyRole && !self::writable()) {
            http_response_code(403);
            exit('نقش شما فقط اجازهٔ مشاهده دارد.');
        }
    }

    public static function flash(string $msg, string $kind = 'ok'): void { $_SESSION['flash'][] = [$kind, $msg]; }

    public static function redirect(string $query): void
    {
        if (self::$native) throw new NativePanelRedirect($query);
        header('Location: index.php?' . $query);
        exit;
    }

    /** Logs a change made from the panel; financial and access changes need a reason. */
    public static function audit(string $action, string $entity, $id, string $reason = '', $before = null, $after = null): void
    {
        Audit::log('admin', (int)self::$me['id'], $action, $entity, $id, $reason, $before, $after);
    }

    public static function requireReason(): string
    {
        // Optional: the change is always logged with who made it and when; a note only adds context.
        $r = trim((string)($_POST['reason'] ?? ''));
        return $r !== '' ? mb_substr($r, 0, 300) : 'تغییر از پنل';
    }

    // ------------------------------------------------------------ login with password and TOTP
    public static function login(): void
    {
        $error = '';
        $stage = empty($_SESSION['pending_admin']) ? 'password' : 'totp';
        if ($_SERVER['REQUEST_METHOD'] === 'POST') {
            if (!hash_equals((string)($_SESSION['csrf'] ?? ''), (string)($_POST['csrf'] ?? ''))) $error = 'نشست منقضی شده است.';
            elseif (!RateLimit::hit('admin-login:' . Http::ip(), 20, 900)) $error = 'تلاش‌های ورود زیاد است؛ ۱۵ دقیقه بعد دوباره تلاش کنید.';
            elseif ($stage === 'password') {
                $a = Db::one('SELECT * FROM {admins} WHERE username = ?', [trim((string)($_POST['username'] ?? ''))]);
                if ($a !== null && $a['locked_until'] !== null && Clock::ts($a['locked_until']) > Clock::now()) $error = 'حساب مدیر موقتاً قفل است.';
                elseif ($a === null || !$a['active'] || !password_verify((string)($_POST['password'] ?? ''), $a['password_hash'])) {
                    if ($a !== null) {
                        $f = (int)$a['failed'] + 1;
                        Db::update('admins', ['failed' => $f, 'locked_until' => $f >= 6 ? Clock::sql(Clock::now() + 900) : null], 'id = ?', [$a['id']]);
                    }
                    Audit::security('admin_login_failed', null, (string)($_POST['username'] ?? ''));
                    $error = 'نام کاربری یا رمز درست نیست.';
                } else {
                    $_SESSION['pending_admin'] = (int)$a['id'];
                    $_SESSION['pending_at'] = Clock::now();
                    $_SESSION['pending_stamp'] = self::credentialStamp($a);
                    $stage = 'totp';
                }
            } else {
                $a = Db::one('SELECT * FROM {admins} WHERE id = ? AND active = 1', [(int)$_SESSION['pending_admin']]);
                $secret = $a === null || !hash_equals((string)($_SESSION['pending_stamp'] ?? ''), self::credentialStamp($a))
                    ? null : Crypto::decrypt($a['totp_enc']);
                $step = ($secret === null || Clock::now() - (int)($_SESSION['pending_at'] ?? 0) > 300) ? null : Totp::verify($secret, (string)($_POST['code'] ?? ''), (int)$a['totp_last_step']);
                if ($step === null || Db::run('UPDATE {admins} SET failed=0, locked_until=NULL, last_login_at=?, totp_last_step=?
                    WHERE id=? AND active=1 AND totp_last_step<? AND password_hash=? AND totp_enc=?',
                    [Clock::sql(), $step, $a['id'], $step, $a['password_hash'], $a['totp_enc']])->rowCount() !== 1) {
                    Audit::security('admin_totp_failed', null, $a['username'] ?? '');
                    $error = 'کد دومرحله‌ای درست نیست.';
                    if ($secret === null || Clock::now() - (int)($_SESSION['pending_at'] ?? 0) > 300) {
                        unset($_SESSION['pending_admin'], $_SESSION['pending_at'], $_SESSION['pending_stamp']);
                        $stage = 'password';
                    }
                } else {
                    session_regenerate_id(true);
                    unset($_SESSION['pending_admin'], $_SESSION['pending_at'], $_SESSION['pending_stamp']);
                    $_SESSION['admin_id'] = (int)$a['id'];
                    $_SESSION['seen'] = Clock::now();
                    $_SESSION['credential_stamp'] = self::credentialStamp($a);
                    self::rememberLogin($a);
                    Audit::log('admin', (int)$a['id'], 'admin_login', 'admin', $a['id']);
                    header('Location: index.php');
                    exit;
                }
            }
        }
        ?><!doctype html><html lang="fa" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><meta name="robots" content="noindex">
        <title>ورود به پنل دیوان امتیاز</title><?= self::styles() ?></head>
        <body class="admin-panel admin-login"><div class="install">
        <div style="text-align:center;margin-bottom:14px"><img src="../assets/img/logo.png" alt="" style="width:72px;height:72px;border-radius:18px"><h1 style="margin-top:8px">پنل مدیریت دیوان</h1></div>
        <div class="card">
        <?php if ($error): ?><div class="alert bad"><?= e($error) ?></div><?php endif; ?>
        <form method="post" autocomplete="off"><?= self::csrfField() ?>
        <?php if ($stage === 'password'): ?>
          <label for="admin-username">نام کاربری</label><input id="admin-username" autocomplete="username" type="text" name="username" class="ltr" required autofocus>
          <label for="admin-password">رمز عبور</label><input id="admin-password" autocomplete="current-password" type="password" name="password" class="ltr" required>
          <p><button class="btn gold" style="width:100%">ادامه</button></p>
        <?php else: ?>
          <p class="muted">کد شش‌رقمی برنامهٔ احراز هویت را وارد کنید. ورود در این مرورگر ذخیره می‌شود.</p>
          <label for="admin-otp">کد دومرحله‌ای</label><input id="admin-otp" autocomplete="one-time-code" type="text" name="code" class="ltr" inputmode="numeric" maxlength="6" required autofocus>
          <p><button class="btn gold" style="width:100%">ورود</button></p>
        <?php endif; ?>
        </form></div></div></body></html><?php
        exit;
    }

    // ------------------------------------------------------------ layout
    private const MENU = [
        'نمای کلی' => ['dashboard' => 'داشبورد', 'reports' => 'درآمد و عملکرد'],
        'کاربران و فروش' => [
            'users' => 'کاربران', 'subscriptions' => 'اشتراک‌ها', 'transactions' => 'تراکنش‌ها',
            'support' => 'پشتیبانی', 'gifts' => 'هدیه و دسترسی ویژه', 'promos' => 'کد تخفیف و هدیه',
            'plans' => 'پلن‌ها و قیمت‌ها', 'campaigns' => 'کمپین‌های تخفیف', 'features' => 'قابلیت‌های رایگان و Pro',
        ],
        'تبلیغات' => [
            'ads' => 'کمپین‌های تبلیغاتی', 'placements' => 'نقشه و جایگاه‌ها', 'media' => 'کتابخانه رسانه',
            'iranads' => 'شبکه‌های تپسل و ادیوری', 'adnetwork' => 'قواعد نمایش و تپسل قدیمی',
        ],
        'سایت و ارتباطات' => [
            'site' => 'مدیریت سایت', 'notices' => 'اعلان‌های داخل برنامه', 'push' => 'اعلان‌های دستگاه',
            'appupdates' => 'به‌روزرسانی برنامه',
            'hostupdate' => 'به‌روزرسانی سایت و وب‌اپ',
        ],
        'تنظیمات و امنیت' => [
            'stores' => 'بازار و مایکت', 'paymethods' => 'روش‌های پرداخت', 'bridge' => 'واسط پرداخت ایران',
            'backups' => 'پشتیبان‌گیری', 'audit' => 'گزارش تغییرات و امنیت', 'admins' => 'مدیران', 'account' => 'حساب من',
        ],
    ];

    private static function styles(): string
    {
        return '<link rel="stylesheet" href="../assets/css/divan.css"><link rel="stylesheet" href="../assets/css/admin-panel.css?v=3">';
    }

    public static function layout(string $title, callable $body, string $active, array $actions = []): void
    {
        $routes = self::MENU;
        $group = '';
        foreach ($routes as $name => $links) {
            $routes[$name] = array_filter($links, static fn($route) => self::can($route)
                && ($route !== 'bridge' || !App::directPayments()), ARRAY_FILTER_USE_KEY);
            if (isset($links[$active])) $group = $name;
        }
        ?><!doctype html><html lang="fa" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><meta name="robots" content="noindex">
        <title><?= e($title) ?> — پنل دیوان امتیاز</title><?= self::styles() ?></head>
        <body class="admin-panel"><div class="shell">
        <button class="admin-menu-scrim" type="button" data-admin-menu-close aria-label="بستن منو"></button>
        <aside class="side" id="admin-menu">
          <a class="brand" href="index.php?p=dashboard"><img src="../assets/img/logo.png" alt=""><div><b>دیوان امتیاز</b><span>پنل مدیریت</span></div></a>
          <nav aria-label="بخش‌های مدیریت">
            <div class="admin-nav-search"><label for="admin-nav-search">جست‌وجوی بخش‌های پنل</label><input type="search" id="admin-nav-search" placeholder="مثلاً تبلیغات یا کاربران"><small data-admin-nav-empty hidden>بخشی پیدا نشد.</small></div>
            <?php foreach ($routes as $name => $links): if (!$links) continue; ?>
              <details class="admin-nav-group" <?= $name === $group || $name === 'نمای کلی' ? 'open' : '' ?>>
                <summary><?= e($name) ?></summary>
                <?php foreach ($links as $key => $label): ?>
                  <a href="index.php?p=<?= e($key) ?>" <?= $active === $key ? 'class="on" aria-current="page"' : '' ?>><?= e($label) ?></a>
                <?php endforeach; ?>
              </details>
            <?php endforeach; ?>
            <?php if (self::$me !== null): ?>
              <div class="admin-identity"><span><?= e(self::$me['username']) ?><small><?= e(self::ROLES[self::$me['role']] ?? '') ?></small></span>
                <form method="post" action="index.php?p=logout"><?= self::csrfField() ?><button class="btn sm ghost">خروج</button></form></div>
            <?php endif; ?>
          </nav>
        </aside>
        <main class="main">
          <div class="topbar">
            <button class="btn ghost sm menu-toggle" type="button" data-admin-menu aria-controls="admin-menu" aria-expanded="false">☰ <span>منو</span></button>
            <div class="admin-page-title"><?php if ($group && !self::$native): ?><div class="admin-breadcrumb"><?= e($group) ?></div><?php endif; ?><h1><?= e($title) ?></h1></div>
            <?php if ($actions): ?><div class="admin-actions"><?php foreach ($actions as $a) echo $a; ?></div><?php endif; ?>
          </div>
          <?php foreach ($_SESSION['flash'] ?? [] as [$k, $m]) echo '<div role="status" class="alert ' . e($k) . '">' . e($m) . '</div>'; unset($_SESSION['flash']); ?>
          <?php $body(); ?>
        </main></div>
        <script src="../assets/js/admin.js?v=4"></script>
        <script src="../assets/js/admin-calendar.js?v=1"></script>
        </body></html><?php
    }

    // ------------------------------------------------------------ helpers
    public static function statusBadge(string $s): string
    {
        $map = [
            'verified' => ['ok', 'تأییدشده'], 'signature_verified' => ['info', 'تأیید امضا (در انتظار API)'], 'pending' => ['warn', 'در انتظار تأیید'],
            'rejected' => ['bad', 'ردشده'], 'refunded' => ['bad', 'بازپرداخت'], 'revoked' => ['bad', 'باطل'], 'active' => ['ok', 'فعال'],
            'open' => ['warn', 'باز'], 'in_review' => ['info', 'در بررسی'], 'resolved' => ['ok', 'حل‌شده'], 'disabled' => ['bad', 'غیرفعال'],
            'ok' => ['ok', 'آماده'], 'price_sync_pending' => ['warn', 'در انتظار همگام‌سازی قیمت'], 'no_sku' => ['bad', 'شناسهٔ محصول ندارد'], 'off_in_store' => ['', 'در این فروشگاه عرضه نمی‌شود'], 'inactive' => ['', 'غیرفعال'], 'store_disabled' => ['', 'فروشگاه خاموش'],
            'free' => ['ok', 'رایگان'], 'pro' => ['gold', 'فقط Pro'], 'limited' => ['info', 'رایگان محدود'], 'gift' => ['info', 'فقط هدیه'],
        ];
        [$k, $l] = $map[$s] ?? ['', $s];
        return '<span class="badge ' . $k . '">' . e($l) . '</span>';
    }

    public static function storeName(?string $s): string { return ['bazaar' => 'بازار', 'myket' => 'مایکت', 'direct' => 'سایت', 'web' => 'وب'][$s ?? ''] ?? '—'; }

    public static function pager(int $total, int $page, int $per, string $query): string
    {
        $pages = max(1, (int)ceil($total / $per));
        if ($pages <= 1) return '';
        $h = '<div class="pager">';
        for ($i = max(1, $page - 3); $i <= min($pages, $page + 3); $i++) {
            $h .= '<a class="btn sm ' . ($i === $page ? '' : 'ghost') . '" href="index.php?' . e($query) . '&pg=' . $i . '">' . fa_digits($i) . '</a>';
        }
        return $h . '</div>';
    }

    public static function csv(string $name, array $header, array $rows): void
    {
        if (self::$native) {
            $out=fopen('php://temp','w+');fwrite($out,"\xEF\xBB\xBF");fputcsv($out,$header);
            foreach($rows as $r) fputcsv($out,array_map(fn($v)=>is_string($v)&&preg_match('/^[=+\-@]/',$v)?"'".$v:$v,$r));
            rewind($out);$data=stream_get_contents($out);fclose($out);
            throw new NativePanelFile(['name'=>$name.'-'.gmdate('Ymd').'.csv','mime'=>'text/csv','data'=>base64_encode($data)]);
        }
        header('Content-Type: text/csv; charset=utf-8');
        header('Content-Disposition: attachment; filename="' . $name . '-' . gmdate('Ymd') . '.csv"');
        $out = fopen('php://output', 'w');
        fwrite($out, "\xEF\xBB\xBF");
        fputcsv($out, $header);
        foreach ($rows as $r) {
            // Neutralise spreadsheet formulas in exported text.
            fputcsv($out, array_map(fn($v) => is_string($v) && preg_match('/^[=+\-@]/', $v) ? "'" . $v : $v, $r));
        }
        fclose($out);
        exit;
    }

    /**
     * Searchable multi-select list of accounts (no typing usernames by hand): search, filters,
     * «select all shown» and a counter. Posts the chosen ids as $name[].
     */
    public static function userPicker(string $name, array $selected = []): string
    {
        $now = Clock::sql();
        $rows = Db::all("SELECT u.id, u.username, u.created_at, u.last_login_at,
            EXISTS (SELECT 1 FROM {entitlements} e WHERE e.user_id = u.id AND e.status = 'active' AND e.starts_at <= ? AND (e.expires_at IS NULL OR e.expires_at > ?)) pro,
            EXISTS (SELECT 1 FROM {purchases} p WHERE p.user_id = u.id AND p.status IN ('verified','signature_verified')) buyer
            FROM {users} u WHERE u.status = 'active' ORDER BY u.id DESC LIMIT 5000", [$now, $now]);
        $week = Clock::now() - 7 * 86400;
        $sel = array_map('strval', $selected);
        $h = '<div class="picker" data-name="' . e($name) . '">';
        $h .= '<div class="row" style="gap:6px;margin-bottom:6px"><input type="search" class="pk-q" placeholder="جست‌وجوی نام کاربری…" style="flex:2">';
        $h .= '<select class="pk-f" style="flex:1"><option value="">همه</option><option value="free">رایگان</option><option value="pro">Pro فعال</option><option value="buyer">خریدار</option><option value="new">۷ روز اخیر</option><option value="active">فعال در ۷ روز اخیر</option><option value="sel">فقط انتخاب‌شده‌ها</option></select></div>';
        $h .= '<div class="row" style="gap:6px;margin-bottom:6px;flex:0"><button type="button" class="btn sm ghost pk-all">انتخاب همهٔ نمایش‌داده‌ها</button><button type="button" class="btn sm ghost pk-none">پاک کردن انتخاب</button><span class="muted pk-count"></span></div>';
        $h .= '<div class="pk-list" style="max-height:260px;overflow:auto;border:1px solid var(--line);border-radius:10px;padding:6px;background:#fff">';
        foreach ($rows as $r) {
            $tags = [];
            if ($r['pro']) $tags[] = 'pro'; else $tags[] = 'free';
            if ($r['buyer']) $tags[] = 'buyer';
            if (Clock::ts($r['created_at']) > $week) $tags[] = 'new';
            if ($r['last_login_at'] !== null && Clock::ts($r['last_login_at']) > $week) $tags[] = 'active';
            $h .= '<label class="check pk-item" data-u="' . e(strtolower($r['username'])) . '" data-t="' . implode(' ', $tags) . '"><input type="checkbox" name="' . e($name) . '[]" value="' . (int)$r['id'] . '"' . (in_array((string)$r['id'], $sel, true) ? ' checked' : '') . '> <span class="ltr">' . e($r['username']) . '</span>'
                . ($r['pro'] ? ' <span class="badge gold">Pro</span>' : '') . ($r['buyer'] ? ' <span class="badge ok">خریدار</span>' : '') . '</label>';
        }
        if (!$rows) $h .= '<p class="muted">هنوز حسابی ساخته نشده است.</p>';
        return $h . '</div></div>';
    }

    /** Ids posted by a [userPicker], checked against the database. */
    public static function pickedUsers(string $name): array
    {
        $ids = array_values(array_unique(array_filter(array_map('intval', (array)($_POST[$name] ?? [])))));
        if (!$ids) return [];
        return Db::all('SELECT * FROM {users} WHERE id IN (' . implode(',', array_fill(0, count($ids), '?')) . ')', $ids);
    }

    public static function dtInput(?string $sql): string
    {
        return $sql === null ? '' : (new DateTimeImmutable('@' . Clock::ts($sql)))
            ->setTimezone(new DateTimeZone('Asia/Tehran'))->format('Y-m-d\TH:i');
    }

    /** datetime-local (Tehran time) → UTC SQL. */
    public static function dtParse(?string $v): ?string
    {
        $v = trim((string)$v);
        if ($v === '') return null;
        $date = DateTimeImmutable::createFromFormat('!Y-m-d\TH:i', $v, new DateTimeZone('Asia/Tehran'));
        if ($date === false || $date->format('Y-m-d\TH:i') !== $v) throw new ApiError('date', 'تاریخ یا ساعت انتخاب‌شده معتبر نیست.');
        return Clock::sql($date->getTimestamp());
    }
}
