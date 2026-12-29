import { api } from './api.js';
import { el, money, toast, navigate } from './ui.js';

// The cart id is remembered for this browser tab; the server owns the cart itself
const getCartId = () => sessionStorage.getItem('cartId');
const setCartId = id => sessionStorage.setItem('cartId', id);
const clearCartId = () => sessionStorage.removeItem('cartId');
const changed = () => document.dispatchEvent(new CustomEvent('cartchanged'));   // tells the app to refresh the Cart label

// The current cart, or null when there is none (never created, or already checked out)
async function fetchCart() {
  // 1. the cart this tab already knows about
  if (getCartId()) {
    const r = await api('GET', `/api/carts/${getCartId()}`);
    if (r.ok) return r.data;
    clearCartId();
  }
  // 2. otherwise ask the server for this customer's open cart (after a log out and log in, or in a new tab)
  const c = await api('GET', '/api/carts/current');
  if (c.ok) { setCartId(c.data.cartId); return c.data; }
  return null;
}

// How many dishes are waiting in the cart (shown on the Cart tab)
export async function cartCount() {
  const cart = await fetchCart();
  return cart ? cart.lines.reduce((n, l) => n + l.quantity, 0) : 0;
}

export async function addToCart(itemId, name) {
  const cart = await fetchCart();
  if (!cart) {
    const c = await api('POST', '/api/carts');
    if (!c.ok) return toast('Could not start a cart. Please try again.', 'bad');
    setCartId(c.data.cartId);
  }
  const existing = cart?.lines.find(l => l.menuItemId === itemId)?.quantity ?? 0;
  const r = await api('PUT', `/api/carts/${getCartId()}/items/${itemId}`, { quantity: existing + 1 });
  toast(r.ok ? `${name} added to your cart` : `${name} is no longer available.`, r.ok ? 'ok' : 'bad');
  changed();
}

async function setQuantity(itemId, quantity) {        // a quantity below 1 removes the line
  const url = `/api/carts/${getCartId()}/items/${itemId}`;
  const r = quantity < 1 ? await api('DELETE', url) : await api('PUT', url, { quantity });
  if (!r.ok) toast('The cart could not be updated.', 'bad');
  changed();
}

export async function loadCart(box) {
  box.replaceChildren(el('p', { class: 'muted' }, 'Loading your cart...'));
  const cart = await fetchCart();
  if (box.dataset.view !== 'cart') return;
  box.replaceChildren();
  if (!cart || cart.lines.length === 0) {
    return box.append(el('div', { class: 'card stack' },
      el('p', { class: 'muted' }, 'Your cart is empty.'),
      el('div', {}, el('button', { class: 'primary', onclick: () => navigate('menu') }, 'Browse the menu'))));
  }
  const refresh = () => loadCart(box);
  const change = (id, qty) => async () => { await setQuantity(id, qty); refresh(); };
  const blocked = cart.lines.some(l => !l.available);

  const line = l => el('div', { class: 'line' },
    el('div', {}, el('strong', {}, l.name), ' ', l.available ? null : el('span', { class: 'badge bad' }, 'No longer available')),
    el('div', { class: 'qty' },
      el('button', { 'aria-label': 'Fewer', onclick: change(l.menuItemId, l.quantity - 1) }, '-'),
      el('span', {}, String(l.quantity)),
      el('button', { 'aria-label': 'More', onclick: change(l.menuItemId, l.quantity + 1) }, '+')),
    el('div', { class: 'amount' }, money(l.lineTotal)));

  const placeBtn = el('button', { class: 'primary', ...(blocked ? { disabled: '' } : {}), onclick: () => placeOrder(placeBtn) }, 'Place order');
  box.append(el('section', { class: 'card' },
    el('h2', {}, 'Review your order'),
    ...cart.lines.map(line),
    el('div', { class: 'total' }, el('span', {}, 'Total'), el('strong', {}, money(cart.total))),
    blocked ? el('p', { class: 'bad' }, 'Remove the unavailable dishes to continue.')
            : el('p', { class: 'muted' }, 'Your dishes are held for about 15 minutes after you place the order, so you can pay.'),
    placeBtn));
}

async function placeOrder(btn) {
  btn.disabled = true;
  const r = await api('POST', `/api/carts/${getCartId()}/checkout`);
  if (r.status === 404) {                       // the cart was already ordered or changed in another window
    clearCartId();
    changed();
    toast('This cart was already ordered in another window. Showing the latest.', 'bad');
    return navigate('cart');
  }
  if (!r.ok) {
    btn.disabled = false;
    return toast(r.status === 409 ? 'A dish is unavailable or there is not enough stock. Reduce the quantity or remove it.'
                                  : `The order could not be placed (${r.status || 'no connection'}).`, 'bad');
  }
  clearCartId();
  changed();
  toast(`Order #${r.data.orderId} placed. Pay to confirm it.`);
  navigate('orders');
}
