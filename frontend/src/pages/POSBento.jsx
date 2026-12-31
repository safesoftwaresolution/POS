import React, { useState, useEffect, useMemo, useRef, useCallback, lazy, Suspense } from 'react';
import { ShoppingCart } from 'lucide-react';
import { getPosCatalogApi, setProductPinApi } from '../services/productsApi';
import { getServicesApi } from '../services/servicesApi';
import { getPosCombosApi } from '../services/combosApi';
import { getCustomerApi, getCustomersApi } from '../services/customersApi';
import { createSaleApi } from '../services/salesApi';
import { getCashAccessApi, getCurrentCashSessionApi } from '../services/cashRegisterApi';
import OpenCashModal from '../components/cash/OpenCashModal';
import { getBillingSummaryApi, getSaleInvoiceApi } from '../services/billingApi';
import { getPosSettingsApi } from '../services/settingsApi';
import { getPosProductPromotionsApi, getPosPromotionsApi } from '../services/promotionsApi';
import { chooseOffer, linePrice, promotedQuantity, splitLine, syncLinePromotions } from '../utils/productPromotions';
import CheckoutModal, { SaleResultModal } from '../components/pos/CheckoutModal';
import ScanToasts from '../components/pos/ScanToasts';
import ProductCatalog from '../components/pos/ProductCatalog';
import VoiceAssistantBar from '../components/pos/VoiceAssistantBar';
import AgentConfirmation from '../components/pos/AgentConfirmation';
import CartPanel from '../components/pos/CartPanel';
import HoldTicketModal from '../components/pos/HoldTicketModal';
import QuickCustomerModal from '../components/pos/QuickCustomerModal';
import CashSessionBar from '../components/pos/CashSessionBar';
// zxing pesa ~480 kB: solo se descarga al abrir la cámara.
const LazyBarcodeScanner = lazy(() => import('../components/scanner/BarcodeScanner'));
function BarcodeScanner(props) {
  return <Suspense fallback={null}><LazyBarcodeScanner {...props} /></Suspense>;
}
import { getCategoriesApi } from '../services/categoriesApi';
import { getParameterValuesApi } from '../services/parametersApi';
import { newIdempotencyKey } from '../services/http';
import useModal from '../hooks/useModal';
import useLoad from '../hooks/useLoad';
import useVoiceAgent from '../hooks/useVoiceAgent';
import useAuth from '../hooks/useAuth';
import useDebouncedValue from '../hooks/useDebouncedValue';
import useSessionState from '../hooks/useSessionState';
import useHeldTickets from '../hooks/useHeldTickets';
import { heldTicketLabel } from '../utils/heldTickets';
import asList from '../utils/asList';
import { applyAgentTicket, ticketSignature } from '../utils/agentTicket';
import { ITEM_PRODUCT, ITEM_SERVICE, cartKey, isCombo, isService, presentationLine, productKey, toSaleLines, unitsPerLine } from '../utils/cartItem';
import { defaultCreditDueDate, isGeneralCustomer } from '../utils/credit';
import { repriceCart, ticketTotal } from '../utils/cartPricing';
import { checkoutAmounts } from '../utils/checkout';
import { isVoucher, appliedPromotion } from '../utils/promotions';
import { permissionsFor } from '../hooks/usePermissions';
import { comboShortage, stockOf, stockShortages, unitsInCart } from '../utils/stockCheck';
import { COMBOS_CATEGORY, catalogEntries, comboCatalogItem, findByCode, withComboStock } from '../utils/posCatalog';
import reuseUnchanged from '../utils/reuseUnchanged';
import applyStockEvent from '../utils/applyStockEvent';
import { canIssueElectronicInvoice } from '../utils/documentQuota';
import useStockStream from '../hooks/useStockStream';
import { getVoiceAvailabilityApi } from '../services/voiceSalesApi';

export default function POSBento() {
  const { notify, confirm } = useModal();
  // Stock y precios se refrescan solos sin tocar el carrito ni el cliente elegido.
  // El catálogo del POS junta productos, servicios y combos vendibles; un fallo al listar servicios o combos no frena la
  // venta de productos.
  const { data: productsList, loading: productsLoading, reload: reloadProducts, setData: setProductsList } = useLoad(
    async (previous) => {
      const [products, services, combos] = await Promise.all([
        asList(getPosCatalogApi()),
        asList(getServicesApi()).catch(() => []),
        asList(getPosCombosApi()).catch(() => []),
      ]);
      // Los ítems que no cambiaron conservan su objeto, así sus tarjetas no se vuelven a dibujar en cada refresco.
      return reuseUnchanged(previous, [
        ...products.map((p) => ({ ...p, itemType: ITEM_PRODUCT })),
        ...services.map((s) => ({ ...s, itemType: ITEM_SERVICE })),
        ...combos.map(comboCatalogItem),
      ], cartKey);
    },
    [],
    { initial: [], autoRefresh: 30000 },
  );
  // Stock en vivo: cada venta, compra o devolución de cualquier terminal del local llega aquí y cambia solo ese ítem.
  const onStockEvent = useCallback((event) => setProductsList((current) => applyStockEvent(current, event)), [setProductsList]);
  const onStockResync = useCallback(() => reloadProducts(), [reloadProducts]);
  useStockStream(onStockEvent, onStockResync);
  // El servidor entrega una página de clientes: el cajero busca al que no esté en ella.
  const [customerQuery, setCustomerQuery] = useState('');
  const customerSearch = useDebouncedValue(customerQuery.trim(), 300);
  const { data: foundCustomers, reload: reloadCustomers, setData: setCustomersList } = useLoad(
    () => asList(getCustomersApi(customerSearch)),
    [customerSearch],
    { initial: [] },
  );
  // El cliente preseleccionado es siempre el general, nunca "el primero de la lista".
  const { data: generalCustomer, loading: customersLoading, reload: reloadGeneralCustomer } = useLoad(
    async () => (await asList(getCustomersApi('9999999999'))).find(isGeneralCustomer) ?? null,
    [],
    { initial: null },
  );
  const { data: catalog, loading: catalogLoading } = useLoad(
    async () => {
      // La preferencia de imágenes llega antes de dibujar la grilla: con ellas apagadas no se pide ninguna foto.
      const [cats, methods, posSettings, posPromotions, posProductPromotions] = await Promise.all([
        asList(getCategoriesApi()).catch(() => []),
        asList(getParameterValuesApi('PAYMENT_METHODS')).catch(() => []),
        getPosSettingsApi().catch(() => null),
        // Promotions are optional: if they cannot be read, the ticket simply offers none.
        getPosPromotionsApi().catch(() => null),
        // Fixed-price promotions of products and presentations valid today (none while the switch is off).
        getPosProductPromotionsApi().catch(() => []),
      ]);
      return { categories: ['Todos', ...cats.map((c) => c.name)], paymentMethods: methods.filter((m) => m.active), showImages: posSettings?.showProductImages !== false, sellerMaxDiscount: Number(posSettings?.maxSellerDiscountPercent) || 0, promotions: posPromotions?.enabled ? posPromotions.promotions ?? [] : [], productPromotions: Array.isArray(posProductPromotions) ? posProductPromotions : [] };
    },
    [],
    // Other terminals can switch promotions off while this ticket stays open; keep its offers current.
    { initial: { categories: ['Todos'], paymentMethods: [], showImages: false, promotions: [], productPromotions: [] }, autoRefresh: 30000 },
  );
  const user = useAuth()?.user;
  const role = user?.role;
  const { categories: categoriesList, paymentMethods, showImages, sellerMaxDiscount, promotions, productPromotions } = catalog;
  const maxDiscountPercent = permissionsFor(role).isStoreManager ? 100 : sellerMaxDiscount ?? 0;
  // Si no se puede saber, se asume que el local no factura: mejor no ofrecer una factura que no saldría.
  const { data: billing } = useLoad(
    () => getBillingSummaryApi().catch(() => null),
    [],
    { initial: null },
  );
  // Active invoicing alone is not enough: when the plan used up its yearly documents, no electronic invoice is sent.
  const dianAvailable = canIssueElectronicInvoice(billing);
  const loading = productsLoading || customersLoading || catalogLoading;
  const [selectedCategory, setSelectedCategory] = useState('Todos');
  const [selectedPaymentMethod, setSelectedPaymentMethod] = useState('CASH');
  const [searchQuery, setSearchQuery] = useState('');
  // El ticket sobrevive a una recarga: se guarda en la pestaña, por local y usuario.
  const storageKey = `pos:${user?.storeId ?? ''}:${user?.username ?? ''}`;
  const [cartLines, setCart] = useSessionState(`${storageKey}:cart`, []);
  // A chosen product promotion that ended (or was deleted) goes back to the normal price before anything is charged.
  const cart = useMemo(
    () => syncLinePromotions(repriceCart(cartLines, productsList), productPromotions),
    [cartLines, productsList, productPromotions],
  );
  // Pick the normal price or one of the line's promotions (`offer` null = normal price).
  const handleLinePromotion = useCallback((key, offer) => {
    setCart((prev) => prev.map((line) => (cartKey(line) === key ? chooseOffer(line, offer) : line)));
  }, [setCart]);
  const [heldTickets, setHeldTickets] = useHeldTickets(user);
  // Nombre del borrador que se está atendiendo: se propone de nuevo si vuelve a quedar en espera.
  const [ticketName, setTicketName] = useSessionState(`${storageKey}:name`, '');
  const [holding, setHolding] = useState(false);
  // Sin elección explícita se usa el cliente general; tras cada venta se vuelve a ese valor.
  const [customerChoice, setSelectedCustomer] = useState(null);
  const [newCustomerOpen, setNewCustomerOpen] = useState(false);
  const selectedCustomer = customerChoice ?? generalCustomer;
  const customersList = useMemo(() => {
    const byId = new Map();
    for (const customer of [generalCustomer, selectedCustomer, ...foundCustomers]) {
      if (customer && !byId.has(customer.id)) byId.set(customer.id, customer);
    }
    return [...byId.values()];
  }, [generalCustomer, selectedCustomer, foundCustomers]);

  const [issueDian, setIssueDian] = useState(false);
  const [creditDueDate, setCreditDueDate] = useState(defaultCreditDueDate);
  const [discountPercent, setDiscountPercent] = useState('');
  // Store promotion chosen on the ticket (one at a time); tapping it again removes it.
  const [promotionId, setPromotionId] = useState(null);
  const [split, setSplit] = useState(null);
  const [showCheckoutModal, setShowCheckoutModal] = useState(false);
  // Cobro detenido porque no hay caja abierta: { electronic, required }. `cashBarKey` refresca la franja al abrirla.
  const [cashGate, setCashGate] = useState(null);
  const [cashBarKey, setCashBarKey] = useState(0);
  const [cashTendered, setCashTendered] = useState('');
  const [saleCompleted, setSaleCompleted] = useState(null);
  const [showMobileCart, setShowMobileCart] = useState(false);
  const [isSubmittingSale, setIsSubmittingSale] = useState(false);
  const [showScanner, setShowScanner] = useState(false);
  // Huella del ticket cuando el asistente pidió confirmar la venta. Solo vale mientras el ticket siga igual.
  const [agentConfirmSignature, setAgentConfirmSignature] = useState(null);

  const barcodeInputRef = useRef(null);
  // Clave de idempotencia estable para el intento de cobro en curso: se reutiliza en
  // reintentos (también tras recargar) para que un reintento de red no genere ventas duplicadas.
  const [saleKey, setSaleKey] = useSessionState(`${storageKey}:retry`, null);

  // Feedback no bloqueante de escaneo (a diferencia de useModal().notify, que exige click
  // en "Entendido" y frenaría escaneos sucesivos rápidos del lector físico).
  const [scanToasts, setScanToasts] = useState([]);
  const scanToastIdRef = useRef(0);

  const pushScanToast = useCallback((type, message) => {
    const id = ++scanToastIdRef.current;
    setScanToasts(prev => [...prev, { id, type, message }]);
    setTimeout(() => {
      setScanToasts(prev => prev.filter(t => t.id !== id));
    }, 1500);
  }, []);

  // Beep de éxito/error generado con Web Audio API (sin assets/dependencias nuevas).
  const playScanTone = useCallback((success) => {
    try {
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      if (!AudioCtx) return;
      const ctx = new AudioCtx();
      const oscillator = ctx.createOscillator();
      const gain = ctx.createGain();
      oscillator.connect(gain);
      gain.connect(ctx.destination);
      oscillator.type = 'sine';
      oscillator.frequency.value = success ? 1046.5 : 220;
      gain.gain.setValueAtTime(0.15, ctx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + (success ? 0.12 : 0.25));
      oscillator.start();
      oscillator.stop(ctx.currentTime + (success ? 0.12 : 0.25));
      oscillator.onended = () => ctx.close();
    } catch {
      // Entorno sin soporte de Web Audio (o autoplay bloqueado): el feedback visual basta.
    }
  }, []);

  const focusBarcodeInput = useCallback(() => {
    barcodeInputRef.current?.focus();
  }, []);

  // El lector de código de barras funciona como teclado: mantiene el foco en este campo
  // para que escanear (sin hacer click en nada) funcione en cualquier momento del flujo.
  useEffect(() => {
    focusBarcodeInput();
  }, [focusBarcodeInput]);

  // Atajo [F4]: abre el cobro cuando hay algo en el ticket y no hay otro modal abierto.
  // Stock vivo: si otra venta bajó las existencias, la línea se marca y no se deja cobrar hasta ajustarla.
  const shortages = useMemo(() => stockShortages(cart, productsList), [cart, productsList]);
  const hasShortage = Object.keys(shortages).length > 0;
  const canOpenCheckout = cart.length > 0 && !hasShortage && !showCheckoutModal && !saleCompleted && !newCustomerOpen && !holding;
  useEffect(() => {
    if (!canOpenCheckout) return undefined;
    const onKeyDown = (e) => {
      if (e.key !== 'F4') return;
      e.preventDefault();
      setShowCheckoutModal(true);
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [canOpenCheckout]);

  // Cada paquete de un producto sale como un ítem más de la grilla (se vende tocándolo, tenga o no código propio). Un
  // combo muestra cuántos se pueden armar con el stock de sus productos.
  const gridEntries = useMemo(
    () => catalogEntries(withComboStock(productsList), { query: searchQuery, category: selectedCategory }),
    [productsList, searchQuery, selectedCategory],
  );
  const categories = useMemo(
    () => (productsList.some(isCombo) ? [...categoriesList, COMBOS_CATEGORY] : categoriesList),
    [productsList, categoriesList],
  );

  // The card moves right away; if the server refuses, it goes back.
  const togglePin = useCallback(async (product) => {
    const setPinned = (pinned) => setProductsList((current) => current.map(
      (item) => (cartKey(item) === cartKey(product) ? { ...item, pinned } : item),
    ));
    setPinned(!product.pinned);
    try {
      await setProductPinApi(product.id, !product.pinned);
    } catch (error) {
      setPinned(Boolean(product.pinned));
      pushScanToast('error', error.message || 'No se pudo fijar el producto');
    }
  }, [setProductsList, pushScanToast]);

  // Un servicio no tiene existencias: no se limita su cantidad ni se bloquea por stock. Con `presentation` se agrega el
  // paquete: es otra línea del ticket, pero descuenta del mismo stock del producto (en unidades sueltas). Un combo
  // descuenta del stock de cada producto que trae, compartido con sus unidades sueltas y paquetes del ticket.
  const addToCart = useCallback((product, presentation = null) => {
    const service = isService(product);
    const stockVal = service ? Infinity : stockOf(product);
    const factor = presentation?.unitsPerPresentation ?? 1;
    if (stockVal <= 0) {
      pushScanToast('error', `${product.name}: sin stock disponible`);
      return;
    }
    if (isCombo(product)) {
      const short = comboShortage(product, productsList, cart);
      if (short) {
        pushScanToast('error', `${product.name}: no alcanza ${short.name} (quedan ${short.left} unidades)`);
        return;
      }
    } else {
      const heldUnits = service ? 0 : unitsInCart(cart, productKey(product));
      if (heldUnits + factor > stockVal) {
        pushScanToast('error', `${product.name}${presentation ? ` — ${presentation.name}` : ''}: solo quedan ${Math.max(stockVal - heldUnits, 0)} unidades`);
        return;
      }
    }

    const line = presentation ? presentationLine(product, presentation) : product;
    setCart(prev => {
      const key = cartKey(line);
      const existing = prev.find(item => cartKey(item) === key);
      if (existing) {
        return prev.map(item => cartKey(item) === key ? { ...item, quantity: item.quantity + 1 } : item);
      }
      const priceVal = line.salePrice || line.price || 0;
      return [...prev, { ...line, price: presentation ? presentation.salePrice : priceVal, stock: stockVal, quantity: 1 }];
    });
  }, [cart, productsList, pushScanToast, setCart]);

  // Escaneo dinámico: el lector envía el código y un Enter muy rápido. Si hace match exacto
  // contra un producto cargado, se agrega directo al carrito sin que el usuario tenga que
  // hacer click en nada.
  const handleBarcodeScan = useCallback((rawCode) => {
    const code = rawCode.trim();
    if (!code) return { ok: false, message: '' };

    const { product, presentation } = findByCode(productsList, code) ?? {};

    let result;
    if (!product) {
      result = { ok: false, message: `Código no encontrado: ${code}` };
    } else {
      const stockVal = isService(product) ? Infinity : stockOf(product);
      const label = presentation ? `${product.name} — ${presentation.name}` : product.name;
      const heldUnits = isService(product) ? 0 : unitsInCart(cart, productKey(product));
      if (stockVal <= 0) {
        result = { ok: false, message: `${label}: sin stock disponible` };
      } else if (heldUnits + (presentation?.unitsPerPresentation ?? 1) > stockVal) {
        result = { ok: false, message: `${label}: ya tienes todo el stock en el carrito` };
      } else {
        addToCart(product, presentation);
        result = { ok: true, message: `${label} agregado al carrito` };
      }
    }

    playScanTone(result.ok);
    pushScanToast(result.ok ? 'success' : 'error', result.message);
    setSearchQuery('');
    return result;
  }, [productsList, cart, addToCart, playScanTone, pushScanToast]);

  // Enter sirve para el lector (código exacto) y para quien busca por nombre: con una sola coincidencia se agrega;
  // con varias, la búsqueda se queda para elegir. Un código desconocido (sin letras) sigue avisando y limpiando.
  const handleBarcodeInputKeyDown = (e) => {
    if (e.key !== 'Enter') return;
    e.preventDefault();
    const query = searchQuery.trim().toLowerCase();
    const byName = /\p{L}/u.test(query) && !findByCode(productsList, query)
      ? gridEntries.filter(({ item, presentation }) =>
        `${item.name} ${presentation?.name ?? ''}`.toLowerCase().includes(query))
      : [];
    if (byName.length === 0) {
      handleBarcodeScan(searchQuery);
    } else if (byName.length === 1) {
      addToCart(byName[0].item, byName[0].presentation);
      setSearchQuery('');
    } else {
      pushScanToast('error', `${byName.length} coincidencias: toca la que quieras`);
    }
  };

  const updateQuantity = (key, delta) => {
    if (delta > 0) {
      const line = cart.find(item => cartKey(item) === key);
      const live = line && productsList.find(p => productKey(p) === productKey(line));
      if (isCombo(line)) {
        // One more combo needs one more of each of its products (as the combo is today, or as it was added).
        const short = comboShortage(live ?? line, productsList, cart);
        if (short) {
          pushScanToast('error', `${line.name}: no alcanza ${short.name} (quedan ${short.left} unidades)`);
          return;
        }
      }
      const limit = line && (isService(line) || isCombo(line) ? Infinity : stockOf(live ?? { quantityAvailable: 0 }));
      // El tope es del producto entero: sus paquetes y sus unidades sueltas salen del mismo stock.
      if (line && unitsInCart(cart, productKey(line)) + delta * unitsPerLine(line) > limit) {
        pushScanToast('error', `${line.name}: solo hay ${limit} unidades en stock`);
        return;
      }
    }
    setCart(prev => prev.map(item => {
      if (cartKey(item) === key) {
        const newQty = item.quantity + delta;
        return newQty > 0 ? { ...item, quantity: newQty } : null;
      }
      return item;
    }).filter(Boolean));
  };

  const clearCart = () => {
    setCart([]);
    setDiscountPercent('');
    setPromotionId(null);
    setSplit(null);
    setTicketName('');
  };

  // Un borrador no es una venta: no mueve stock ni numera nada. Los precios se recalculan al retomarlo.
  const heldTicket = (name) => ({
    id: Date.now(),
    name,
    lines: cartLines,
    time: new Date().toLocaleTimeString('es-CO', { hour: '2-digit', minute: '2-digit' }),
    customerId: customerChoice?.id ?? null,
    discountPercent,
    promotionId,
    // La clave del cobro viaja con su ticket: reintentarlo no duplica la venta ni se la pasa a otro.
    saleKey,
  });

  const showTicket = (ticket) => {
    setCart(ticket?.lines ?? []);
    setTicketName(ticket?.name ?? '');
    setDiscountPercent(ticket?.discountPercent ?? '');
    setPromotionId(ticket?.promotionId ?? null);
    setSaleKey(ticket?.saleKey ?? null);
    setSplit(null);
    setCashTendered('');
    restoreCustomer(ticket?.customerId ?? null);
  };

  // El borrador guarda solo el ID. Se asigna de inmediato, para no cobrarle a otro, y los datos se completan al llegar.
  const restoreCustomer = async (id) => {
    setSelectedCustomer(id == null ? null : { id, fullName: 'Cliente del borrador' });
    if (id == null) return;
    const replace = (next) => setSelectedCustomer((current) => (current?.id === id ? next : current));
    try {
      replace(await getCustomerApi(id));
    } catch (e) {
      replace(null);
      notify(`No se pudo recuperar el cliente del borrador: ${e.message}`);
    }
  };

  const holdTicket = (name) => {
    const ticket = heldTicket(name);
    setHeldTickets((held) => [...held, ticket]);
    showTicket(null);
    setHolding(false);
    focusBarcodeInput();
  };

  // Retomar un ticket deja en espera el que estuviera a medias.
  const resumeTicket = (id) => {
    const ticket = heldTickets.find((t) => t.id === id);
    if (!ticket) return;
    const current = cartLines.length > 0 ? heldTicket(ticketName) : null;
    setHeldTickets((held) => [...held.filter((t) => t.id !== id), ...(current ? [current] : [])]);
    showTicket(ticket);
  };

  const discardTicket = async (id) => {
    const ticket = heldTickets.find((t) => t.id === id);
    if (!ticket) return;
    const accepted = await confirm(`¿Descartar el ticket en espera "${heldTicketLabel(ticket)}"? No se puede recuperar.`, { danger: true, confirmText: 'Descartar' });
    if (accepted) setHeldTickets((held) => held.filter((t) => t.id !== id));
  };

  // Asistente de caja: cada turno devuelve el ticket completo y se pinta directo en el panel (carrito, cliente, pago y
  // efectivo). No crea ninguna venta: si pidió confirmar, se guarda la huella del ticket y la confirmación aparece en el
  // panel mientras ese ticket siga idéntico.
  const ticketState = useMemo(
    () => ({ cart, customer: selectedCustomer, paymentMethod: selectedPaymentMethod, cashTendered }),
    [cart, selectedCustomer, selectedPaymentMethod, cashTendered],
  );
  const handleAgentTurn = useCallback(({ ticket }) => {
    const applied = applyAgentTicket({
      ticket, productsList, customersList, currentPaymentMethod: selectedPaymentMethod, keptLines: cart.filter(isCombo),
    });
    // El asistente puede nombrar un cliente que no está en la página cargada: se toma el que dijo el servidor.
    const named = applied.customer
      ?? (ticket.customer ? { id: ticket.customer.id, fullName: ticket.customer.name } : null);
    const customer = named ?? selectedCustomer;
    setCart(applied.cart);
    if (named) setSelectedCustomer(named);
    setSelectedPaymentMethod(applied.paymentMethod);
    setCashTendered(applied.cashTendered);
    setShowMobileCart(true);
    setAgentConfirmSignature(applied.confirmationRequested && applied.cart.length > 0
      ? ticketSignature({ cart: applied.cart, customer, paymentMethod: applied.paymentMethod, cashTendered: applied.cashTendered })
      : null);
  }, [productsList, customersList, selectedPaymentMethod, selectedCustomer, cart, setCart]);
  const agent = useVoiceAgent({ ticketState, onTurn: handleAgentTurn });
  // Solo se ofrece a los locales que la plataforma activó; si no se puede consultar, se vende sin asistente.
  const { data: voice } = useLoad(getVoiceAvailabilityApi, [], { initial: null });

  const subtotal = ticketTotal(cart);
  const promotion = appliedPromotion(promotions, promotionId, subtotal, {
    hasLinePromotion: cart.some((line) => promotedQuantity(line) > 0),
  });
  // A voucher does not add up with any discount: while it is on, the manual one is closed.
  const discountCap = isVoucher(promotion) ? 0 : maxDiscountPercent;
  const amounts = checkoutAmounts({
    subtotal, discountPercent, maxDiscountPercent: discountCap, promotionAmount: promotion?.amount ?? 0, method: selectedPaymentMethod, split,
    cashGiven: parseFloat(cashTendered) || 0,
  });
  const { total, discount, manualDiscount, promotionDiscount, payments, splitValid, cashDue } = amounts;

  // With another method first, a blank "received" means the cash part was handed over exactly.
  const cashNumber = cashTendered === '' && selectedPaymentMethod !== 'CASH' ? cashDue : parseFloat(cashTendered) || 0;
  const change = cashNumber - cashDue;
  const paymentIsCredit = selectedPaymentMethod === 'CREDIT';

  // `electronic` decide si se pide factura electrónica: el cobro normal usa lo que eligió el cajero en el cobro;
  // la confirmación del asistente pasa `false` (una factura por voz es una venta normal, sin DIAN).
  const handleCompleteSale = async ({ electronic = issueDian && dianAvailable, withoutCash = false } = {}) => {
    // Solo la parte en efectivo puede quedarse corta: los demás medios se cobran exactos.
    if (cashNumber < cashDue || !splitValid || hasShortage) return;
    if (isSubmittingSale) return; // Evita reenvíos por doble clic mientras hay uno en curso.

    // Una venta sin caja abierta queda fuera del arqueo: se ofrece abrirla antes de registrar.
    if (!withoutCash) {
      setIsSubmittingSale(true);
      try {
        if (!(await getCurrentCashSessionApi())) {
          const { required } = await getCashAccessApi();
          setCashGate({ electronic, required });
          return;
        }
      } catch {
        // Si no se puede consultar la caja, se sigue: el servidor rechaza la venta cuando es obligatoria.
      } finally {
        setIsSubmittingSale(false);
      }
    }

    const saleCommand = {
      customerId: selectedCustomer?.id || null,
      items: cart.flatMap(toSaleLines),
      cashReceived: paymentIsCredit ? 0 : cashDue > 0 ? cashNumber : payments ? 0 : total,
      // The server adds the promotion's own amount: only the manual part travels as discountAmount.
      ...(manualDiscount > 0 && { discountAmount: manualDiscount }),
      ...(promotion && { promotionId: promotion.id }),
      ...(payments && { payments }),
      totalAmount: total,
      sendElectronicInvoice: electronic,
      paymentMethod: selectedPaymentMethod,
      ...(paymentIsCredit && { creditDueDate })
    };

    // Reutiliza la clave del intento actual si existe (reintento); si no, genera una nueva.
    const attemptKey = saleKey ?? newIdempotencyKey();
    setSaleKey(attemptKey);

    let result = null;
    setIsSubmittingSale(true);
    try {
      result = await createSaleApi(saleCommand, attemptKey);
    } catch (e) {
      const code = e.data?.error;
      if (code === 'SaleAlreadyRegistered' || code === 'PriceChanged') {
        // Hay que mirar antes de volver a cobrar: se cierra el cobro. La venta ya registrada gasta la clave.
        if (code === 'SaleAlreadyRegistered') setSaleKey(null);
        setShowCheckoutModal(false);
        setAgentConfirmSignature(null);
        notify(e.message);
      } else {
        notify('Error registrando la venta: ' + e.message);
      }
      reloadProducts(); // Si falló por stock, el catálogo se actualiza y las líneas afectadas se marcan.
      return;
    } finally {
      setIsSubmittingSale(false);
    }
    // Venta confirmada: descarta la clave para que el próximo cobro use una nueva.
    setSaleKey(null);

    // La emisión a la DIAN es asíncrona: si la factura aún no existe, el resultado lo indica
    // y el cajero puede actualizar el estado sin bloquear la venta.
    let invoice = null;
    if (electronic && result?.id) {
      try {
        invoice = await getSaleInvoiceApi(result.id);
      } catch {
        invoice = null;
      }
    }

    setSaleCompleted({
      saleId: result?.id,
      number: result?.invoiceNumber || (result?.id ? `#${result.id}` : ''),
      createdAt: result?.createdAt,
      total,
      items: cart.flatMap(splitLine).map(i => ({
        name: i.name, quantity: i.quantity, unitPrice: linePrice(i),
        ...(i.promotion && { promotionName: i.promotion.name, regularUnitPrice: i.price }),
      })),
      change: cashDue > 0 ? Math.max(0, change) : 0,
      discount,
      ...(result?.voucherName && { voucherName: result.voucherName }),
      payments: payments?.map((p) => ({
        label: paymentMethods.find((m) => m.code === p.paymentMethod)?.label ?? p.paymentMethod, amount: p.amount,
      })),
      onCredit: paymentIsCredit,
      seller: user?.fullName || user?.username || '',
      received: cashDue > 0 ? cashNumber : 0,
      customerName: selectedCustomer?.fullName || selectedCustomer?.name || 'Consumidor final',
      customerEmail: selectedCustomer?.email || '',
      dianRequested: electronic,
      invoice
    });
    setAgentConfirmSignature(null);
    agent.reset();
    setShowCheckoutModal(false);
    setShowMobileCart(false);
    setCart([]);
    setCashTendered('');
    setSelectedPaymentMethod('CASH');
    setCreditDueDate(defaultCreditDueDate());
    setIssueDian(false);
    setDiscountPercent('');
    setPromotionId(null);
    setSplit(null);
    setSelectedCustomer(null);
    setTicketName('');
    reloadProducts();
    setCustomerQuery('');
    reloadCustomers();
    reloadGeneralCustomer();
    focusBarcodeInput();
  };

  // La confirmación del asistente solo se muestra mientras el ticket sea idéntico al que confirmó: cualquier cambio
  // (del cajero o del asistente) la retira sin efectos ni temporizadores.
  const agentConfirmationActive = agentConfirmSignature !== null && !saleCompleted
    && agentConfirmSignature === ticketSignature(ticketState);
  const agentSummary = {
    itemCount: cart.reduce((sum, item) => sum + item.quantity, 0),
    total,
    customerName: selectedCustomer?.fullName || selectedCustomer?.name || 'Consumidor final',
    paymentLabel: paymentMethods.find((m) => m.code === selectedPaymentMethod)?.label ?? selectedPaymentMethod,
    onCredit: paymentIsCredit,
    cashReceived: cashDue > 0 ? cashNumber : null,
    change: Math.max(0, change),
    cashShort: cashNumber < cashDue,
  };

  return (
    <div className="relative lg:absolute lg:inset-0 lg:flex lg:flex-col">
      <ScanToasts toasts={scanToasts} />
      <CashSessionBar key={cashBarKey} />

      {/* Escáner incrustado arriba: queda fijo mientras se desplaza el catálogo y se cierra con la X.
          Con el ticket abierto pasa a mostrarse dentro del ticket (una sola cámara a la vez). */}
      {showScanner && !showMobileCart && (
        <div className="lg:hidden pb-3">
          <BarcodeScanner
            inline
            onDetect={handleBarcodeScan}
            onClose={() => { setShowScanner(false); focusBarcodeInput(); }}
          />
        </div>
      )}

      {/* En desktop, el contenedor de arriba llena <main> (lg:absolute lg:inset-0), que App.jsx
          ajusta al alto libre bajo el header y el banner de suscripción; la franja de caja ocupa su propio
          alto y este bloque toma el resto (lg:flex-1), para que la columna izquierda scrollee sola
          y el panel del ticket, a la derecha, quede fijo sin tapar la franja. En mobile se mantiene
          el flujo normal de la página con el drawer inferior de siempre. */}
      <div className="pb-20 lg:pb-0 lg:flex-1 lg:min-h-0 lg:overflow-hidden flex flex-col lg:flex-row">
        <ProductCatalog
          inputRef={barcodeInputRef}
          searchQuery={searchQuery}
          onSearchChange={setSearchQuery}
          onSearchKeyDown={handleBarcodeInputKeyDown}
          categories={categories}
          selectedCategory={selectedCategory}
          onSelectCategory={setSelectedCategory}
          entries={gridEntries}
          loading={loading}
          showImages={showImages}
          onAdd={addToCart}
          onTogglePin={togglePin}
          onOpenScanner={() => setShowScanner(true)}
        />

        <CartPanel
          cart={cart}
          shortages={shortages}
          customers={customersList}
          selectedCustomer={selectedCustomer}
          onSelectCustomer={setSelectedCustomer}
          customerQuery={customerQuery}
          onCustomerQuery={setCustomerQuery}
          heldTickets={heldTickets}
          onHold={() => setHolding(true)}
          onResume={resumeTicket}
          onDiscard={discardTicket}
          onNewCustomer={() => setNewCustomerOpen(true)}
          subtotal={subtotal}
          total={total}
          productPromotions={productPromotions}
          onLinePromotion={handleLinePromotion}
          promotions={promotions}
          selectedPromotionId={promotion?.id ?? null}
          promotionDiscount={promotionDiscount}
          onPromotion={(id) => setPromotionId((current) => (current === id ? null : id))}
          mobileOpen={showMobileCart}
          scanner={showScanner && (
            <BarcodeScanner
              inline
              onDetect={handleBarcodeScan}
              onClose={() => { setShowScanner(false); focusBarcodeInput(); }}
            />
          )}
          assistant={voice?.enabled ? <VoiceAssistantBar agent={agent} /> : null}
          confirmation={agentConfirmationActive ? (
            <AgentConfirmation
              summary={agentSummary}
              submitting={isSubmittingSale}
              onConfirm={() => handleCompleteSale({ electronic: false })}
              onCancel={() => setAgentConfirmSignature(null)}
            />
          ) : null}
          onCloseMobile={() => setShowMobileCart(false)}
          onClear={clearCart}
          onQuantity={updateQuantity}
          onCheckout={() => setShowCheckoutModal(true)}
        />
      </div>

      {/* Botón flotante circular (mobile) para abrir el ticket; el contador muestra cuántos ítems hay */}
      <button
        onClick={() => setShowMobileCart(true)}
        aria-label={`Ver ticket, ${cart.length} ítems, total $${total.toLocaleString('es-CO')}`}
        className="fixed bottom-5 right-5 z-30 lg:hidden w-16 h-16 rounded-full bg-brand text-white flex items-center justify-center shadow-xl shadow-brand/40 ring-4 ring-white dark:ring-page active:scale-90 transition-all cursor-pointer"
      >
        <ShoppingCart className="w-7 h-7" />
        {cart.length > 0 && (
          <span
            key={cart.length}
            className="absolute -top-1 -right-1 min-w-6 h-6 px-1.5 rounded-full bg-solid text-solid-ink text-xs font-black tabular-nums flex items-center justify-center ring-2 ring-white dark:ring-page animate-bounce-once"
          >
            {cart.length}
          </span>
        )}
      </button>

      {holding && <HoldTicketModal initialName={ticketName} onClose={() => setHolding(false)} onSave={holdTicket} />}

      {newCustomerOpen && (
        <QuickCustomerModal
          onClose={() => setNewCustomerOpen(false)}
          onCreated={(created) => {
            setCustomersList(prev => [created, ...prev]);
            setSelectedCustomer(created);
            setNewCustomerOpen(false);
          }}
        />
      )}

      {showCheckoutModal && (
        <CheckoutModal
          total={total}
          itemCount={cart.length}
          customers={customersList}
          selectedCustomer={selectedCustomer}
          onSelectCustomer={setSelectedCustomer}
          customerQuery={customerQuery}
          onCustomerQuery={setCustomerQuery}
          onCustomerCreated={(created) => {
            setCustomersList(prev => [created, ...prev]);
            setSelectedCustomer(created);
          }}
          paymentMethods={paymentMethods}
          selectedPaymentMethod={selectedPaymentMethod}
          onSelectPaymentMethod={(code) => {
            setSelectedPaymentMethod(code);
            setSplit(null);
            setCashTendered('');
          }}
          billing={billing}
          issueDian={issueDian && dianAvailable}
          onToggleDian={setIssueDian}
          cashTendered={cashTendered}
          onCashTenderedChange={setCashTendered}
          creditDueDate={creditDueDate}
          onCreditDueDateChange={setCreditDueDate}
          isSubmitting={isSubmittingSale}
          onConfirm={handleCompleteSale}
          onClose={() => setShowCheckoutModal(false)}
          subtotal={subtotal}
          discount={manualDiscount}
          promotion={promotion}
          discountPercent={discountPercent}
          maxDiscountPercent={discountCap}
          onDiscountPercentChange={setDiscountPercent}
          split={split}
          onSplitChange={(next) => {
            // Con partes de valor escrito, abrir o cerrar la división cambia cuánto efectivo se pide: se vuelve a escribir.
            // Si el saldo queda en blanco, el efectivo ya escrito es la primera parte y se conserva.
            const keepsCash = (parts) => parts?.some((p) => p.amount === '') ?? false;
            if (!next !== !split && !keepsCash(next) && !keepsCash(split)) setCashTendered('');
            setSplit(next);
          }}
          payments={payments}
          splitValid={splitValid}
          cashDue={cashDue}
        />
      )}

      {cashGate && (
        <OpenCashModal
          onClose={() => setCashGate(null)}
          onOpened={() => {
            setCashGate(null);
            setCashBarKey((k) => k + 1);
            handleCompleteSale({ electronic: cashGate.electronic });
          }}
          onSkip={cashGate.required ? undefined : () => {
            setCashGate(null);
            handleCompleteSale({ electronic: cashGate.electronic, withoutCash: true });
          }}
        />
      )}

      {saleCompleted && (
        <SaleResultModal
          sale={saleCompleted}
          onClose={() => { setSaleCompleted(null); focusBarcodeInput(); }}
        />
      )}

    </div>
  );
}
