<?php
declare(strict_types=1);
if (!defined('DIVAN')) { http_response_code(403); exit; }
require_once __DIR__ . '/ad_panel.php';

final class IranAdsPage
{
    private const NETWORKS = ['tapsell' => 'تپسل', 'adivery' => 'ادیوری', 'none' => 'بدون جایگزین'];
    private const TYPES = ['banner' => 'بنر', 'interstitial' => 'تمام‌صفحه', 'rewarded' => 'ویدئوی جایزه‌دار شبکه'];
    private const PAGES = [
        'home' => 'خانه', 'shop' => 'Pro و فروشگاه', 'history' => 'تاریخچه', 'settings' => 'تنظیمات',
        'hub' => 'ورودی بازی‌ها', 'leagues' => 'لیگ‌ها', 'ranking' => 'رتبه‌بندی', 'about' => 'درباره',
    ];
    private const NETWORK_PLACES = [
        'home_inline' => 'میان بخش‌های خانه', 'home_bottom' => 'پایین خانه',
        'shop_bottom' => 'پایین صفحهٔ Pro', 'sticky_bottom' => 'بنر ثابت پایین',
    ];

    public static function show(): void
    {
        $fields = array_column(AdminMobile::adsFields(), null, 'key');
        if (($_SERVER['REQUEST_METHOD'] ?? 'GET') === 'POST') {
            if (!in_array(Admin::$me['role'], ['owner', 'manager'], true)) throw new ApiError('role', 'فقط مدیر مجاز است.', 403);
            $input = [];
            foreach ($fields as $key => $field) {
                $name = str_replace('.', '__', $key);
                $value = $_POST[$name] ?? '';
                if ($field['type'] === 'bool') $value = isset($_POST[$name]);
                elseif ($field['type'] === 'list') {
                    $parts = is_array($value) ? $value : explode(',', (string)$value);
                    $value = array_values(array_filter(array_map('trim', array_filter($parts, 'is_string'))));
                }
                $cursor = &$input;
                $parts = explode('.', $key);
                $last = array_pop($parts);
                foreach ($parts as $part) {
                    if (!isset($cursor[$part])) $cursor[$part] = [];
                    $cursor = &$cursor[$part];
                }
                $cursor[$last] = $value;
                unset($cursor);
            }
            $before = Monetization::settings();
            $after = Monetization::save($input, false);
            Admin::audit('iran_ads_settings', 'settings', 'iran_ads', 'پنل مدیریت', $before, $after);
            Admin::flash('تنظیمات شبکه‌ها ذخیره شد.');
            Admin::redirect('p=iranads');
        }
        $global = (bool)Settings::get('ads_enabled', false);
        $stats = Monetization::stats();
        Admin::layout('شبکه‌های تپسل و ادیوری', function () use ($fields, $global, $stats) {
            AdPanel::tabs('iranads');
            $writable = Admin::writable();
            ?>
            <div class="ad-hero"><div><h2>تبلیغات شبکه‌ای</h2><p>شبکهٔ اصلی، جایگزین و محل نمایش هر قالب را از اینجا تنظیم کنید.</p></div>
              <div class="ad-chip-list"><span>نمایش سراسری برنامه</span><?= AdPanel::badge($global) ?>
                <?php if (Admin::can('adnetwork')): ?><a href="index.php?p=adnetwork" class="btn ghost sm">قواعد نمایش</a><?php endif; ?>
              </div>
            </div>
            <form method="post" class="ad-provider"><?= Admin::csrfField() ?>
              <fieldset class="ad-placement-settings" <?= $writable ? '' : 'disabled' ?>>
                <section class="ad-section">
                  <h2>فعال‌سازی و اولویت شبکه‌ها</h2>
                  <?php self::field($fields['enabled'], 'اتصال شبکه‌های ایرانی فعال باشد'); self::field($fields['vip_ads']); ?>
                  <div class="row"><?php self::field($fields['primary']); self::field($fields['fallback']); ?></div>
                </section>
                <div class="grid g3">
                  <?php foreach (self::TYPES as $type => $label): ?>
                    <section class="ad-section">
                      <h2><?= e($label) ?></h2>
                      <?php self::field($fields[$type . '.enabled'], 'فعال باشد'); ?>
                      <?php if ($type === 'banner'): ?>
                        <p class="hint">صفحه‌های مجاز</p>
                        <?php if (Admin::$native): self::field($fields['banner.pages']); else: ?>
                          <div class="ad-chip-list">
                            <?php foreach (self::PAGES as $key => $title): ?>
                              <label class="check"><input type="checkbox" name="banner__pages[]" value="<?= e($key) ?>" <?= in_array($key, $fields['banner.pages']['value'], true) ? 'checked' : '' ?>> <?= e($title) ?></label>
                            <?php endforeach; ?>
                          </div>
                        <?php endif; ?>
                        <p class="hint">جای دقیق بنر</p>
                        <?php foreach ($fields as $key => $field): if (strpos($key, 'banner.placements.') !== 0) continue;
                            $place = substr($key, strlen('banner.placements.')); self::field($field, self::NETWORK_PLACES[$place] ?? AdPanel::title($place));
                        endforeach; ?>
                      <?php elseif ($type === 'interstitial'): ?>
                        <?php foreach (['hands', 'min_seconds', 'daily_cap'] as $key) self::field($fields[$type . '.' . $key]); ?>
                      <?php else: ?>
                        <p class="hint">این بخش پاداش سکهٔ شبکه‌ای را تنظیم می‌کند. ویدئوی مستقیم Pro در کمپین‌های مستقیم است.</p>
                        <?php foreach (['amount', 'daily_cap', 'min_seconds'] as $key) self::field($fields[$type . '.' . $key]); ?>
                      <?php endif; ?>
                    </section>
                  <?php endforeach; ?>
                </div>
                <div class="grid g2">
                  <?php foreach (Monetization::NETWORKS as $network): ?>
                    <section class="ad-section">
                      <h2><?= e(self::NETWORKS[$network]) ?></h2>
                      <?php $prefix = 'networks.' . $network . '.';
                        self::field($fields[$prefix . 'enabled'], 'این شبکه فعال باشد');
                        self::field($fields[$prefix . 'test'], 'حالت آزمایشی');
                        self::field($fields[$prefix . 'app_id'], 'شناسهٔ برنامه');
                        foreach (self::TYPES as $key => $label) self::field($fields[$prefix . 'zones.' . $key], 'شناسهٔ جایگاه ' . $label); ?>
                      <p class="hint"><?= $network === 'tapsell' ? 'تغییر کلید راه‌اندازی تپسل به APK جدید نیاز دارد.' : 'شناسهٔ برنامهٔ ادیوری در اجرای دوبارهٔ برنامه اعمال می‌شود.' ?></p>
                    </section>
                  <?php endforeach; ?>
                </div>
                <?php if ($writable): ?><div class="ad-section"><button class="btn gold">ذخیرهٔ تنظیمات شبکه‌ها</button></div><?php endif; ?>
              </fieldset>
            </form>
            <section class="card">
              <h2>عملکرد شبکه‌ها در ۳۰ روز گذشته</h2>
              <p class="hint">رویدادهای آزمایشی درآمد یا سکهٔ قابل خرج ایجاد نمی‌کنند. دادهٔ درآمد واقعی شبکه از این بخش قابل دریافت نیست.</p>
              <div class="table-wrap" tabindex="0"><table><thead><tr><th>شبکه</th><th>رویداد</th><th>نوع</th><th>تعداد</th></tr></thead><tbody>
                <?php foreach ($stats['events'] as $row): ?><tr>
                  <td><?= e(self::NETWORKS[$row['network']] ?? $row['network']) ?></td><td><?= e(ConfigPages::eventName($row['event'])) ?></td>
                  <td><?= (int)$row['test_mode'] ? 'آزمایشی' : 'واقعی' ?></td><td><?= fa_digits($row['total']) ?></td></tr><?php endforeach; ?>
                <?php if (!$stats['events']): ?><tr><td colspan="4">هنوز رویدادی ثبت نشده است.</td></tr><?php endif; ?>
              </tbody></table></div>
              <h3>تاریخچهٔ پاداش‌ها</h3>
              <div class="table-wrap" tabindex="0"><table><thead><tr><th>کاربر</th><th>سکه</th><th>شبکه</th><th>زمان</th></tr></thead><tbody>
                <?php foreach ($stats['history'] as $row): ?><tr><td><?= e($row['username']) ?></td><td><?= fa_digits($row['amount']) ?></td><td><?= e(self::NETWORKS[$row['network']] ?? $row['network']) ?></td><td><?= e(jdate($row['created_at'])) ?></td></tr><?php endforeach; ?>
                <?php if (!$stats['history']): ?><tr><td colspan="4">هنوز پاداشی ثبت نشده است.</td></tr><?php endif; ?>
              </tbody></table></div>
            </section>
            <?php
        }, 'iranads');
    }

    private static function field(array $field, ?string $label = null): void
    {
        $name = str_replace('.', '__', $field['key']);
        $id = 'iran-' . $name;
        $label = $label ?? $field['label'];
        $value = $field['value'];
        if ($field['type'] === 'bool'): ?>
          <label class="check"><input type="checkbox" name="<?= e($name) ?>" <?= $value ? 'checked' : '' ?>><?= e($label) ?></label>
        <?php else: ?>
          <div><label for="<?= e($id) ?>"><?= e($label) ?></label>
          <?php if ($field['type'] === 'select'): ?>
            <select id="<?= e($id) ?>" name="<?= e($name) ?>">
              <?php foreach ($field['options'] as $option): ?><option value="<?= e($option) ?>" <?= $value === $option ? 'selected' : '' ?>><?= e(self::NETWORKS[$option] ?? $option) ?></option><?php endforeach; ?>
            </select>
          <?php else: ?>
            <input id="<?= e($id) ?>" type="<?= $field['type'] === 'number' ? 'number' : 'text' ?>" name="<?= e($name) ?>" class="ltr" value="<?= e(is_array($value) ? implode(',', $value) : (string)$value) ?>">
          <?php endif; ?></div>
        <?php endif;
    }
}
