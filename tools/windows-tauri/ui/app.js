const { invoke } = window.__TAURI__.core;
const { listen } = window.__TAURI__.event;
const $ = (id) => document.getElementById(id);

function el(tag, text, className) {
  const e = document.createElement(tag);
  e.textContent = text;
  if (className) e.className = className;
  return e;
}

function render(v) {
  const t = v.text;
  for (const id of ['status', 'action', 'note', 'sec', 'th_pool', 'th_id', 'th_count', 'th_status', 'folder', 'copy', 'save']) {
    $(id).textContent = t[id];
  }
  $('no').textContent = v.no;
  $('progress').textContent = v.progress;
  $('uid').textContent = 'UID ' + v.uid;
  $('msg').textContent = v.msg;
  $('msg').className = v.msg_err ? 'error' : '';
  $('zh').className = v.zh ? 'link on' : 'link';
  $('en').className = v.zh ? 'link' : 'link on';
  $('copy').disabled = $('save').disabled = !v.has_data;

  $('steps').replaceChildren(...v.steps.map((state, i) => {
    const li = el('li', '', ['', 'now', 'done'][state]);
    li.append(el('b', '0' + (i + 1)), el('strong', t[`step${i + 1}_t`]), el('small', t[`step${i + 1}_d`]));
    return li;
  }));

  $('rows').replaceChildren(...v.rows.map((r) => {
    const tr = el('tr', '', [r.count !== null && 'done', r.busy && 'busy'].filter(Boolean).join(' '));
    tr.append(el('td', r.name), el('td', r.id), el('td', r.count ?? '—', 'num count'), el('td', r.status, 'num'));
    return tr;
  }));
}

$('zh').onclick = () => invoke('set_lang', { zh: true });
$('en').onclick = () => invoke('set_lang', { zh: false });
$('action').onclick = () => invoke('toggle');
$('copy').onclick = () => invoke('copy_json');
$('save').onclick = () => invoke('save_json');
$('folder').onclick = () => invoke('open_folder');
document.addEventListener('contextmenu', (e) => e.preventDefault());

listen('view', (e) => render(e.payload)).then(() => invoke('state')).then(render);
