import { formatDateTimeFull, paymentLabel } from './format';

/** Convierte una venta del historial (`SaleDto`) a la forma que imprime `printSaleTicket`. */
export function saleToTicket(sale) {
  const payments = sale.payments?.length
    ? sale.payments.map((p) => ({ label: paymentLabel(p.paymentMethod), amount: p.amount }))
    : sale.paymentMethod === 'CREDIT'
      ? []
      : [{ label: paymentLabel(sale.paymentMethod), amount: sale.totalAmount }];
  return {
    number: sale.invoiceNumber || `#${sale.id}`,
    createdAt: sale.createdAt,
    customerName: sale.customerName || 'Cliente General',
    cashier: sale.sellerUsername,
    items: (sale.items || []).map((i) => ({ name: i.productName, quantity: i.quantity, unitPrice: i.unitPrice })),
    discount: Number(sale.discountAmount) || 0,
    total: sale.totalAmount,
    payments,
    change: Number(sale.cashChange) || 0,
    onCredit: sale.paymentMethod === 'CREDIT',
  };
}

const escapeHtml = (value) =>
  String(value ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);

const money = (value) => `$${Number(value || 0).toLocaleString('es-CO')}`;

// `@page { margin: 0 }` quita el encabezado y pie que el navegador agrega (fecha, "about:blank", "1/1"); el papel es
// el rollo de 80 mm de la impresora térmica y su largo lo decide el contenido.
const TICKET_CSS = `
@page{size:80mm auto;margin:0}
*{box-sizing:border-box}
body{font:13px/1.35 "Courier New",monospace;color:#000;width:80mm;margin:0;padding:4mm 4mm 8mm}
h1{font-size:16px;text-align:center;margin:0 0 4px}
h2{font-size:14px;text-align:center;margin:6px 0 4px}
table{width:100%;border-collapse:collapse}
td{padding:2px 0;vertical-align:top}
.r{text-align:right;white-space:nowrap;padding-left:6px}
.c{text-align:center}
.logo{display:block;margin:0 auto 6px;max-width:50mm;max-height:22mm;filter:grayscale(1) contrast(1.6)}
.total td{font-size:15px;font-weight:bold;padding-top:4px}
.thanks{text-align:center;margin-top:8px}
hr{border:0;border-top:1px dashed #000;margin:6px 0}`;

/** Arma el HTML del tiquete. `store` es la identidad del local ({ businessName, taxId, logoUrl }); las líneas sin dato se omiten. */
export function buildTicketHtml(sale, store) {
  const rows = (sale.items || [])
    .map((i) => `<tr><td>${escapeHtml(i.quantity)} x ${escapeHtml(i.name)}</td><td class="r">${money(i.quantity * i.unitPrice)}</td></tr>`)
    .join('');
  const change = sale.change > 0 ? `<tr><td>Cambio</td><td class="r">${money(sale.change)}</td></tr>` : '';
  const credit = sale.onCredit ? '<tr><td colspan="2">Venta a fiado</td></tr>' : '';
  const discount = sale.discount > 0 ? `<tr><td>Descuento</td><td class="r">-${money(sale.discount)}</td></tr>` : '';
  const payments = (sale.payments || [])
    .map((p) => `<tr><td>${escapeHtml(p.label)}</td><td class="r">${money(p.amount)}</td></tr>`).join('');
  const header = [
    store?.logoUrl && `<img class="logo" src="${escapeHtml(store.logoUrl)}" alt="">`,
    store?.businessName && `<h1>${escapeHtml(store.businessName)}</h1>`,
    store?.taxId && `<div class="c">NIT: ${escapeHtml(store.taxId)}</div>`,
  ].filter(Boolean).join('');
  const date = sale.createdAt ? `<div>Fecha: ${escapeHtml(formatDateTimeFull(sale.createdAt))}</div>` : '';
  const cashier = sale.cashier ? `<div>Atendió: ${escapeHtml(sale.cashier)}</div>` : '';
  return `<!doctype html><html><head><meta charset="utf-8"><title>Tiquete ${escapeHtml(sale.number)}</title>
<style>${TICKET_CSS}</style></head>
<body>${header}<h2>Venta ${escapeHtml(sale.number)}</h2>${date}<div>Cliente: ${escapeHtml(sale.customerName)}</div>${cashier}<hr>
<table>${rows}</table><hr>
<table>${discount}<tr class="total"><td>Total</td><td class="r">${money(sale.total)}</td></tr>${payments}${change}${credit}</table>
<div class="thanks">¡Gracias por su compra!</div>
</body></html>`;
}

/**
 * Imprime el tiquete de una venta (formato angosto de 80 mm) desde un marco oculto de la misma página: no abre
 * ventanas, así que el navegador no lo bloquea aunque se llame sin un clic (impresión automática al vender).
 * Si hay logo espera a que cargue antes de imprimir (si no, saldría en blanco). Con la impresora térmica como
 * predeterminada y Chrome abierto con `--kiosk-printing`, sale sin preguntar.
 * Devuelve false si no se pudo preparar la impresión.
 */
export function printSaleTicket(sale, store) {
  const frame = document.createElement('iframe');
  frame.setAttribute('aria-hidden', 'true');
  frame.style.cssText = 'position:fixed;right:0;bottom:0;width:0;height:0;border:0;visibility:hidden';
  document.body.appendChild(frame);
  const win = frame.contentWindow;
  if (!win) {
    frame.remove();
    return false;
  }
  win.document.open();
  win.document.write(buildTicketHtml(sale, store));
  win.document.close();

  const printNow = () => {
    win.focus();
    win.print();
    setTimeout(() => frame.remove(), 1000);
  };
  const logo = win.document.images?.[0];
  if (!logo || logo.complete) {
    printNow();
  } else {
    let done = false;
    const once = () => { if (!done) { done = true; printNow(); } };
    logo.onload = once;
    logo.onerror = once;
    setTimeout(once, 3000); // un logo que no responde no debe dejar el tiquete sin salir
  }
  return true;
}
