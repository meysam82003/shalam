<?php
declare(strict_types=1);

// Place temporarily inside public_html/divan/admin beside index.php.
require dirname(__DIR__) . '/app/bootstrap.php';
require_once App::$root . '/app/admin/core.php';
if (!App::installed()) { http_response_code(404); exit; }
Admin::start();
if (Admin::$me === null) {
    header('Location: index.php');
    exit;
}
if (!Admin::owner()) { http_response_code(403); exit('دسترسی مدیر اصلی لازم است.'); }

// The installer and the initial ZIP are released as a matched pair.
@HOST_UPDATE_ENGINE@

@HOST_UPDATE_PAGE@

HostUpdatePage::show('@INITIAL_BUNDLE_SHA256@', __FILE__);
