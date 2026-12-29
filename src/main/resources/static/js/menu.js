import { api } from './api.js';
import { addToCart } from './cart.js';
import { el, money } from './ui.js';

export async function loadMenu(box) {
  box.replaceChildren(el('p', { class: 'muted' }, 'Loading the menu...'));
  const r = await api('GET', '/api/menu');
  if (box.dataset.view !== 'menu') return;          // the user already moved to another tab
  box.replaceChildren();
  if (!r.ok) return box.append(el('p', { class: 'bad' }, `The menu could not be loaded (${r.status || 'no connection'}).`));
  if (r.data.length === 0) return box.append(el('p', { class: 'muted' }, 'Nothing is on the menu right now.'));
  box.append(el('div', { class: 'grid' }, ...r.data.map(card)));
}

const card = m => el('article', { class: 'card dish' },
  el('h3', {}, m.name),
  el('p', { class: 'muted' }, m.description || ''),
  el('div', { class: 'row' },
    el('strong', {}, money(m.price)),
    el('button', { class: 'primary', onclick: () => addToCart(m.id, m.name) }, 'Add to cart')));
