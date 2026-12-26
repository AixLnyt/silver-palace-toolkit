const { invoke } = window.__TAURI__.core;
const { listen } = window.__TAURI__.event;
const $ = (id) => document.getElementById(id);

function el(tag, text, className) {
  const e = document.createElement(tag);
  e.textContent = text;
  if (className) e.className = className;
  return e;
}

// 按鈕完成後暫時顯示的文字
const done = {};
let last;

async function flash(id, command, zh, en) {
  if (!(await invoke(command))) return;
  clearTimeout(done[id]?.timer);
  done[id] = { zh, en, timer: setTimeout(() => { delete done[id]; render(last); }, 3000) };
  render(last);
}

// 排隊輸送帶：每個卡池固定一個方塊，只改位置，移動交給 CSS transition
const blocks = new Map();

function makeBlock(id) {
  const g = document.createElementNS('http://www.w3.org/2000/svg', 'g');
  g.innerHTML = '<path class="left" d="M-24 0L0 12v10L-24 10z"/><path class="right" d="M24 0L0 12v10l24-12z"/>'
    + '<path class="top" d="M0-12L24 0 0 12-24 0z"/>'
    + '<g class="tag"><rect x="-27" y="-36" width="54" height="18"/><text y="-23"></text></g>';
  $('blocks').append(g);
  blocks.set(id, g);
  return g;
}

function drawBelt(v) {
  const done = v.rows.filter((r) => r.count !== null && !r.busy).map((r) => r.id);
  for (const r of v.rows) {
    const g = blocks.get(r.id) ?? makeBlock(r.id);
    g.querySelector('text').textContent = v.zh ? r.name : r.id;
    let state = 'gone', x = 20, y = 92;
    const slot = v.queue.indexOf(r.id);
    if (v.active === r.id) {
      state = 'active';
      x = 270 + v.frac * 200;
    } else if (slot >= 0) {
      state = 'wait';
      x = 200 - slot * 56;
    } else if (done.includes(r.id)) {
      state = 'done';
      x = 600;
      y = 92 - done.indexOf(r.id) * 11;
    }
    g.setAttribute('class', 'block ' + state);
    g.style.transform = `translate(${x}px, ${y}px)`;
  }
  $('anim').hidden = !v.rows.some((r) => r.busy || r.count !== null);
}

function render(v) {
  last = v;
  const t = v.text;
  for (const id of ['status', 'action', 'note', 'sec', 'th_pool', 'th_id', 'th_count', 'th_status', 'folder', 'copy', 'save']) {
    $(id).textContent = t[id];
  }
  for (const [id, d] of Object.entries(done)) $(id).textContent = v.zh ? d.zh : d.en;
  drawBelt(v);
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
$('copy').onclick = () => flash('copy', 'copy_json', '已複製', 'Copied');
$('save').onclick = () => flash('save', 'save_json', '已儲存', 'Saved');
$('folder').onclick = () => invoke('open_folder');
// 用滑鼠點完就移除焦點，避免留下紅框；鍵盤操作時仍保留
document.addEventListener('click', (e) => { if (e.detail > 0) e.target.closest('button')?.blur(); });
document.addEventListener('contextmenu', (e) => e.preventDefault());

listen('view', (e) => render(e.payload)).then(() => invoke('state')).then(render);
