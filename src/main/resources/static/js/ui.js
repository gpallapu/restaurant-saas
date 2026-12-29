// Small helpers for building the page safely.

// el('p', { class: 'muted' }, 'Hello')  creates <p class="muted">Hello</p>.
// Strings are added as TEXT, never as HTML, so a dish named "<script>" cannot run anything.
export function el(tag, props = {}, ...kids) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(props)) {
    if (key.startsWith('on')) node.addEventListener(key.slice(2), value);   // onclick -> click
    else if (key === 'class') node.className = value;
    else node.setAttribute(key, value);
  }
  node.append(...kids.filter(k => k != null && k !== false));
  return node;
}

export const money = v => new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' }).format(v);

let timer;
export function toast(text, kind = 'ok') {
  const box = document.getElementById('toast');
  box.textContent = text;
  box.className = kind;
  box.hidden = false;
  clearTimeout(timer);
  timer = setTimeout(() => { box.hidden = true; }, kind === 'bad' ? 6000 : 4000);
}

// Lets one screen ask the app to switch tab without importing app.js
export const navigate = tab => document.dispatchEvent(new CustomEvent('navigate', { detail: tab }));

export const badge = status =>
  el('span', { class: 'badge s-' + status.toLowerCase() }, status.charAt(0) + status.slice(1).toLowerCase());
