import React, { useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Plus, Search, Package, Layers, FileSpreadsheet, Barcode, Tag, Trash2 } from 'lucide-react';
import { getAllProductsApi, createProductApi, updateProductApi, deleteProductApi, changeProductStatusApi, deleteStorageFileApi, generateMissingBarcodesApi, setRevenueTrackingApi } from '../services/productsApi';
import { getCategoriesApi } from '../services/categoriesApi';
import {
  getSubcategoriesApi,
  createSubcategoryApi,
  updateSubcategoryApi,
  deleteSubcategoryApi
} from '../services/subcategoriesApi';
import { createInventoryMovementApi } from '../services/inventoryApi';
import { getSuppliersApi } from '../services/suppliersApi';
import StockMovementModal from '../components/inventory/StockMovementModal';
import useModal from '../hooks/useModal';
import usePermissions from '../hooks/usePermissions';
import { uploadFileApi } from '../services/http';
import BarcodeModal from '../components/BarcodeModal';
import ProductTable from '../components/products/ProductTable';
import ProductFormModal from '../components/products/ProductFormModal';
import ProductImportModal from '../components/products/ProductImportModal';
import DeleteCatalogModal from '../components/products/DeleteCatalogModal';
import SubcategoriesPanel from '../components/products/SubcategoriesPanel';
import SubcategoryModal from '../components/products/SubcategoryModal';
import PromotionsPanel from '../components/products/PromotionsPanel';
import { Button, Card, PageHeader } from '../components/ui';
import useLoad from '../hooks/useLoad';
import asList from '../utils/asList';
import { prepareProductPhoto } from '../utils/image';
import { presentationCommand } from '../utils/presentations';
import { DEFAULT_MIN_STOCK, parseMinStock } from '../utils/stockCheck';

const EMPTY_PRODUCT = {
  id: null,
  name: '',
  barcode: '',
  internalCode: '',
  categoryId: '',
  subcategoryId: '',
  purchasePrice: null,
  price: '',
  stock: '',
  minStock: DEFAULT_MIN_STOCK,
  imageUrl: '',
  // Vencimiento del stock inicial (solo al crear): viaja con el movimiento de "Stock inicial" y crea un lote.
  expirationDate: '',
  // Presentaciones (solo al crear): viajan con el producto y se crean con él; después se gestionan una a una.
  presentations: []
};

const EMPTY_SUBCATEGORY = { id: null, categoryId: '', name: '', description: '' };

const TABS = [
  { id: 'catalog', label: 'Catálogo', icon: Package },
  { id: 'subcategories', label: 'Subcategorías', icon: Layers },
  // Promociones de monto fijo: solo el administrador (igual que el backend).
  { id: 'promotions', label: 'Promociones', icon: Tag, adminOnly: true },
];

export default function ProductsBento() {
  const { confirm, notify } = useModal();
  // Mismo criterio que el backend: crear/editar productos y gestionar subcategorías es de ADMINISTRATOR y
  // SUPERVISOR; eliminar, importar y todo lo que cambia stock (stock inicial, lotes), solo de ADMINISTRATOR. El vendedor
  // solo consulta el catálogo y los códigos de barras.
  const { isStoreManager: canManageProducts, canModifyStock, isAdmin } = usePermissions();
  const canManageSubcategories = canManageProducts;
  const navigate = useNavigate();
  // Producto cuyo stock se está moviendo desde su fila (solo administrador, igual que en Inventario).
  const [movingProduct, setMovingProduct] = useState(null);
  const [activeTab, setActiveTab] = useState('catalog');
  const [showImportModal, setShowImportModal] = useState(false);
  const [showDeleteAll, setShowDeleteAll] = useState(false);
  const [search, setSearch] = useState('');
  const [showInactive, setShowInactive] = useState(false);
  const [showAddModal, setShowAddModal] = useState(false);
  const [barcodeProduct, setBarcodeProduct] = useState(null);
  const [errorMsg, setErrorMsg] = useState('');
  const [newProduct, setNewProduct] = useState(EMPTY_PRODUCT);
  const [uploadingImage, setUploadingImage] = useState(false);
  // Clave en R2 de la foto subida en este formulario que todavía no se guardó en un producto.
  const unsavedUploadKey = useRef(null);
  const [showNewSubcategory, setShowNewSubcategory] = useState(false);
  const [newSubcategoryName, setNewSubcategoryName] = useState('');
  const [subSearch, setSubSearch] = useState('');
  const [showSubModal, setShowSubModal] = useState(false);
  const [subForm, setSubForm] = useState(EMPTY_SUBCATEGORY);
  const [subErrorMsg, setSubErrorMsg] = useState('');

  const { data: products, loading, reload: reloadProducts } = useLoad(
    () => asList(getAllProductsApi(!showInactive)),
    [showInactive],
    { initial: [], autoRefresh: true },
  );
  const { data: categories } = useLoad(() => asList(getCategoriesApi()), [], { initial: [], autoRefresh: true });
  const { data: subcategories, reload: reloadSubcategories } = useLoad(
    () => asList(getSubcategoriesApi()),
    [],
    { initial: [], autoRefresh: true },
  );

  const { data: suppliers } = useLoad(() => asList(getSuppliersApi()), [], { initial: [], enabled: canModifyStock });

  const subcategoriesForSelectedCategory = subcategories.filter(
    sub => String(sub.categoryId) === String(newProduct.categoryId)
  );

  const handleCreateSubcategory = async () => {
    if (!newSubcategoryName.trim() || !newProduct.categoryId) return;
    try {
      const created = await createSubcategoryApi(Number(newProduct.categoryId), newSubcategoryName.trim());
      reloadSubcategories();
      setNewProduct(prev => ({ ...prev, subcategoryId: String(created.id) }));
      setNewSubcategoryName('');
      setShowNewSubcategory(false);
    } catch (err) {
      notify('Error creando subcategoría: ' + err.message);
    }
  };

  const openCreateSubModal = () => {
    setSubForm(EMPTY_SUBCATEGORY);
    setSubErrorMsg('');
    setShowSubModal(true);
  };

  const openEditSubModal = (sub) => {
    setSubForm({ id: sub.id, categoryId: String(sub.categoryId), name: sub.name, description: sub.description || '' });
    setSubErrorMsg('');
    setShowSubModal(true);
  };

  const handleSubmitSubcategory = async (e) => {
    e.preventDefault();
    setSubErrorMsg('');
    if (!subForm.name || !subForm.categoryId) return;
    try {
      if (subForm.id) {
        await updateSubcategoryApi(subForm.id, subForm.name, subForm.description);
      } else {
        await createSubcategoryApi(Number(subForm.categoryId), subForm.name, subForm.description);
      }
      setShowSubModal(false);
      setSubForm(EMPTY_SUBCATEGORY);
      reloadSubcategories();
    } catch (err) {
      setSubErrorMsg(err.message || 'Error al guardar la subcategoría. Intenta nuevamente.');
    }
  };

  const handleDeleteSubcategory = async (sub) => {
    const ok = await confirm(`¿Eliminar la subcategoría "${sub.name}"?`, { title: 'Eliminar subcategoría' });
    if (!ok) return;
    try {
      await deleteSubcategoryApi(sub.id);
      reloadSubcategories();
    } catch (err) {
      notify('Error eliminando subcategoría: ' + err.message);
    }
  };

  const openCreateModal = () => {
    setNewProduct(EMPTY_PRODUCT);
    setErrorMsg('');
    setShowAddModal(true);
  };

  const openEditModal = (p) => {
    const category = categories.find(c => c.name === p.categoryName);
    setNewProduct({
      id: p.id,
      name: p.name || '',
      barcode: p.barcode || '',
      internalCode: p.internalCode || '',
      categoryId: category ? String(category.id) : '',
      subcategoryId: p.subcategoryId ? String(p.subcategoryId) : '',
      purchasePrice: p.purchasePrice ?? null,
      price: p.salePrice ?? p.price ?? '',
      stock: '',
      minStock: p.minStock ?? DEFAULT_MIN_STOCK,
      imageUrl: p.imageUrl || '',
      expirationDate: ''
    });
    setErrorMsg('');
    setShowAddModal(true);
  };

  const handleSubmitProduct = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    if (!newProduct.name || !newProduct.price || !newProduct.categoryId) return;
    if (newProduct.purchasePrice == null || newProduct.purchasePrice === '') {
      setErrorMsg('Indica el precio de compra: se usa para calcular la rentabilidad.');
      return;
    }

    try {
      if (newProduct.id) {
        await updateProductApi(newProduct.id, {
          name: newProduct.name,
          description: newProduct.name,
          categoryId: Number(newProduct.categoryId),
          subcategoryId: newProduct.subcategoryId ? Number(newProduct.subcategoryId) : null,
          purchasePrice: parseFloat(newProduct.purchasePrice),
          salePrice: parseFloat(newProduct.price),
          barcode: newProduct.barcode,
          // Se reenvía el mínimo que trae el producto (0 incluido): editar otro campo no debe volverlo 5.
          minStock: parseMinStock(newProduct.minStock),
          imageUrl: newProduct.imageUrl || null
        });
      } else {
        const initialStock = parseInt(newProduct.stock) || 0;
        if (newProduct.expirationDate && initialStock <= 0) {
          setErrorMsg('Para guardar un vencimiento indica el stock inicial al que corresponde, o deja la fecha vacía.');
          return;
        }
        const created = await createProductApi({
          name: newProduct.name,
          barcode: newProduct.barcode || `${Math.floor(1000000000000 + Math.random() * 9000000000000)}`,
          internalCode: newProduct.internalCode || `PROD-${Date.now().toString(36).toUpperCase()}`,
          categoryId: Number(newProduct.categoryId),
          subcategoryId: newProduct.subcategoryId ? Number(newProduct.subcategoryId) : null,
          price: parseFloat(newProduct.price),
          purchasePrice: parseFloat(newProduct.purchasePrice),
          minStock: parseMinStock(newProduct.minStock),
          imageUrl: newProduct.imageUrl || null,
          presentations: newProduct.presentations.map(presentationCommand)
        });

        if (initialStock > 0) {
          await createInventoryMovementApi(created.id, 'ENTRY', initialStock, 'Stock inicial al crear el producto', {
            expirationDate: newProduct.expirationDate || null,
          });
        }
      }

      unsavedUploadKey.current = null; // la foto ya quedó guardada en el producto
      setShowAddModal(false);
      setNewProduct(EMPTY_PRODUCT);
      reloadProducts();
    } catch (err) {
      setErrorMsg(err.message || 'Error al guardar el producto. Intenta nuevamente.');
    }
  };

  // Una foto que se subió pero no se guardó (formulario cancelado o foto reemplazada) se borra de R2.
  const discardUnsavedUpload = () => {
    const key = unsavedUploadKey.current;
    unsavedUploadKey.current = null;
    if (key) deleteStorageFileApi(key).catch(() => {});
  };

  const closeProductModal = () => {
    discardUnsavedUpload();
    setShowAddModal(false);
  };

  const handleImageChange = async (e) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setErrorMsg('');
    setUploadingImage(true);
    try {
      const formData = new FormData();
      formData.append('file', await prepareProductPhoto(file));
      formData.append('folder', 'imagenes-productos');
      const result = await uploadFileApi('/storage/upload', formData);
      discardUnsavedUpload();
      unsavedUploadKey.current = result.key;
      setNewProduct(prev => ({ ...prev, imageUrl: result.url }));
    } catch (err) {
      setErrorMsg(err.message || 'Error al subir la imagen. Intenta nuevamente.');
    } finally {
      setUploadingImage(false);
    }
  };

  // Quita la foto del formulario. Si era una recién subida sin guardar se borra de R2 ya; si ya estaba
  // guardada en el producto, el backend la borra de R2 al guardar el formulario sin foto.
  const handleImageRemove = () => {
    discardUnsavedUpload();
    setNewProduct(prev => ({ ...prev, imageUrl: '' }));
  };

  const toggleInactive = () => setShowInactive((v) => !v);

  const handleToggleStatus = async (p) => {
    const activate = p.active === false;
    if (!activate) {
      const ok = await confirm(`"${p.name}" dejará de aparecer en el punto de venta. Podrás reactivarlo cuando quieras.`, {
        title: 'Desactivar producto', confirmText: 'Desactivar', danger: false,
      });
      if (!ok) return;
    }
    try {
      await changeProductStatusApi(p.id, activate);
      reloadProducts();
    } catch (e) {
      notify('No se pudo cambiar el estado del producto: ' + e.message);
    }
  };

  const handleToggleRevenueTracking = async (p) => {
    try {
      await setRevenueTrackingApi(p.id, !p.trackRevenue);
      reloadProducts();
    } catch (e) {
      notify('No se pudo cambiar el seguimiento del producto: ' + e.message);
    }
  };

  const handleDelete = async (id) => {
    const ok = await confirm('¿Seguro que deseas eliminar este producto?', { title: 'Eliminar producto' });
    if (!ok) return;
    try {
      await deleteProductApi(id);
      reloadProducts();
    } catch (e) {
      notify('Error eliminando producto: ' + e.message);
    }
  };

  const missingBarcodes = products.filter(p => !p.barcode).length;

  const handleGenerateBarcodes = async () => {
    const ok = await confirm(
      `Se asignará un código de barras interno a cada producto que no tenga uno (${missingBarcodes} visibles; también los inactivos). Los que ya tienen código no cambian.`,
      { title: 'Generar códigos de barras', confirmText: 'Generar', danger: false },
    );
    if (!ok) return;
    try {
      const { generated } = await generateMissingBarcodesApi();
      notify(generated === 1 ? 'Se generó 1 código de barras.' : `Se generaron ${generated} códigos de barras.`);
      reloadProducts({ silent: false });
    } catch (e) {
      notify('No se pudieron generar los códigos de barras: ' + e.message);
    }
  };

  const filtered = products.filter(p =>
    (p.name && p.name.toLowerCase().includes(search.toLowerCase())) ||
    (p.barcode && p.barcode.includes(search)) ||
    (p.internalCode && p.internalCode.toLowerCase().includes(search.toLowerCase()))
  );

  const filteredSubcategories = subcategories.filter(s =>
    s.name.toLowerCase().includes(subSearch.toLowerCase()) ||
    (s.categoryName && s.categoryName.toLowerCase().includes(subSearch.toLowerCase()))
  );

  return (
    <div className="space-y-6 select-none">
      <PageHeader
        title="Productos"
        subtitle={isAdmin ? 'Catálogo, subcategorías y promociones de tu tienda en PosBento' : 'Catálogo y subcategorías de tu tienda en PosBento'}
        actions={
          activeTab === 'catalog' && canManageProducts ? (
            <>
              {isAdmin && (
                <Button variant="danger" icon={Trash2} onClick={() => setShowDeleteAll(true)}>Eliminar todo</Button>
              )}
              {canModifyStock && (
                <Button variant="outline" icon={FileSpreadsheet} onClick={() => setShowImportModal(true)}>Importar Excel</Button>
              )}
              {missingBarcodes > 0 && (
                <Button variant="outline" icon={Barcode} onClick={handleGenerateBarcodes}>
                  Generar códigos ({missingBarcodes})
                </Button>
              )}
              <Button icon={Plus} onClick={openCreateModal}>Crear Nuevo Producto</Button>
            </>
          ) : activeTab === 'subcategories' && canManageSubcategories ? (
            <Button icon={Plus} onClick={openCreateSubModal}>Nueva Subcategoría</Button>
          ) : null
        }
      />

      <div className="flex bg-gray-100 dark:bg-line rounded-full p-1 border border-line w-fit max-w-full overflow-x-auto no-scrollbar">
        {TABS.filter((tab) => !tab.adminOnly || isAdmin).map(tab => {
          const Icon = tab.icon;
          return (
            <button
              key={tab.id}
              onClick={() => setActiveTab(tab.id)}
              className={`shrink-0 px-2.5 sm:px-4 py-2 rounded-full text-xs font-bold flex items-center gap-1.5 transition-all cursor-pointer ${
                activeTab === tab.id ? 'bg-solid text-solid-ink shadow-xs' : 'text-ink-soft hover:text-brand'
              }`}
            >
              <Icon className="w-4 h-4" /> {tab.label}
            </button>
          );
        })}
      </div>

      {activeTab === 'catalog' && (
        <Card className="space-y-4">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div className="relative w-full sm:w-72">
              <Search className="w-4 h-4 text-ink-muted absolute left-3.5 top-2.5" />
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Filtrar por nombre o código de barras..."
                className="w-full pl-10 pr-3 py-1.5 bg-page border border-line rounded-2xl text-xs font-semibold text-ink placeholder-gray-400 dark:placeholder-gray-500 focus:outline-none focus:border-ink"
              />
            </div>
            <div className="flex flex-wrap items-center gap-3">
              <button
                onClick={toggleInactive}
                className={`px-3 py-1.5 rounded-full text-[11px] font-bold cursor-pointer border transition-colors ${
                  showInactive ? 'bg-solid text-solid-ink border-transparent' : 'border-line text-ink-soft hover:border-line-strong'
                }`}
              >
                {showInactive ? 'Viendo inactivos' : 'Ver inactivos'}
              </button>
              <span className="text-xs font-bold text-ink-muted">
                {filtered.length} {showInactive ? 'productos inactivos' : 'productos registrados'}
              </span>
            </div>
          </div>

          <ProductTable
            products={filtered}
            loading={loading}
            canEdit={canManageProducts}
            canToggleStatus={canManageSubcategories}
            canDelete={isAdmin}
            onCreate={canManageProducts ? openCreateModal : null}
            onEdit={openEditModal}
            onBarcode={setBarcodeProduct}
            onToggleStatus={handleToggleStatus}
            onDelete={handleDelete}
            onMoveStock={canModifyStock ? setMovingProduct : null}
            onToggleRevenueTracking={isAdmin ? handleToggleRevenueTracking : null}
          />
        </Card>
      )}

      {activeTab === 'subcategories' && (
        <SubcategoriesPanel
          categories={categories}
          subcategories={subcategories}
          filtered={filteredSubcategories}
          search={subSearch}
          onSearchChange={setSubSearch}
          canManage={canManageSubcategories}
          onCreate={openCreateSubModal}
          onEdit={openEditSubModal}
          onDelete={handleDeleteSubcategory}
        />
      )}

      {activeTab === 'promotions' && isAdmin && <PromotionsPanel />}

      {showSubModal && (
        <SubcategoryModal
          form={subForm}
          setForm={setSubForm}
          categories={categories}
          errorMsg={subErrorMsg}
          onSubmit={handleSubmitSubcategory}
          onClose={() => setShowSubModal(false)}
        />
      )}

      {showAddModal && (
        <ProductFormModal
          product={newProduct}
          setProduct={setNewProduct}
          categories={categories}
          subcategories={subcategoriesForSelectedCategory}
          errorMsg={errorMsg}
          canViewLots={canManageProducts}
          canModifyStock={canModifyStock}
          onLotsChanged={() => reloadProducts()}
          uploadingImage={uploadingImage}
          onImageChange={handleImageChange}
          onImageRemove={handleImageRemove}
          creatingSubcategory={showNewSubcategory}
          setCreatingSubcategory={setShowNewSubcategory}
          newSubcategoryName={newSubcategoryName}
          setNewSubcategoryName={setNewSubcategoryName}
          onCreateSubcategory={handleCreateSubcategory}
          onSubmit={handleSubmitProduct}
          onClose={closeProductModal}
        />
      )}

      {showDeleteAll && (
        <DeleteCatalogModal
          onClose={() => setShowDeleteAll(false)}
          onDone={() => {
            setShowDeleteAll(false);
            reloadProducts();
            notify('Se eliminaron todos los productos del local.');
          }}
        />
      )}

      {showImportModal && (
        <ProductImportModal
          onClose={() => setShowImportModal(false)}
          onImported={() => { reloadProducts(); reloadSubcategories(); }}
        />
      )}

      {movingProduct && (
        <StockMovementModal
          product={movingProduct}
          suppliers={suppliers}
          onClose={() => setMovingProduct(null)}
          onDone={() => reloadProducts()}
          onGoToSuppliers={() => navigate('/inventory?tab=suppliers')}
        />
      )}

      <BarcodeModal product={barcodeProduct} onClose={() => setBarcodeProduct(null)} />
    </div>
  );
}
