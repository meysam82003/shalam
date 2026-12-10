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

  var menuButton = document.querySelector('[data-admin-menu]');
  if (menuButton) {
    function setMenu(open) {
      document.body.classList.toggle('menu', open);
      menuButton.setAttribute('aria-expanded', String(open));
      if (open) document.getElementById('admin-nav-search').focus();
      else menuButton.focus();
    }
    menuButton.addEventListener('click', function () { setMenu(!document.body.classList.contains('menu')); });
    document.querySelector('[data-admin-menu-close]').addEventListener('click', function () { setMenu(false); });
    document.addEventListener('keydown', function (event) {
      if (event.key === 'Escape' && document.body.classList.contains('menu')) setMenu(false);
    });
    var navSearch = document.getElementById('admin-nav-search');
    var groups = Array.from(document.querySelectorAll('.admin-nav-group'));
    var previous = null;
    function fold(text) {
      return text.trim().toLowerCase().replace(/[يى]/g, 'ی').replace(/ك/g, 'ک').replace(/‌/g, ' ');
    }
    navSearch.addEventListener('input', function () {
      var query = fold(navSearch.value), hits = 0;
      if (query && !previous) previous = groups.map(function (group) { return group.open; });
      groups.forEach(function (group, i) {
        var groupMatch = fold(group.querySelector('summary').textContent).includes(query);
        var hasMatch = false;
        group.querySelectorAll('a').forEach(function (link) {
          link.hidden = !groupMatch && !fold(link.textContent).includes(query);
          hasMatch = hasMatch || !link.hidden;
        });
        group.hidden = !hasMatch;
        if (hasMatch) hits++;
        if (query && hasMatch) group.open = true;
        else if (!query && previous) group.open = previous[i];
      });
      if (!query) previous = null;
      document.querySelector('[data-admin-nav-empty]').hidden = hits > 0;
    });
  }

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

  // The creative preview uses the same selection and size controls that are submitted.
  var form = document.getElementById('ad-form');
  var preview = document.getElementById('ad-preview');
  if (!form || !preview) return;
  var slotPicker = document.getElementById('ad-preview-slot');
  var theme = document.getElementById('ad-preview-theme');
  var note = document.getElementById('ad-preview-note');
  var upload = document.getElementById('f-upload');
  var library = document.getElementById('f-media');
  var all = form.elements.all_placements;
  var rows = Array.from(form.querySelectorAll('[data-ad-placement]'));
  var photoUrls = new Map(), slideKeys = [], currentSlide = '';
  var slideList = document.getElementById('ad-slide-list');
  var slideOrder = document.getElementById('slide-order');
  var slideDuration = form.querySelector('[data-slide-duration]');
  var stage = document.getElementById('ad-app-dialog');
  var openApp = document.querySelector('[data-open-app-preview]');
  var pageChoice = document.getElementById('ad-preview-page');
  var appStatus = stage.querySelector('[data-app-preview-status]');
  var frameHost = stage.querySelector('[data-app-preview-frame]');
  var appSize = stage.querySelector('[data-app-preview-size]');
  var liveInputs = Array.from(stage.querySelectorAll('[data-preview-input]'));
  var frame = null, pending = null, timer, styleTimer, frameSizeObserver, creativeSize, scrollToBottom;
  var switches = form.querySelector('[data-crop-controls]');
  var screens = {home:'خانه', history:'تاریخچه', hub:'ورودی بازی‌ها', result:'نتیجهٔ بازی', ranking:'رتبه‌بندی', settings:'تنظیمات', referee:'داوری بازی', offer:'دیوان Pro', transition:'صفحهٔ مجاز بازی', pay:'پرداخت', site:'سایت دیوان امتیاز', any:'صفحهٔ انتخاب‌شده'};
  function val(id) { return document.getElementById(id).value; }
  function color(v, fallback) { return /^#[0-9a-fA-F]{6}$/.test(v) ? v : fallback; }
  function make(tag, className, text) {
    var el = document.createElement(tag);
    el.className = className || '';
    if (text) el.textContent = text;
    return el;
  }
  function picker(row) { return row.querySelector('[name="placements[]"]'); }
  function pickedMedia() {
    var files = Array.from(upload.files, function (file, i) {
      var kind = file.type === 'image/gif' || /[.]gif$/i.test(file.name) ? 'gif' :
        file.type.startsWith('video/') || /[.](mp4|webm)$/i.test(file.name) ? 'video' :
        file.type.startsWith('image/') || /[.](jpg|jpeg|png|bmp|webp)$/i.test(file.name) ? 'image' : 'unknown';
      if (!photoUrls.has(file)) photoUrls.set(file, URL.createObjectURL(file));
      return {key:'u:' + i, url:photoUrls.get(file), kind:kind, name:file.name, file:file};
    });
    var libraryItems = Array.from(library.selectedOptions).filter(function (opt) { return opt.value; }).map(function (opt) {
      return {key:'m:' + opt.value, url:opt.dataset.url, kind:opt.dataset.kind, name:opt.textContent.trim()};
    });
    return libraryItems.concat(files);
  }
  function media() {
    var items = pickedMedia();
    return items.find(function (item) {return item.key === currentSlide;}) || items[0] || null;
  }
  function syncSlides() {
    if (!slideList || !slideOrder) return;
    var picked = pickedMedia(), byKey = new Map(picked.map(function (item) {return [item.key, item];}));
    slideKeys = slideKeys.filter(function (key) {return byKey.has(key);});
    picked.forEach(function (item) { if (!slideKeys.includes(item.key)) slideKeys.push(item.key); });
    if (!byKey.has(currentSlide)) currentSlide = slideKeys[0] || '';
    slideOrder.value = JSON.stringify(slideKeys);
    var maximum = val('f-format') === 'rewarded' ? 1 : 20;
    upload.setCustomValidity(slideKeys.length > maximum ? 'تعداد رسانه‌های انتخاب‌شده برای این قالب بیش از حد مجاز است.' : '');
    slideDuration.hidden = slideKeys.length < 2;
    slideList.replaceChildren();
    if (!slideKeys.length) return;
    slideList.append(make('p', 'hint', slideKeys.length === 1 ? 'یک رسانه انتخاب شده است.' : slideKeys.length.toLocaleString('fa-IR') + ' اسلاید · ترتیب پخش از بالا به پایین'));
    slideKeys.forEach(function (key, i) {
      var row = make('div', 'ad-slide-row');
      var view = make('button', 'btn ghost', (i + 1).toLocaleString('fa-IR') + ' · ' + byKey.get(key).name);
      view.type = 'button'; view.title = 'پیش‌نمایش اسلاید'; view.setAttribute('aria-pressed', String(currentSlide === key));
      view.addEventListener('click', function () { currentSlide = key; syncSlides(); draw(); });
      row.append(view);
      [-1, 1].forEach(function (direction) {
        var control = make('button', 'btn ghost', direction < 0 ? '↑' : '↓');
        control.type = 'button'; control.disabled = i + direction < 0 || i + direction >= slideKeys.length;
        control.setAttribute('aria-label', direction < 0 ? 'یک اسلاید جلوتر' : 'یک اسلاید عقب‌تر');
        control.addEventListener('click', function () {
          var next = i + direction;
          [slideKeys[i], slideKeys[next]] = [slideKeys[next], slideKeys[i]];
          syncSlides(); draw();
        });
        row.append(control);
      });
      slideList.append(row);
    });
  }
  function updateSlots() {
    var compatible = [];
    rows.forEach(function (row) {
      var input = picker(row), options = row.querySelector('[data-size-fields]');
      var allowed = row.dataset.formats.split(',').includes(val('f-format'));
      row.hidden = input.disabled = !allowed;
      var autoSize = row.querySelector('[data-ad-auto-size]');
      options.hidden = !allowed || !input.checked || !!autoSize;
      var dimensions = Array.from(options.querySelectorAll('input'));
      dimensions.forEach(function (input) { input.disabled = options.hidden; input.required = !options.hidden; });
      var readout = row.querySelector('[data-ad-size]');
      readout.hidden = !!autoSize;
      if (autoSize) autoSize.hidden = false;
      else readout.textContent = dimensions.map(function (el) { return el.value || '—'; }).join(' × ');
      var creativeSize = row.querySelector('[data-creative-size] b');
      var pixels = dimensions.map(function (el) { return Number(el.value) * 3; });
      if (creativeSize && !autoSize && pixels.every(Boolean)) {
        creativeSize.textContent = pixels.map(function (n) { return n.toLocaleString('fa-IR'); }).join(' × ');
      }
      if (allowed) compatible.push(row);
    });
    var checked = compatible.filter(function (row) { return picker(row).checked; });
    all.disabled = !compatible.length;
    all.checked = compatible.length > 0 && checked.length === compatible.length;
    all.indeterminate = checked.length > 0 && !all.checked;
    form.querySelector('[data-ad-no-slots]').hidden = compatible.length > 0;
    var selected = slotPicker.value;
    slotPicker.replaceChildren();
    checked.forEach(function (row) { slotPicker.add(new Option(row.dataset.label, row.dataset.adPlacement)); });
    if (checked.some(function (row) { return row.dataset.adPlacement === selected; })) slotPicker.value = selected;
    if (!checked.length) slotPicker.add(new Option('ابتدا جایگاه را انتخاب کنید', ''));
    slotPicker.disabled = !checked.length;
    switches.hidden = !checked.length;
    var others = form.querySelector('.ad-other-slots');
    var otherCount = checked.filter(function (row) { return others.contains(row); }).length;
    others.hidden = !compatible.some(function (row) { return others.contains(row); });
    others.querySelector('[data-other-count]').textContent = otherCount ? ' · ' + otherCount.toLocaleString('fa-IR') + ' انتخاب' : '';
  }
  function previewCreative(row, visual) {
    var kind = row.dataset.layout;
    var strip = visual && (kind === 'top-bar' || kind === 'bottom-bar');
    var shell = make('div', 'ad-preview-creative ' + (kind === 'carousel' ? 'cover' : ''));
    if (strip) shell.classList.add('ad-preview-strip');
    shell.style.backgroundColor = color(val('f-bg'), '#1C2A4A');
    shell.style.color = color(val('f-fg'), '#FFFFFF');
    shell.style.borderRadius = Math.min(32, Number(val('ad-radius'))) + 'px';
    var dimensions = Array.from(row.querySelectorAll('[data-size-fields] input'), function (input) { return Number(input.value); });
    if (visual) {
      var mediaBox = make('div', 'ad-preview-media');
      if (kind !== 'modal' && kind !== 'reward') {
        if (kind === 'carousel') mediaBox.style.aspectRatio = '16 / 9';
        else if (dimensions.every(function (n) { return n > 0; })) mediaBox.style.aspectRatio = dimensions.join(' / ');
        if (!strip) mediaBox.style.maxHeight = kind === 'carousel' ? '123px' : '105px';
      }
      var item = make(visual.kind === 'video' ? 'video' : 'img');
      item.src = visual.url;
      item.style.objectFit = kind === 'carousel' || strip ? 'cover' : 'contain';
      item.style.objectPosition = val('ad-crop-x') + '% ' + val('ad-crop-y') + '%';
      if (item.tagName === 'VIDEO') {
        item.muted = true; item.controls = !strip; item.playsInline = true; item.preload = 'metadata';
      } else item.alt = 'تصویر تبلیغ';
      item.addEventListener('error', function () { mediaBox.replaceChildren(make('small', 'ad-preview-copy', 'پیش‌نمایش فایل در مرورگر در دسترس نیست.')); });
      mediaBox.append(item);
      shell.append(mediaBox);
    }
    if (strip) {
      shell.append(make('span', 'ad-preview-close', '×'));
      return shell;
    }
    shell.append(make('span', 'ad-preview-label', 'تبلیغ'));
    if (kind === 'modal' || kind === 'reward' || kind === 'carousel' || form.elements.closable.checked) {
      shell.append(make('span', 'ad-preview-close', kind === 'modal' || kind === 'reward' ? '×  ' + Number(val('f-close-delay')).toLocaleString('fa-IR') + ' ثانیه' : kind === 'carousel' ? '×  ۸ ثانیه' : '×'));
    }
    if (kind === 'carousel' && visual) return shell;
    var copy = make('div', 'ad-preview-copy');
    copy.append(make('b', '', val('f-title') || val('f-name') || 'عنوان تبلیغ'), make('span', '', val('f-body')));
    if (val('f-cta') && (val('f-target-app') || val('f-target-url'))) {
      var cta = make('span', 'ad-preview-cta', val('f-cta'));
      cta.style.backgroundColor = color(val('f-accent'), '#C39A4A');
      cta.style.color = '#111';
      copy.append(cta);
    }
    if (kind === 'reward') copy.append(make('span', '', 'Pro پس از تماشای کامل'));
    shell.append(copy);
    return shell;
  }
  function selectedRow() { return rows.find(function (row) { return row.dataset.adPlacement === slotPicker.value; }); }
  function syncAppOptions(selected) {
    var show = !!selected && !['site','pay'].includes(selected.dataset.screen);
    document.querySelector('[data-real-preview-tools]').hidden = !show;
    var pages = show ? JSON.parse(selected.dataset.pages || '{}') : {};
    var current = pageChoice.value;
    pageChoice.replaceChildren();
    Object.keys(pages).forEach(function (key) { pageChoice.add(new Option(pages[key], key)); });
    if (Object.hasOwn(pages, current)) pageChoice.value = current;
    document.querySelector('[data-preview-page-wrap]').hidden = !pageChoice.options.length;
  }
  function draw() {
    var selected = selectedRow();
    syncAppOptions(selected);
    preview.replaceChildren();
    if (!selected) {
      preview.append(make('p', 'ad-preview-map', 'جایگاه انتخاب‌شده اینجا نمایش داده می‌شود.'));
      note.textContent = '';
      return;
    }
    var kind = selected.dataset.layout, visual = media();
    var frame = make('div', 'ad-preview-frame');
    var screen = make('div', 'ad-preview-screen ' + (theme.selectedOptions[0].dataset.light === 'true' ? 'light' : 'dark'));
    var name = screens[selected.dataset.screen] || selected.dataset.label;
    var content = make('div', 'ad-preview-block', selected.dataset.screen === 'home' ? 'دفتر امتیاز دورهمی‌ها' : 'محتوای ' + name);
    var games = make('div', 'ad-preview-games');
    (selected.dataset.screen === 'home' ? ['شلم', 'منفی', 'هزارتایی', 'پانتومیم'] : ['بخش اول', 'بخش دوم']).forEach(function (label) {
      games.append(make('div', 'ad-preview-block', label));
    });
    var creative = previewCreative(selected, visual);
    screen.append(make('b', 'ad-preview-block', name));
    if (kind === 'top-bar' || kind === 'carousel') screen.append(creative);
    if (kind !== 'carousel') screen.append(content);
    if (kind === 'inline') screen.append(creative);
    screen.append(games);
    var nav = make('div', 'ad-preview-block ad-preview-nav', 'خانه   ·   تاریخچه   ·   تنظیمات');
    if (kind === 'bottom-bar' || kind === 'bottom') {
      creative.classList.add('ad-preview-bottom', kind === 'bottom-bar' ? 'fixed' : 'inline');
      screen.append(creative);
    }
    screen.append(nav);
    if (kind === 'modal' || kind === 'reward') {
      var overlay = make('div', 'ad-preview-overlay');
      overlay.append(creative);
      screen.append(overlay);
    }
    if (kind === 'corner') { creative.classList.add('ad-preview-corner'); screen.append(creative); }
    frame.append(screen);
    preview.append(frame);
    note.textContent = selected.dataset.location + ' · پیش‌نمایش چیدمان';
    if (kind === 'carousel' && !visual) note.textContent += ' · یک تصویر یا ویدئو انتخاب کنید.';
  }
  function cropStyle() {
    return {crop_x:Number(val('ad-crop-x')),crop_y:Number(val('ad-crop-y')),corner_radius:Number(val('ad-radius'))};
  }
  function draftFor(row) {
    var creative = media();
    var place = row.dataset.adPlacement;
    var file = creative?.file || null;
    var size = row.querySelectorAll('[data-size-fields] input');
    var draft = {
      id: 1, placement: place, page: pageChoice.value, theme: theme.value,
      format: val('f-format'), title: val('f-title') || val('f-name'), body: val('f-body'), cta: val('f-cta'),
      target_url: val('f-target-app') || val('f-target-url'), closable: form.elements.closable.checked,
      close_delay_seconds: Number(val('f-close-delay')), reward_seconds: Number(val('f-reward-duration')),
      placements: [place],
      style: Object.assign({bg:val('f-bg'),fg:val('f-fg'),accent:val('f-accent')}, cropStyle())
    };
    if (!size[0].disabled) draft.placement_sizes = {[place]: {width:Number(size[0].value),height:Number(size[1].value)}};
    if (creative && creative.kind !== 'unknown') {
      draft.media = {kind:creative.kind};
      if (!file) draft.media.url = new URL(creative.url, location.href).href;
    }
    return {draft:draft,file:file};
  }
  function closePreview() {
    clearTimeout(timer);
    clearTimeout(styleTimer);
    if (frameSizeObserver) frameSizeObserver.disconnect();
    pending = null;
    creativeSize = null;
    frame = null;
    frameHost.replaceChildren();
  }
  function showPreviewSize() {
    if (!frame) return;
    var width = creativeSize ? creativeSize.width : frame.clientWidth;
    var height = creativeSize ? creativeSize.height : frame.clientHeight;
    appSize.textContent = (creativeSize ? 'اندازهٔ رسانه ' : 'اندازهٔ صفحه ') +
      width.toLocaleString('fa-IR') + ' × ' + height.toLocaleString('fa-IR') + ' پیکسل';
  }
  function sendCropStyle() {
    if (frame && appStatus.dataset.state === 'ready')
      frame.contentWindow.postMessage({type:'divan-preview-style',style:cropStyle()}, location.origin);
  }
  liveInputs.forEach(function (input) {
    input.addEventListener('input', function () {
      document.getElementById(input.dataset.previewInput).value = input.value;
      clearTimeout(styleTimer);
      styleTimer = setTimeout(sendCropStyle, 90);
    });
  });
  window.addEventListener('message', function (event) {
    if (!frame || event.origin !== location.origin || event.source !== frame.contentWindow) return;
    if (event.data?.type === 'divan-preview-size') {
      if (Number.isInteger(event.data.width) && Number.isInteger(event.data.height)) {
        creativeSize = event.data;
        showPreviewSize();
      }
    } else if (event.data === 'divan-preview-ready' && pending) {
      frame.contentWindow.postMessage({type:'divan-preview-draft',payload:pending}, location.origin);
      pending = null;
    } else if (event.data === 'divan-preview-started' || event.data === 'divan-preview-error') {
      clearTimeout(timer);
      appStatus.textContent = event.data === 'divan-preview-started' ? 'در رابط واقعی برنامه، با داده‌های نمونه' : 'فایل در پیش‌نمایش وب‌اپ بارگیری نشد.';
      appStatus.dataset.state = event.data === 'divan-preview-started' ? 'ready' : 'error';
      if (scrollToBottom) frameHost.scrollTop = frameHost.scrollHeight;
      if (appStatus.dataset.state === 'ready' &&
          liveInputs.some(function (input) { return input.value !== input.defaultValue; })) sendCropStyle();
    }
  });
  openApp.addEventListener('click', function () {
    var row = selectedRow();
    if (!row || !stage.showModal) return;
    closePreview();
    scrollToBottom = row.dataset.layout === 'bottom-bar';
    pending = draftFor(row);
    frame = make('iframe');
    frame.title = 'رابط واقعی دیوان امتیاز';
    frame.allow = 'autoplay';
    frame.src = '/play/?ad-preview=1';
    liveInputs.forEach(function (input) { input.defaultValue = input.value = val(input.dataset.previewInput); });
    appStatus.textContent = 'در حال بارگیری رابط دیوان امتیاز…';
    appStatus.dataset.state = 'loading';
    stage.showModal();
    frameHost.append(frame);
    showPreviewSize();
    if (window.ResizeObserver) {
      frameSizeObserver = new ResizeObserver(showPreviewSize);
      frameSizeObserver.observe(frame);
    }
    timer = setTimeout(function () {
      appStatus.textContent = 'پیش‌نمایش واقعی در این نصب باز نشد. پیش‌نمایش چیدمان در ویرایشگر در دسترس است.';
      appStatus.dataset.state = 'error';
    }, 25000);
  });
  stage.querySelector('[data-close-app-preview]').addEventListener('click', function () { stage.close(); });
  stage.addEventListener('close', function () { closePreview(); draw(); });
  function update() { syncSlides(); updateSlots(); draw(); }
  upload.addEventListener('change', function () {
    photoUrls.forEach(function (url) { URL.revokeObjectURL(url); }); photoUrls.clear();
    slideKeys = slideKeys.filter(function (key) { return !key.startsWith('u:'); });
    currentSlide = upload.files.length ? 'u:0' : '';
  });
  form.addEventListener('formdata', function (event) {
    event.formData.set('upload_count', String(upload.files.length));
  });
  all.addEventListener('change', function () {
    rows.forEach(function (row) { if (!picker(row).disabled) picker(row).checked = all.checked; });
  });
  form.addEventListener('invalid', function (event) {
    var parent = event.target.closest('details');
    if (parent) parent.open = true;
  }, true);
  form.addEventListener('change', update);
  form.addEventListener('input', function (event) {
    if (event.target.type !== 'file' && event.target.type !== 'checkbox' && event.target.tagName !== 'SELECT') update();
  });
  slotPicker.addEventListener('change', draw);
  theme.addEventListener('change', draw);
  update();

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
