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
  // 與輸送帶同一個斜角（右上方向），方塊才不會看起來歪掉
  g.innerHTML = '<path class="left" d="M-24 10H16V22H-24Z"/><path class="right" d="M16 10l12-9v12l-12 9z"/>'
    + '<path class="top" d="M-24 10l12-9h40l-12 9z"/>'
    + '<g class="tag"><rect x="-25" y="-21" width="54" height="18"/><text x="2" y="-8"></text></g>';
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
      x = 200 - slot * 60;
    } else if (done.includes(r.id)) {
      state = 'done';
      x = 600;
      y = 92 - done.indexOf(r.id) * 12;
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
