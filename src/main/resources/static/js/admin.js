import { api } from './api.js';
import { el, toast } from './ui.js';

const label = (text, input) => el('label', {}, text, input);

export async function loadDishes(box, isAdmin, me) {
  box.replaceChildren(el('p', { class: 'muted' }, 'Loading dishes...'));
  // Two independent calls, started together
  const [menu, stock] = await Promise.all([api('GET', '/api/menu?includeUnavailable=true'), api('GET', '/api/inventory')]);
  if (box.dataset.view !== 'dishes') return;
  box.replaceChildren();
  if (!menu.ok || !stock.ok) return box.append(el('p', { class: 'bad' }, 'The dishes could not be loaded. Please try again.'));
  const stockOf = new Map(stock.data.map(s => [s.menuItemId, s.quantity]));
  const reload = () => loadDishes(box);
  box.append(el('div', { class: 'stack' }, linkCard(me), addForm(reload), ...menu.data.map(m => dishCard(m, stockOf.get(m.id), reload))));
}

function addForm(reload) {
  const form = el('form', { class: 'card form-row' },
    label('Name', el('input', { name: 'name', required: '', maxlength: '120' })),
    label('Description', el('input', { name: 'description', maxlength: '500' })),
    label('Price', el('input', { name: 'price', type: 'number', step: '0.01', min: '0', required: '' })),
    label('Starting stock', el('input', { name: 'stock', type: 'number', min: '0' })),
    el('button', { class: 'primary' }, 'Add dish'));
  form.addEventListener('submit', async e => {
    e.preventDefault();
    const v = Object.fromEntries(new FormData(form));
    const r = await api('POST', '/api/menu', { name: v.name.trim(), description: v.description.trim(), price: Number(v.price) });
    if (!r.ok) return toast('The dish could not be added. It needs a name and a price of 0 or more.', 'bad');
    if (v.stock !== '') await api('PUT', `/api/inventory/${r.data.id}`, { quantity: Number(v.stock) });
    toast(`${v.name.trim()} added`);
    reload();
  });
  return form;
}

function dishCard(m, stock, reload) {
  const name = el('input', { value: m.name, maxlength: '120' });
  const desc = el('input', { value: m.description || '', maxlength: '500' });
  const price = el('input', { type: 'number', step: '0.01', min: '0', value: m.price });
  const qty = el('input', { type: 'number', min: '0', value: stock ?? '', placeholder: 'not set' });

  const save = async () => {
    const u = await api('PUT', `/api/menu/${m.id}`, { name: name.value.trim(), description: desc.value.trim(), price: Number(price.value) });
    if (!u.ok) return toast('The dish could not be saved. Check the name and price.', 'bad');
    if (qty.value !== '') {
      const s = await api('PUT', `/api/inventory/${m.id}`, { quantity: Number(qty.value) });
      if (!s.ok) return toast('The stock could not be saved.', 'bad');
    }
    toast(`${name.value.trim()} saved`);
    reload();
  };
  const toggle = async () => {
    const r = m.available ? await api('DELETE', `/api/menu/${m.id}`) : await api('POST', `/api/menu/${m.id}/restore`);
    if (!r.ok) return toast('The menu could not be changed.', 'bad');
    toast(m.available ? `${m.name} is hidden from customers` : `${m.name} is on the menu again`);
    reload();
  };
  return el('article', { class: 'card' + (m.available ? '' : ' off') },
    el('div', { class: 'form-row' }, label('Name', name), label('Description', desc), label('Price', price), label('Stock', qty)),
    el('div', { class: 'actions' },
      el('button', { class: 'primary', onclick: save }, 'Save changes'),
      el('button', { onclick: toggle }, m.available ? 'Hide from menu' : 'Show on menu'),
      m.available ? null : el('span', { class: 'badge bad' }, 'Hidden from customers')));
}

// The link an owner shares with customers: it opens the sign-up form with the restaurant filled in
function linkCard(me) {
  if (!me) return null;
  const link = `${location.origin}/?r=${me.restaurantSlug}`;
  return el('section', { class: 'card row' },
    el('div', {}, el('strong', {}, 'Your customer link'), el('p', { class: 'muted' }, link)),
    el('button', { onclick: async () => { await navigator.clipboard.writeText(link); toast('Link copied'); } }, 'Copy link'));
}
