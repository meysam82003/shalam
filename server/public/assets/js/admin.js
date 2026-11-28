/* Divan Emtiaz admin panel — confirmations, QR codes and the live ad preview. No external libraries. */
(function () {
  'use strict';

  document.addEventListener('click', function (ev) {
    var b = ev.target.closest('[data-confirm]');
    if (b && !window.confirm(b.getAttribute('data-confirm'))) ev.preventDefault();
  });

  document.addEventListener('click', function (ev) {
    var b = ev.target.closest('[data-check-all],[data-check-none]');
    if (!b) return;
    var all = b.hasAttribute('data-check-all'), name = b.getAttribute(all ? 'data-check-all' : 'data-check-none');
    document.querySelectorAll('input[type=checkbox]').forEach(function (c) { if (c.name === name) c.checked = all; });
  });

  // ---------------------------------------------------------------- user picker
  document.querySelectorAll('.picker').forEach(function (pk) {
    var q = pk.querySelector('.pk-q'), f = pk.querySelector('.pk-f'), count = pk.querySelector('.pk-count');
    var items = Array.prototype.slice.call(pk.querySelectorAll('.pk-item'));
    function shown(it) {
      var text = (q.value || '').trim().toLowerCase(), tag = f.value;
      if (text && it.getAttribute('data-u').indexOf(text) < 0) return false;
      if (tag === 'sel') return it.querySelector('input').checked;
      return !tag || (' ' + it.getAttribute('data-t') + ' ').indexOf(' ' + tag + ' ') >= 0;
    }
    function update() {
      var n = 0;
      items.forEach(function (it) { it.style.display = shown(it) ? '' : 'none'; if (it.querySelector('input').checked) n++; });
      count.textContent = String(n).replace(/\d/g, function (d) { return '۰۱۲۳۴۵۶۷۸۹'[d]; }) + ' حساب انتخاب شده';
    }
    q.addEventListener('input', update); f.addEventListener('change', update);
    pk.addEventListener('change', update);
    pk.querySelector('.pk-all').addEventListener('click', function () { items.forEach(function (it) { if (it.style.display !== 'none') it.querySelector('input').checked = true; }); update(); });
    pk.querySelector('.pk-none').addEventListener('click', function () { items.forEach(function (it) { it.querySelector('input').checked = false; }); update(); });
    update();
  });

  // Show only the fields of the chosen action.
  var ua = document.getElementById('ua-action');
  if (ua) {
    var syncUa = function () {
      document.querySelectorAll('[data-for]').forEach(function (el) { el.style.display = el.getAttribute('data-for') === ua.value ? '' : 'none'; });
    };
    ua.addEventListener('change', syncUa); syncUa();
  }

  var prk = document.getElementById('pr-kind');
  if (prk) {
    var syncPr = function () {
      document.querySelectorAll('[data-kind]').forEach(function (el) { el.style.display = (' ' + el.getAttribute('data-kind') + ' ').indexOf(' ' + prk.value + ' ') >= 0 ? '' : 'none'; });
    };
    prk.addEventListener('change', syncPr); syncPr();
  }

  var qr = document.getElementById('qr');
  if (qr && window.qrcode) {
    var q = window.qrcode(0, 'M');
    q.addData(qr.getAttribute('data-uri'));
    q.make();
    qr.innerHTML = q.createSvgTag({ cellSize: 4, margin: 2 });
  }

  // ---------------------------------------------------------------- ad editor preview
  var form = document.getElementById('ad-form');
  var box = document.getElementById('ad-preview');
  if (!form || !box) return;

  function val(id) { var el = document.getElementById(id); return el ? el.value : ''; }
  function esc(s) { return String(s || '').replace(/[&<>"']/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]; }); }
  function color(v, d) { return /^#[0-9a-fA-F]{6}$/.test(v) ? v : d; }

  var uploadUrl = null, uploadKind = null;
  var upload = document.getElementById('f-upload');
  if (upload) upload.addEventListener('change', function () {
    if (uploadUrl) URL.revokeObjectURL(uploadUrl);
    var f = upload.files && upload.files[0];
    uploadUrl = f ? URL.createObjectURL(f) : null;
    uploadKind = f ? (f.type.indexOf('video') === 0 ? 'video' : 'image') : null;
    render();
  });

  function media() {
    if (uploadUrl) return { url: uploadUrl, kind: uploadKind };
    var sel = document.getElementById('f-media');
    var opt = sel && sel.options[sel.selectedIndex];
    if (!opt || !opt.value) return null;
    return { url: opt.getAttribute('data-url'), kind: opt.getAttribute('data-kind') };
  }

  function mediaTag(m, style) {
    if (!m) return '';
    if (m.kind === 'video') return '<video class="ad-img" src="' + esc(m.url) + '" muted autoplay loop playsinline style="' + (style || '') + '"></video>';
    return '<img class="ad-img" src="' + esc(m.url) + '" alt="" style="' + (style || '') + '">';
  }

  function adHtml() {
    var f = val('f-format'), t = esc(val('f-title')), b = esc(val('f-body')), cta = esc(val('f-cta'));
    var bg = color(val('f-bg'), '#1C2A4A'), fg = color(val('f-fg'), '#FFFFFF'), ac = color(val('f-accent'), '#C39A4A');
    var m = media();
    var label = '<span class="ad-label">تبلیغات</span>';
    var btn = cta ? '<span style="display:inline-block;margin-top:4px;background:' + ac + ';color:#111;border-radius:8px;padding:1px 8px;font-weight:700">' + cta + '</span>' : '';
    var close = document.querySelector('[name=closable]').checked ? '<span style="position:absolute;top:4px;left:6px;opacity:.7">✕</span>' : '';
    var box = 'position:relative;border-radius:12px;padding:8px;background:' + bg + ';color:' + fg + ';';
    switch (f) {
      case 'banner_small': return '<div style="' + box + 'padding:4px 8px;display:flex;gap:6px;align-items:center">' + label + '<b>' + t + '</b>' + close + '</div>';
      case 'banner_wide': return '<div style="' + box + 'padding:4px">' + (m ? mediaTag(m, 'height:44px;object-fit:cover') : '<b>' + t + '</b> ' + b) + '<div>' + label + '</div>' + close + '</div>';
      case 'text': return '<div style="' + box + '">' + label + '<b>' + t + '</b><div>' + b + '</div>' + btn + close + '</div>';
      case 'image': return '<div style="' + box + 'padding:4px">' + mediaTag(m) + '<div>' + label + ' ' + t + '</div>' + close + '</div>';
      case 'video': return '<div style="' + box + 'padding:4px">' + mediaTag(m) + '<div>' + label + ' ' + t + '</div>' + btn + close + '</div>';
      case 'native': return '<div class="blk" style="position:relative;display:flex;gap:6px;align-items:center">' + (m ? mediaTag(m, 'width:38px;height:38px;object-fit:cover;border-radius:10px') : '') + '<div style="flex:1"><b>' + t + '</b> ' + label + '<div style="opacity:.8">' + b + '</div></div>' + btn + '</div>';
      case 'sponsor': return '<div style="' + box + 'text-align:center">' + label + '<div>با حمایت</div><b>' + t + '</b>' + (m ? mediaTag(m, 'max-height:40px;object-fit:contain') : '') + '</div>';
      case 'corner': return '<div style="' + box + 'padding:3px;width:86px">' + mediaTag(m) + label + close + '</div>';
      case 'interstitial':
      case 'rewarded': return '<div style="' + box + 'position:absolute;inset:0;border-radius:22px;display:flex;flex-direction:column;justify-content:center;text-align:center;gap:6px">' + label + mediaTag(m, 'max-height:58%;object-fit:contain') + '<b style="font-size:.85rem">' + t + '</b><div>' + b + '</div>' + btn +
        (f === 'rewarded' ? '<div style="opacity:.75">پس از تماشا: یک ساعت بدون تبلیغ</div>' : '<span style="position:absolute;top:10px;left:12px">✕ بستن</span>') + '</div>';
      default: return '<div style="' + box + '">' + label + (m ? mediaTag(m, 'max-height:90px;object-fit:cover') : '') + '<b>' + t + '</b><div>' + b + '</div>' + btn + close + '</div>';
    }
  }

  function checked(v) { var el = document.querySelector('input[name="placements[]"][value="' + v + '"]'); return !!(el && el.checked && !el.disabled); }

  function strip() {
    var t = esc(val('f-title')), cta = esc(val('f-cta'));
    var bg = color(val('f-bg'), '#1C2A4A'), fg = color(val('f-fg'), '#FFFFFF'), ac = color(val('f-accent'), '#C39A4A');
    var m = media();
    return '<div style="display:flex;gap:4px;align-items:center;border-radius:10px;padding:4px 6px;background:' + bg + ';color:' + fg + '"><span class="ad-label">تبلیغات</span>' +
      (m && m.kind !== 'video' ? '<img src="' + esc(m.url) + '" style="height:22px;border-radius:4px">' : '') + '<b style="flex:1;white-space:nowrap;overflow:hidden">' + t + '</b>' +
      (cta ? '<span style="background:' + ac + ';color:#111;border-radius:6px;padding:0 6px">' + cta + '</span>' : '') + '</div>';
  }

  function phone(light, wide) {
    var f = val('f-format');
    var ad = adHtml();
    var topBar = checked('sticky_top') ? strip() : '', bottomBar = checked('sticky_bottom') ? strip() : '';
    var full = f === 'interstitial' || f === 'rewarded';
    var corner = f === 'corner';
    var content = topBar + '<div class="blk">دیوان امتیاز</div><div class="blk">ادامهٔ داوری — شلم</div>' +
      (full || corner ? '' : ad) + '<div class="blk">بازی‌ها</div><div class="blk">تاریخچه</div>' +
      (corner ? '<div style="position:absolute;left:10px;bottom:54px">' + ad + '</div>' : '') + (full ? ad : '') + '<div style="margin-top:auto"></div>' + bottomBar + '<div class="nav" style="margin-top:4px"></div>';
    return '<div class="' + (wide ? 'preview-desktop' : '') + '"><div class="phone' + (light ? ' light' : '') + '"><div class="screen">' + content + '</div></div><div class="hint" style="text-align:center">' + (wide ? 'تبلت / افقی' : (light ? 'سبک روشن' : 'سبک تیره')) + '</div></div>';
  }

  function render() {
    box.innerHTML = phone(false) + phone(true) + phone(false, true);
    var f = val('f-format');
    var active = [];
    form.querySelectorAll('[data-ad-placement]').forEach(function (row) {
      var check = row.querySelector('[name="placements[]"]');
      var ok = row.getAttribute('data-formats').split(',').indexOf(f) >= 0;
      check.disabled = !ok;
      row.hidden = !ok;
      if (ok) active.push(check);
      var fields = row.querySelector('[data-size-fields]');
      fields.hidden = !ok || !check.checked;
      var values = [];
      fields.querySelectorAll('input').forEach(function (input) {
        input.disabled = fields.hidden;
        input.required = !fields.hidden;
        values.push(input.value || '—');
      });
      row.querySelector('[data-ad-size]').textContent = values.join(' × ');
    });
    var all = form.elements.all_placements;
    all.disabled = !active.length;
    all.checked = active.length > 0 && active.every(function (check) { return check.checked; });
  }
  var all = form.elements.all_placements;
  if (all) all.addEventListener('input', function () {
    form.querySelectorAll('[name="placements[]"]:not(:disabled)').forEach(function (check) { check.checked = all.checked; });
  });

  form.addEventListener('input', render);
  form.addEventListener('change', render);
  render();

})();

/* Payment methods and site pages: copy buttons and search (own scope: the ad-preview code above returns early on other pages). */
(function () {
  'use strict';
  // Copy buttons (webhook and return addresses for the gateway panels).
  document.addEventListener('click', function (ev) {
    var b = ev.target.closest('[data-copy]');
    if (!b) return;
    var v = b.getAttribute('data-copy'), done = function () { var t = b.textContent; b.textContent = 'کپی شد'; setTimeout(function () { b.textContent = t; }, 1400); };
    if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(v).then(done, function () {});
    else { var i = document.createElement('textarea'); i.value = v; document.body.appendChild(i); i.select(); try { document.execCommand('copy'); done(); } catch (e) {} i.remove(); }
  });
  // Search on the payment-methods and site pages: cards, their settings and the API reference.
  var pms = document.getElementById('pm-search');
  if (pms) {
    var cards = Array.prototype.slice.call(document.querySelectorAll('.pm-card'));
    var fold = function (t) { return (t || '').toLowerCase().replace(/[يى]/g, 'ی').replace(/ك/g, 'ک').replace(/‌/g, ' '); };
    var text = function (el) {
      var t = el.textContent;
      Array.prototype.forEach.call(el.querySelectorAll('input,textarea'), function (i) { t += ' ' + (i.value || '') + ' ' + (i.placeholder || '') + ' ' + (i.name || ''); });
      return fold(t);
    };
    pms.addEventListener('input', function () {
      var q = fold(pms.value.trim()), n = 0;
      cards.forEach(function (c) {
        var hit = q === '' || text(c).indexOf(q) !== -1;
        c.style.display = hit ? '' : 'none';
        if (hit) n++;
        if (q !== '' && hit) Array.prototype.forEach.call(c.querySelectorAll('details'), function (d) { if (text(d).indexOf(q) !== -1) d.open = true; });
      });
      document.getElementById('pm-search-n').textContent = q === '' ? '' : (n ? n + ' مورد پیدا شد' : 'چیزی پیدا نشد');
    });
  }
})();
