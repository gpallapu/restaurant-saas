import { api, claims, setToken, clearToken, onUnauthorized } from './api.js';
import { el, toast } from './ui.js';
import { loadMenu } from './menu.js';
import { loadCart, cartCount } from './cart.js';
import { loadOrders } from './orders.js';
import { loadDishes } from './admin.js';

const $ = id => document.getElementById(id);

const TABS = {
  CUSTOMER: [['menu', 'Menu'], ['cart', 'Cart'], ['orders', 'My orders']],
  RESTAURANT_ADMIN: [['dishes', 'Dishes and stock'], ['orders', 'All orders']],
};
const VIEWS = { menu: loadMenu, cart: loadCart, orders: loadOrders, dishes: loadDishes };
const home = role => (role === 'RESTAURANT_ADMIN' ? 'dishes' : 'menu');
let current = 'menu';
let me = null;                                   // the restaurant and user details from /api/me

async function loadMe() {
  const r = await api('GET', '/api/me');
  me = r.ok ? r.data : null;
  const name = me?.restaurantName || 'Restaurant';
  $('brand').textContent = name;
  document.title = name;
}

/* ---------- what is on the screen ---------- */
async function render() {
  const c = claims();
  $('authView').hidden = !!c;
  $('appView').hidden = !c;
  $('logoutBtn').hidden = !c;
  $('who').textContent = c ? `${c.email} (${c.role === 'RESTAURANT_ADMIN' ? 'admin' : 'customer'})` : '';
  if (!c) { me = null; $('brand').textContent = 'Restaurant'; document.title = 'Restaurant'; return; }
  if (!me) await loadMe();
  if (!claims()) return;                         // the session ended while the details were loading
  if (!TABS[c.role].some(([id]) => id === current)) current = home(c.role);
  $('nav').replaceChildren(...TABS[c.role].map(([id, label]) =>
    el('button', { id: 'tab-' + id, class: id === current ? 'active' : '', onclick: () => { current = id; render(); } }, label)));
  updateCartLabel(c);
  const box = $('content');
  box.replaceChildren();
  box.dataset.view = current;
  VIEWS[current](box, c.role === 'RESTAURANT_ADMIN', me);
}

// Shows how many dishes are waiting in the cart on the Cart tab
async function updateCartLabel(c = claims()) {
  if (!c || c.role !== 'CUSTOMER') return;
  const n = await cartCount();
  const tab = $('tab-cart');
  if (tab) tab.textContent = n > 0 ? `Cart (${n})` : 'Cart';
}
document.addEventListener('cartchanged', () => updateCartLabel());

/* ---------- log in and register ---------- */
async function login(slug, email, password) {
  const r = await api('POST', '/api/auth/login', { tenantSlug: slug, email, password });
  if (!r.ok) return toast(r.status === 429 ? 'Too many attempts. Wait a minute and try again.'
                                           : 'Login failed. Check the restaurant, email and password.', 'bad');
  setToken(r.data.token);
  const role = claims().role;
  current = home(role);
  if (role === 'CUSTOMER') {                     // a cart left from an earlier visit is shown straight away
    const n = await cartCount();
    if (n > 0) { current = 'cart'; toast(`Welcome back. You have ${n} item${n === 1 ? '' : 's'} in your cart.`); }
  }
  render();
}
const registerError = status => ({
  409: 'That email or restaurant is already registered.',
  404: 'Restaurant not found. Check the restaurant name in the link.',
  400: 'Please check the fields. The password needs at least 8 characters.',
  429: 'Too many attempts. Wait a minute and try again.',
}[status] || `Registration failed (${status || 'no connection'}).`);

// Reads every field of a form into an object: { slug: '...', email: '...', password: '...' }
const fields = id => Object.fromEntries(new FormData($(id)));

$('loginForm').addEventListener('submit', e => {
  e.preventDefault();                            // stop the browser's own form submit
  const f = fields('loginForm');
  login(f.slug.trim(), f.email.trim(), f.password);
});
$('customerForm').addEventListener('submit', async e => {
  e.preventDefault();
  const f = fields('customerForm');
  const r = await api('POST', '/api/auth/register-customer',
    { tenantSlug: f.slug.trim(), email: f.email.trim(), password: f.password });
  if (!r.ok) return toast(registerError(r.status), 'bad');
  await login(f.slug.trim(), f.email.trim(), f.password);
});
$('restaurantForm').addEventListener('submit', async e => {
  e.preventDefault();
  const f = fields('restaurantForm');
  const r = await api('POST', '/api/auth/register-restaurant',
    { restaurantName: f.name.trim(), email: f.email.trim(), password: f.password });
  if (!r.ok) return toast(registerError(r.status), 'bad');
  await login(r.data.tenantSlug, f.email.trim(), f.password);
});

// The three tabs on the login card
$('authTabs').addEventListener('click', e => {
  const id = e.target.dataset.form;
  if (!id) return;
  for (const form of ['loginForm', 'customerForm', 'restaurantForm']) $(form).hidden = form !== id;
  for (const b of $('authTabs').children) b.classList.toggle('active', b === e.target);
});

document.addEventListener('navigate', e => { current = e.detail; render(); });   // sent by ui.js navigate()

$('logoutBtn').onclick = () => { clearToken(); render(); toast('Logged out'); };
onUnauthorized(() => { clearToken(); render(); toast('Your session expired. Please log in again.', 'bad'); });

// A restaurant link such as /?r=bistro-five fills in the restaurant for the visitor
const slug = new URLSearchParams(location.search).get('r');
if (slug) { $('loginForm').elements.slug.value = slug; $('customerForm').elements.slug.value = slug; }

// When you come back to this tab, show the latest data (another window may have changed it).
// The dish editor is left alone so that unsaved edits are not wiped.
document.addEventListener('visibilitychange', () => {
  if (!document.hidden && claims() && current !== 'dishes') render();
});

render();
