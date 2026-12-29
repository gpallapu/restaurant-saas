import { api, apiBlob } from './api.js';
import { el, money, toast, badge } from './ui.js';

export async function loadOrders(box, isAdmin) {
  box.replaceChildren(el('p', { class: 'muted' }, 'Loading orders...'));
  const r = await api('GET', '/api/orders');
  if (box.dataset.view !== 'orders') return;
  box.replaceChildren();
  if (!r.ok) return box.append(el('p', { class: 'bad' }, `Orders could not be loaded (${r.status || 'no connection'}).`));
  if (r.data.length === 0) {
    return box.append(el('p', { class: 'muted' }, isAdmin ? 'No orders yet.' : 'You have not placed an order yet. Add a dish from the menu.'));
  }
  const reload = () => loadOrders(box, isAdmin);
  const list = el('div', { class: 'stack' });
  const draw = status => list.replaceChildren(
    ...r.data.filter(o => !status || o.status === status).map(o => orderCard(o, isAdmin, reload)));
  if (isAdmin) {
    const count = s => r.data.filter(o => o.status === s).length;
    box.append(
      el('p', { class: 'muted' }, `${count('PENDING')} waiting for payment, ${count('PAID')} paid, ${count('CANCELLED')} cancelled`),
      el('select', { 'aria-label': 'Filter by status', onchange: e => draw(e.target.value) },
        ...[['', 'All orders'], ['PENDING', 'Waiting for payment'], ['PAID', 'Paid'], ['CANCELLED', 'Cancelled']]
          .map(([value, text]) => el('option', { value }, text))));
  }
  box.append(list);
  draw('');
}

function orderCard(o, isAdmin, reload) {
  const details = el('div', { class: 'stack', hidden: '' });
  let loaded = false;
  const toggleDetails = async () => {
    if (!details.hidden) { details.hidden = true; return; }
    if (!loaded) {
      const r = await api('GET', `/api/orders/${o.orderId}`);
      if (!r.ok) return toast('The order details could not be loaded.', 'bad');
      details.replaceChildren(...r.data.lines.map(l => el('div', { class: 'row' },
        el('span', {}, `${l.quantity} x ${l.name}`), el('span', { class: 'muted' }, money(l.unitPrice * l.quantity)))));
      loaded = true;
    }
    details.hidden = false;
  };
  return el('article', { class: 'card' },
    el('div', { class: 'row' }, el('strong', {}, `Order #${o.orderId}`), badge(o.status), el('strong', {}, money(o.total))),
    el('div', { class: 'actions' },
      el('button', { onclick: toggleDetails }, 'Details'),
      o.status === 'PENDING' && !isAdmin ? el('button', { class: 'primary', onclick: () => pay(o.orderId, reload) }, 'Pay now') : null,
      o.status === 'PENDING' ? el('button', { onclick: () => cancel(o.orderId, reload) }, 'Cancel order') : null,
      o.status === 'PAID' ? el('button', { onclick: () => receipt(o.orderId) }, 'Receipt') : null),
    details);
}

async function cancel(orderId, reload) {
  if (!globalThis.confirm(`Cancel order #${orderId}? Its dishes go back on sale.`)) return;
  const r = await api('POST', `/api/orders/${orderId}/cancel`);
  toast(r.ok ? `Order #${orderId} cancelled.` : 'This order can no longer be cancelled.', r.ok ? 'ok' : 'bad');
  reload();
}

async function pay(orderId, reload) {
  const s = await api('POST', `/api/orders/${orderId}/payments`);
  if (!s.ok) {
    return toast(s.status === 409 ? 'This order can no longer be paid.' : `The payment could not be started (${s.status || 'no connection'}).`, 'bad');
  }
  const p = s.data;
  if (p.provider === 'FAKE') {                       // practice mode: no real payment window
    const f = await api('POST', `/api/dev/fake-checkout/${p.providerOrderId}`);
    if (f.ok) await confirmPayment(p.paymentId, f.data.providerPaymentId, f.data.signature, reload);
    return;
  }
  try { await loadCheckoutScript(); } catch { return toast('The payment window could not be loaded. Check your connection.', 'bad'); }
  new Razorpay({
    key: p.publicKey, amount: p.amountMinor, currency: p.currency, order_id: p.providerOrderId,
    name: 'Restaurant', description: `Order #${orderId}`,
    handler: resp => confirmPayment(p.paymentId, resp.razorpay_payment_id, resp.razorpay_signature, reload),
    modal: { ondismiss: () => toast('The payment window was closed. Press Pay now to try again.') },
  }).open();
}

function loadCheckoutScript() {
  if (window.Razorpay) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const s = document.createElement('script');
    s.src = 'https://checkout.razorpay.com/v1/checkout.js';
    s.onload = resolve;
    s.onerror = reject;
    document.head.appendChild(s);
  });
}

async function confirmPayment(paymentId, providerPaymentId, signature, reload) {
  const r = await api('POST', `/api/payments/${paymentId}/confirm`, { providerPaymentId, signature });
  const paid = r.ok && r.data.status === 'CAPTURED';
  toast(paid ? 'Payment received. Your order is paid.'
             : r.ok ? `The payment status is ${r.data.status}.` : `The payment could not be confirmed (${r.status || 'no connection'}).`,
        paid ? 'ok' : 'bad');
  reload();
}

async function receipt(orderId) {
  const w = window.open('', '_blank');               // opened first, so the browser does not block it
  if (!w) return toast('Allow pop-ups for this page to see the receipt.', 'bad');
  const r = await apiBlob(`/api/orders/${orderId}/receipt`);
  if (!r.ok) { w.close(); return toast('No receipt is available for this order.', 'bad'); }
  w.location = URL.createObjectURL(r.blob);
}
