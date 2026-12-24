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
    seller: sale.sellerUsername || '',
    items: (sale.items || []).map((i) => ({
      name: i.productName, quantity: i.quantity, unitPrice: i.unitPrice,
      // The promotion the line was sold with and the normal price it replaced (null when it had none).
      promotionName: i.promotionName ?? null, regularUnitPrice: i.regularUnitPrice ?? null,
    })),
    discount: Number(sale.discountAmount) || 0,
    ...(sale.voucherName && { voucherName: sale.voucherName }),
    total: sale.totalAmount,
    payments,
    received: Number(sale.cashReceived) || 0,
    change: Number(sale.cashChange) || 0,
    onCredit: sale.paymentMethod === 'CREDIT',
    voided: Boolean(sale.voided),
  };
}

export const escapeHtml = (value) =>
  String(value ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);

export const money = (value) => `$${Number(value || 0).toLocaleString('es-CO')}`;

// `@page { margin: 0 }` quita el encabezado y pie que el navegador agrega (fecha, "about:blank", "1/1"); el papel es
// el rollo de 80 mm de la impresora térmica y su largo lo decide el contenido.
export const TICKET_CSS = `
@page{size:80mm auto;margin:0}
*{box-sizing:border-box}
body{font:13px/1.35 "Courier New",monospace;color:#000;width:80mm;margin:0;padding:4mm 4mm 8mm}
h1{font-size:17px;text-align:center;margin:0 0 3px;text-transform:uppercase}
h2{font-size:14px;text-align:center;margin:0 0 4px;text-transform:uppercase}
table{width:100%;border-collapse:collapse}
td{padding:1.5px 0;vertical-align:top}
.r{text-align:right;white-space:nowrap;padding-left:6px}
.c{text-align:center}
.s{font-size:12px}
.logo{display:block;margin:0 auto 6px;max-width:50mm;max-height:22mm;filter:grayscale(1) contrast(1.6)}
.total td{font-size:16px;font-weight:bold;padding:4px 0}
.grand{font-size:24px;font-weight:bold;text-align:center;margin:2px 0}
.sec{font-weight:bold;text-align:center;margin:2px 0 4px}
.item td:first-child{font-weight:bold}
.thanks{text-align:center;margin-top:8px}
.legal{text-align:justify;font-size:10px;line-height:1.25;white-space:pre-wrap;margin-top:4px}
hr{border:0;border-top:1px dashed #000;margin:6px 0}`;

/** Encabezado del local (logo, nombre, NIT, dirección, teléfono); las líneas sin dato se omiten. */
export function storeHeaderHtml(store) {
  return [
    store?.logoUrl && `<img class="logo" src="${escapeHtml(store.logoUrl)}" alt="">`,
    store?.businessName && `<h1>${escapeHtml(store.businessName)}</h1>`,
    store?.taxId && `<div class="c">NIT: ${escapeHtml(store.taxId)}</div>`,
    store?.address && `<div class="c s">${escapeHtml(store.address)}</div>`,
    store?.phone && `<div class="c s">Tel: ${escapeHtml(store.phone)}</div>`,
  ].filter(Boolean).join('');
}

/** Arma el HTML del tiquete. `store` es la identidad del local ({ businessName, taxId, address, phone, logoUrl }); las líneas sin dato se omiten. */
export function buildTicketHtml(sale, store) {
  const row = (label, value, cls = '') => `<tr class="${cls}"><td>${escapeHtml(label)}</td><td class="r">${value}</td></tr>`;
  const items = (sale.items || [])
    .map((i) => `<tr class="item"><td colspan="2">${escapeHtml(i.name)}</td></tr>`
      + `<tr class="s"><td>${escapeHtml(i.quantity)} x ${money(i.unitPrice)}</td><td class="r">${money(i.quantity * i.unitPrice)}</td></tr>`
      + (i.promotionName
        ? `<tr class="s"><td colspan="2">Promo: ${escapeHtml(i.promotionName)}${
          i.regularUnitPrice != null ? ` (normal ${money(i.regularUnitPrice)})` : ''}</td></tr>`
        : ''))
    .join('');
  const discount = Number(sale.discount) || 0;
  const subtotal = discount > 0 ? row('Subtotal', money(Number(sale.total) + discount)) + row(sale.voucherName || 'Descuento', `-${money(discount)}`) : '';
  const payments = (sale.payments || []).map((p) => row(p.label, money(p.amount))).join('');
  const received = sale.received > 0 ? row('Efectivo recibido', money(sale.received)) : '';
  const change = sale.change > 0 ? row('Cambio', money(sale.change)) : '';
  const credit = sale.onCredit ? '<tr><td colspan="2" class="c"><b>VENTA A FIADO</b></td></tr>' : '';
  const header = storeHeaderHtml(store);
  const info = [
    row('Factura', `<b>${escapeHtml(sale.number)}</b>`),
    sale.createdAt && row('Fecha', escapeHtml(formatDateTimeFull(sale.createdAt))),
    row('Cliente', escapeHtml(sale.customerName)),
  ].filter(Boolean).join('');
  const served = sale.seller ? `<div class="thanks">Atendido por: ${escapeHtml(sale.seller)}</div>` : '';
  // Pie configurable del local (p. ej. leyenda legal); sin él, el agradecimiento de siempre.
  const footerText = String(store?.ticketFooter ?? '').trim();
  const footer = footerText
    ? `<div class="legal">${escapeHtml(footerText)}</div>`
    : '<div class="thanks">¡Gracias por su compra!</div>';
  return `<!doctype html><html><head><meta charset="utf-8"><title>Tiquete ${escapeHtml(sale.number)}</title>
<style>${TICKET_CSS}</style></head>
<body>${header}<hr>${sale.voided ? '<h2>*** VENTA ANULADA ***</h2>' : ''}<h2>Tiquete de venta</h2><table>${info}</table><hr>
<div class="sec">DETALLE</div><table>${items}</table><hr>
<table>${subtotal}${row('TOTAL', money(sale.total), 'total')}</table>${sale.voucherName ? '<div class="sec">VENTA CON BONO APLICADO</div>' : ''}<hr>
<div class="sec">FORMA DE PAGO</div><table>${payments}${received}${change}${credit}</table>
<hr>${served}${footer}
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
  return printHtml(buildTicketHtml(sale, store));
}

/**
 * Imprime un documento HTML completo de 80 mm desde un marco oculto, con la misma espera del logo que el tiquete de
 * venta. Devuelve false si no se pudo preparar la impresión.
 */
export function printHtml(html) {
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
  win.document.write(html);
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
