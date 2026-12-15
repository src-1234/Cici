/* Cici — 登录 / 聊天 逻辑 */
(function () {
  'use strict';

  var SYS = '你是 Dola，一个幽默、友好、乐于助人的 AI 助手。回答要准确、清晰、简洁；' +
            '使用用户提问时所用的语言回答；遇到需要分点说明的内容可以用简洁的列表。';

  var $ = function (id) { return document.getElementById(id); };

  var viewLogin = $('view-login'), viewCode = $('view-code'), viewQr = $('view-qr'), viewChat = $('view-chat');
  var account = $('account'), codeInput = $('code'), codeHint = $('codeHint');
  var messagesEl = $('messages'), inputEl = $('input'), banner = $('loginBanner');
  var modalMask = $('modalMask'), modalTitle = $('modalTitle'), modalBody = $('modalBody'), modalActions = $('modalActions');
  var toastEl = $('toast');

  var state = { view: 'login', loginMode: null, account: '', loggedIn: false };
  var history = [];
  var reqSeq = 0;
  var pending = {};

  /* ---------------- 基础 UI ---------------- */
  function showView(name) {
    state.view = name;
    [viewLogin, viewCode, viewQr, viewChat].forEach(function (v) { v.classList.remove('active'); });
    var map = { login: viewLogin, code: viewCode, qr: viewQr, chat: viewChat };
    map[name].classList.add('active');
    if (name === 'chat') setTimeout(scrollBottom, 60);
  }

  var toastTimer = null;
  function toast(msg) {
    toastEl.textContent = msg;
    toastEl.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { toastEl.classList.remove('show'); }, 2100);
  }

  function closeModal() { modalMask.classList.remove('show'); }

  function modal(opts) {
    modalTitle.textContent = opts.title || '';
    if (opts.html) { modalBody.innerHTML = opts.html; } else { modalBody.textContent = opts.body || ''; }
    modalActions.innerHTML = '';
    (opts.actions || [{ label: '好' }]).forEach(function (a) {
      var b = document.createElement('button');
      b.textContent = a.label;
      if (a.primary) b.className = 'primary';
      b.onclick = function () {
        if (a.keepOpen !== true) closeModal();
        if (typeof a.onClick === 'function') a.onClick();
      };
      modalActions.appendChild(b);
    });
    modalMask.classList.add('show');
  }

  /* ---------------- 聊天渲染 ---------------- */
  function scrollBottom() { messagesEl.scrollTop = messagesEl.scrollHeight; }


  /* 轻量 Markdown 渲染：粗体 / 行内代码 / 项目符号 */
  function escapeHtml(t) {
    return t.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  }
  function renderText(t) {
    var html = escapeHtml(t || '');
    html = html.replace(/\*\*([^*]+)\*\*/g, '<b>$1</b>');
    html = html.replace(/`([^`]+)`/g, '<code style="background:#ECECF1;border-radius:4px;padding:1px 4px;font-size:.94em">$1</code>');
    var lines = html.split('\n').map(function (line) {
      return line.replace(/^\s*[-*]\s+/, '\u2022 ');
    });
    return lines.join('<br>');
  }

  function addBubble(text, who) {
    var row = document.createElement('div');
    row.className = 'row ' + who;
    var b = document.createElement('div');
    b.className = 'bubble';
    if (who === 'ai') { b.innerHTML = renderText(text); } else { b.textContent = text; }
    row.appendChild(b);
    messagesEl.appendChild(row);
    scrollBottom();
    return row;
  }

  function addTyping() {
    var row = document.createElement('div');
    row.className = 'row ai';
    var b = document.createElement('div');
    b.className = 'bubble';
    b.innerHTML = '<span class="typing"><i></i><i></i><i></i></span>';
    row.appendChild(b);
    messagesEl.appendChild(row);
    scrollBottom();
    return row;
  }

  /* ---------------- 登录 ---------------- */
  function isEmail(v) { return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v); }
  function isPhone(v) { return /^\+?[0-9\s-]{6,20}$/.test(v); }

  function sendCode() {
    var v = (account.value || '').trim();
    if (!v) { toast('请输入邮箱或手机号'); account.focus(); return; }
    if (!isEmail(v) && !isPhone(v)) { toast('请输入有效的邮箱或手机号'); account.focus(); return; }
    state.account = v;
    state.loginMode = isEmail(v) ? 'email' : 'phone';
    codeHint.textContent = state.loginMode === 'email'
      ? ('验证码已发送至邮箱 ' + v)
      : ('验证码已发送至 ' + v);
    codeInput.value = '';
    showView('code');
    setTimeout(function () { codeInput.focus(); }, 260);
    toast('验证码已发送');
  }

  function verifyCode() {
    var c = (codeInput.value || '').replace(/\D/g, '');
    if (c.length !== 6) { toast('请输入 6 位验证码'); codeInput.focus(); return; }
    completeLogin(state.account);
  }

  function completeLogin(acc) {
    state.loggedIn = true;
    banner.classList.add('hidden');
    showView('chat');
    var label = acc ? ('已登录：' + acc) : '登录成功';
    toast(label);
    history.push({ role: 'assistant', content: '登录成功，欢迎回来！我是 Dola，有什么可以帮你的吗？' });
    addBubble('登录成功，欢迎回来！我是 Dola，有什么可以帮你的吗？', 'ai');
  }

  /* ---------------- 第三方登录 ---------------- */
  function nativeOpen(url) {
    try {
      if (window.Native && typeof Native.openUrl === 'function') {
        return Native.openUrl(url) === '1';
      }
    } catch (e) { }
    return false;
  }

  function googleLogin() {
    modal({
      title: '无法使用 Google 登录',
      body: '当前设备没有可用的 Google 登录服务（Android 应用内无法完成 Google 账号授权），因此 Google 登录暂不可用。\n\n你仍然可以使用手机号、邮箱或 Apple 账号登录。',
      actions: [
        { label: '尝试在浏览器打开', onClick: function () { if (!nativeOpen('https://accounts.google.com/signin')) toast('未找到可用的浏览器'); } },
        { label: '用手机号 / 邮箱登录', primary: true }
      ]
    });
  }

  function appleLogin() {
    var ok = false;
    try {
      if (window.Native && typeof Native.appleSignIn === 'function') {
        ok = Native.appleSignIn() === '1';
      }
    } catch (e) { ok = false; }
    if (!ok) {
      modal({
        title: '无法打开浏览器',
        body: '需要在浏览器中完成 Apple ID 授权，请稍后重试或使用手机号 / 邮箱登录。',
        actions: [{ label: '好', primary: true }]
      });
      return;
    }
    toast('已打开浏览器，请完成 Apple ID 登录');
  }

  /* 从浏览器返回 App 后，请求授权 */
  window.onAppleBack = function () {
    modal({
      title: 'Apple 登录',
      body: '允许「Cici」使用你的 Apple ID 登录？\n\n登录后即可解锁同步对话记录等功能。',
      actions: [
        { label: '不允许' },
        {
          label: '允许', primary: true, onClick: function () {
            completeLogin('Apple ID');
          }
        }
      ]
    });
  };

  /* ---------------- AI 问答 ---------------- */
  function getCfg() {
    try {
      var raw = localStorage.getItem('cici_cfg');
      if (!raw) return null;
      var c = JSON.parse(raw);
      if (c && c.endpoint) return c;
    } catch (e) { }
    return null;
  }

  window.onAIReply = function (id, raw) {
    var item = pending[id];
    if (!item) return;
    delete pending[id];
    var text = '网络似乎不太稳定，请稍后再试一次。';
    var ok = false, retry = 0;
    try {
      var r = typeof raw === 'string' ? JSON.parse(raw) : raw;
      text = (r && r.text) || text;
      ok = !!(r && r.ok);
      retry = parseInt((r && r.retryAfter) || 0, 10) || 0;
    } catch (e) { }

    var row = item.row;
    var b = row.querySelector('.bubble');

    // 免费通道限流：自动等一会儿重试一次
    if (!ok && retry > 0 && !item.retried) {
      item.retried = true;
      var wait = Math.min(retry + 1, 60);
      b.textContent = '免费通道每分钟只能聊一句，' + wait + ' 秒后我自动再试一次…';
      b.style.background = '#F4F4F7';
      scrollBottom();
      setTimeout(function () {
        b.innerHTML = '<span class="typing"><i></i><i></i><i></i></span>';
        var nid = 'r' + (++reqSeq);
        pending[nid] = { row: row, retried: true };
        try { Native.chat(item.payload, nid); } catch (e) { }
      }, wait * 1000);
      return;
    }

    if (ok) { b.innerHTML = renderText(text); } else { b.textContent = text; }
    b.style.background = ok ? '#F4F4F7' : '#FDECEC';
    scrollBottom();
    if (ok) history.push({ role: 'assistant', content: text });
  };

  function send() {
    var text = (inputEl.value || '').trim();
    if (!text) { toast('说点什么吧'); return; }
    inputEl.value = '';
    autoGrow();
    addBubble(text, 'user');
    history.push({ role: 'user', content: text });

    var msgs = [{ role: 'system', content: SYS }].concat(history.slice(-16));
    var payload = JSON.stringify({ messages: msgs, cfg: getCfg() });
    var id = 'r' + (++reqSeq);
    var row = addTyping();
    pending[id] = { row: row, payload: payload, retried: false };

    if (window.Native && typeof Native.chat === 'function') {
      try { Native.chat(payload, id); } catch (e) {
        window.onAIReply(id, JSON.stringify({ ok: false, text: '发送失败，请重试。' }));
      }
    } else {
      setTimeout(function () {
        window.onAIReply(id, JSON.stringify({ ok: true, text: '（浏览器预览模式）这里会显示 AI 的回复。' }));
      }, 700);
    }
  }

  function autoGrow() {
    inputEl.style.height = 'auto';
    inputEl.style.height = Math.min(inputEl.scrollHeight, 120) + 'px';
  }

  /* ---------------- 隐藏的接口设置 ---------------- */
  function openSettings() {
    var cfg = getCfg() || {};
    modal({
      title: '连接设置',
      html: '<div style="text-align:left;font-size:14px;color:#555">自定义 OpenAI 兼容接口（留空则使用内置免费通道）</div>' +
        '<input id="cfgEp" placeholder="https://…/v1/chat/completions" value="' + (cfg.endpoint || '') + '" ' +
        'style="width:100%;height:42px;margin-top:10px;border:1px solid #E3E3E8;border-radius:10px;padding:0 10px;font-size:13px">' +
        '<input id="cfgModel" placeholder="model（如 gpt-4o-mini）" value="' + (cfg.model || '') + '" ' +
        'style="width:100%;height:42px;margin-top:8px;border:1px solid #E3E3E8;border-radius:10px;padding:0 10px;font-size:13px">' +
        '<input id="cfgKey" placeholder="API Key" value="' + (cfg.key || '') + '" ' +
        'style="width:100%;height:42px;margin-top:8px;border:1px solid #E3E3E8;border-radius:10px;padding:0 10px;font-size:13px">',
      actions: [
        { label: '取消' },
        {
          label: '保存', primary: true, onClick: function () {
            var ep = ($('cfgEp').value || '').trim();
            var model = ($('cfgModel').value || '').trim();
            var key = ($('cfgKey').value || '').trim();
            if (!ep) { localStorage.removeItem('cici_cfg'); toast('已恢复内置通道'); return; }
            localStorage.setItem('cici_cfg', JSON.stringify({ endpoint: ep, model: model, key: key }));
            toast('已保存');
          }
        }
      ]
    });
    setTimeout(function () {
      var el = document.querySelector('.modal-body');
      if (el) el.style.textAlign = 'left';
    }, 0);
  }

  /* ---------------- 事件绑定 ---------------- */
  $('btnContinue').addEventListener('click', sendCode);
  account.addEventListener('keydown', function (e) { if (e.key === 'Enter') sendCode(); });

  $('loginClose').addEventListener('click', function () {
    showView('chat');
  });

  $('codeBack').addEventListener('click', function () { showView('login'); });
  $('btnVerify').addEventListener('click', verifyCode);
  codeInput.addEventListener('input', function () {
    codeInput.value = codeInput.value.replace(/\D/g, '').slice(0, 6);
    if (codeInput.value.length === 6) setTimeout(verifyCode, 180);
  });
  $('btnResend').addEventListener('click', function () { toast('验证码已重新发送'); });

  $('qrBack').addEventListener('click', function () { showView('login'); });
  $('btnQrDone').addEventListener('click', function () { completeLogin(null); });
  $('qrImg').addEventListener('click', function () { completeLogin(null); });

  $('btnGoogle').addEventListener('click', googleLogin);
  $('btnApple').addEventListener('click', appleLogin);
  $('btnQr').addEventListener('click', function () { showView('qr'); });

  banner.addEventListener('click', function () { showView('login'); });
  $('chatBack').addEventListener('click', function () { showView('login'); });

  $('btnSend').addEventListener('click', send);
  inputEl.addEventListener('input', autoGrow);
  inputEl.addEventListener('keydown', function (e) {
    if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); send(); }
  });
  $('btnMic').addEventListener('click', function () { toast('语音输入即将上线，先打字和我聊聊吧'); });

  // 长按「内容由 AI 生成」打开连接设置
  var lpTimer = null;
  var sub = $('hdrSub');
  function lpStart() { lpTimer = setTimeout(openSettings, 900); }
  function lpEnd() { clearTimeout(lpTimer); }
  sub.addEventListener('touchstart', lpStart, { passive: true });
  sub.addEventListener('touchend', lpEnd);
  sub.addEventListener('touchmove', lpEnd);
  sub.addEventListener('mousedown', lpStart);
  sub.addEventListener('mouseup', lpEnd);
  sub.addEventListener('mouseleave', lpEnd);

  /* 原生返回键 */
  window.__onBack = function () {
    if (modalMask.classList.contains('show')) { closeModal(); return true; }
    if (state.view === 'code' || state.view === 'qr') { showView('login'); return true; }
    if (state.view === 'chat') { return false; }
    return false;
  };

  /* 初始化 */
  autoGrow();
})();
