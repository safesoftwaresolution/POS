package com.sciencebot.pos.stores.internal.repositories;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

/**
 * Eliminación definitiva de un local y de todo lo que cuelga de él, con SQL nativo.
 *
 * <p>Excepción deliberada a "cada módulo toca solo sus tablas": un local es la raíz del tenant y su
 * borrado completo cruza usuarios, tokens, notificaciones, configuración, billing y soporte. Hacerlo
 * por Facades obligaría a añadir una operación de purga en cada módulo, y una sola transacción nativa
 * es más simple y atómica. Solo se usa desde {@code StoreServiceImpl.deleteStore}, que antes
 * valida la confirmación y que no existan facturas electrónicas validadas ({@link #countValidatedInvoices}).
 */
@Repository
public class StorePurgeDao {

    /** Tablas de negocio con store_id: si alguna tiene filas, el local operó (el borrado pide confirmación). */
    private static final List<String> BUSINESS_TABLES = List.of(
            "products", "customers", "suppliers", "sales", "purchases",
            "inventory_movements", "sale_returns", "electronic_invoices", "services", "appointments",
            "credit_accounts", "audit_log");

    private final JdbcClient jdbcClient;

    public StorePurgeDao(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Nombres de las tablas de negocio que ya tienen datos de este local (vacío si nunca operó). */
    public List<String> findBusinessData(Long storeId) {
        List<String> withData = new ArrayList<>();
        for (String table : BUSINESS_TABLES) {
            long count = jdbcClient.sql("SELECT COUNT(*) FROM " + table + " WHERE store_id = :storeId")
                    .param("storeId", storeId).query(Long.class).single();
            if (count > 0) {
                withData.add(table);
            }
        }
        return withData;
    }

    /** Where a KYC document lives: a legacy public URL, a private key, or both once relocated. */
    public record DocumentFiles(String url, String key) {}

    /** Archivos de los documentos KYC del local, para borrarlos también de los buckets. */
    public List<DocumentFiles> findDocumentFiles(Long storeId) {
        return jdbcClient.sql("SELECT document_url, document_key FROM store_documents WHERE store_id = :storeId")
                .param("storeId", storeId)
                .query((rs, row) -> new DocumentFiles(rs.getString("document_url"), rs.getString("document_key")))
                .list();
    }

    /** Nombre del negocio del que este local es la sucursal principal, si lo es (el negocio depende de ella). */
    public java.util.Optional<String> findBusinessNameByMainStore(Long storeId) {
        return jdbcClient.sql("SELECT name FROM businesses WHERE main_store_id = :storeId")
                .param("storeId", storeId).query(String.class).optional();
    }

    /**
     * Documentos de OTRAS sucursales que se emitieron con la empresa y la numeración de este local (negocio con NIT
     * compartido). Su historial depende de estos datos: el local no se puede eliminar mientras existan.
     */
    public long countDocumentsBilledForOtherStores(Long storeId) {
        long total = 0;
        for (String table : List.of("electronic_invoices", "electronic_credit_notes", "electronic_debit_notes")) {
            total += jdbcClient.sql("SELECT COUNT(*) FROM " + table
                            + " WHERE billing_store_id = :storeId AND store_id <> :storeId")
                    .param("storeId", storeId).query(Long.class).single();
        }
        return total;
    }

    /** Compras registradas desde fotos: sus fotos y registros son evidencia de auditoría y la aplicación no los borra. */
    public long countPurchaseInvoiceEvidence(Long storeId) {
        return jdbcClient.sql("SELECT COUNT(*) FROM purchase_invoice_audits WHERE store_id = :storeId")
                .param("storeId", storeId).query(Long.class).single();
    }

    /** Facturas electrónicas ya validadas ante la DIAN: son documentos fiscales y deben conservarse. */
    public long countValidatedInvoices(Long storeId) {
        return jdbcClient.sql("SELECT COUNT(*) FROM electronic_invoices WHERE store_id = :storeId AND status = 'VALIDATED'")
                .param("storeId", storeId).query(Long.class).single();
    }

    /**
     * Borra el local con todos sus datos (operación, configuración, documentos, personal), en orden de FKs.
     * Los ADMINISTRATOR del local no se eliminan: se desvinculan (store_id = NULL) y siguen siendo usuarios
     * verificados que el SUPER_ADMIN puede reasignar o eliminar desde el directorio. El resto del personal
     * (supervisores, vendedores) sí se elimina, porque solo existe dentro de ese local. Debe ejecutarse dentro
     * de una transacción.
     */
    public void purge(Long storeId) {
        String usersOfStore = "(SELECT id FROM users WHERE store_id = :storeId)";
        String staffOfStore = "(SELECT id FROM users WHERE store_id = :storeId AND role <> 'ADMINISTRATOR')";

        // Operación del local: de las hojas hacia las raíces.
        delete("DELETE FROM sale_return_items WHERE sale_return_id IN (SELECT id FROM sale_returns WHERE store_id = :storeId)", storeId);
        delete("DELETE FROM sale_returns WHERE store_id = :storeId", storeId);
        delete("DELETE FROM electronic_invoices WHERE store_id = :storeId", storeId);
        delete("DELETE FROM sale_item_components WHERE sale_item_id IN (SELECT si.id FROM sale_items si "
                + "JOIN sales s ON s.id = si.sale_id WHERE s.store_id = :storeId)", storeId);
        delete("DELETE FROM sale_correction_requests WHERE store_id = :storeId", storeId);
        delete("DELETE FROM sale_items WHERE sale_id IN (SELECT id FROM sales WHERE store_id = :storeId)", storeId);
        // Citas antes que clientes y servicios (FK); los servicios, después de los renglones de venta que los referencian.
        delete("DELETE FROM appointments WHERE store_id = :storeId", storeId);
        // Fiado: los movimientos cuelgan de la cuenta y la cuenta del cliente, y ambos de la venta/cliente que se borran después.
        delete("DELETE FROM credit_movements WHERE store_id = :storeId", storeId);
        delete("DELETE FROM credit_accounts WHERE store_id = :storeId", storeId);
        delete("DELETE FROM services WHERE store_id = :storeId", storeId);
        delete("DELETE FROM purchase_items WHERE purchase_id IN (SELECT id FROM purchases WHERE store_id = :storeId)", storeId);
        delete("DELETE FROM inventory_movements WHERE store_id = :storeId", storeId);
        delete("DELETE FROM sales WHERE store_id = :storeId", storeId);
        delete("DELETE FROM purchases WHERE store_id = :storeId", storeId);
        // Antes que productos y proveedores, a los que apuntan las equivalencias.
        delete("DELETE FROM purchase_line_aliases WHERE store_id = :storeId", storeId);
        // Combos point at products and presentations: they go first.
        delete("DELETE FROM combo_items WHERE combo_id IN (SELECT id FROM combos WHERE store_id = :storeId)", storeId);
        delete("DELETE FROM combos WHERE store_id = :storeId", storeId);
        delete("DELETE FROM promotions WHERE store_id = :storeId", storeId);
        delete("DELETE FROM product_promotions WHERE store_id = :storeId", storeId);
        delete("DELETE FROM product_presentations WHERE store_id = :storeId", storeId);
        delete("DELETE FROM product_lots WHERE store_id = :storeId", storeId);
        delete("DELETE FROM products WHERE store_id = :storeId", storeId);
        delete("DELETE FROM product_subcategories WHERE store_id = :storeId", storeId);
        delete("DELETE FROM customers WHERE store_id = :storeId", storeId);
        delete("DELETE FROM suppliers WHERE store_id = :storeId", storeId);

        // Personas: sesiones de todos, tokens de verificación solo del personal que se elimina.
        delete("DELETE FROM refresh_tokens WHERE user_id IN " + usersOfStore, storeId);
        delete("DELETE FROM password_reset_tokens WHERE user_id IN " + usersOfStore, storeId);
        delete("DELETE FROM email_verification_tokens WHERE user_id IN " + staffOfStore, storeId);
        delete("DELETE FROM users WHERE store_id = :storeId AND role <> 'ADMINISTRATOR'", storeId);
        delete("UPDATE users SET store_id = NULL WHERE store_id = :storeId", storeId);

        // Datos propios del local.
        delete("DELETE FROM notifications WHERE store_id = :storeId", storeId);
        delete("DELETE FROM audit_log WHERE store_id = :storeId", storeId);
        delete("DELETE FROM store_documents WHERE store_id = :storeId", storeId);
        delete("DELETE FROM store_templates WHERE store_id = :storeId", storeId);
        delete("DELETE FROM support_tickets WHERE store_id = :storeId", storeId);
        delete("DELETE FROM numbering_range_audit WHERE store_id = :storeId", storeId);
        // Los números asignados apuntan al rango: se borran antes que él, y los dos antes que el local.
        delete("DELETE FROM billing_document_number WHERE store_id = :storeId", storeId);
        delete("DELETE FROM billing_numbering_range WHERE store_id = :storeId", storeId);
        delete("DELETE FROM billing_company_registration WHERE store_id = :storeId", storeId);
        // Yearly document quota of the plan (V75): its grants first, then the pool.
        delete("DELETE FROM billing_document_quota_grants WHERE plan_store_id = :storeId", storeId);
        delete("DELETE FROM billing_document_quota WHERE plan_store_id = :storeId", storeId);
        delete("DELETE FROM store_billing_config WHERE store_id = :storeId", storeId);
        delete("DELETE FROM billing_company_profile WHERE store_id = :storeId", storeId);
        delete("DELETE FROM settings WHERE id = :storeId", storeId);
        delete("DELETE FROM purchase_import_settings WHERE store_id = :storeId", storeId);
        delete("DELETE FROM voice_assistant_stores WHERE store_id = :storeId", storeId);
        // Catalog files and public code; the R2 objects are left to the brochure orphan cleaner.
        delete("DELETE FROM store_brochure_files WHERE store_id = :storeId", storeId);
        delete("DELETE FROM store_brochure_links WHERE store_id = :storeId", storeId);
        // Suscripción del local (módulo subscriptions): solicitudes, historial y período, antes que el local.
        delete("DELETE FROM payment_attempts WHERE store_id = :storeId", storeId);
        delete("DELETE FROM plan_requests WHERE store_id = :storeId", storeId);
        delete("DELETE FROM subscription_events WHERE store_id = :storeId", storeId);
        delete("DELETE FROM store_subscriptions WHERE store_id = :storeId", storeId);
        delete("DELETE FROM stores WHERE id = :storeId", storeId);
    }

    /**
     * Electronic documents that exist, or may exist, at DIAN in production: a rejected one never counts, and a
     * validated one with no recorded environment (issued before it was stored) is treated as production.
     */
    public long countProductionDocuments(Long storeId) {
        long total = 0;
        for (String table : List.of("electronic_invoices", "electronic_credit_notes", "electronic_debit_notes")) {
            total += jdbcClient.sql("SELECT COUNT(*) FROM " + table + " WHERE store_id = :storeId AND status <> 'REJECTED' "
                            + "AND (environment = 'PRODUCTION' OR (environment IS NULL AND status = 'VALIDATED'))")
                    .param("storeId", storeId).query(Long.class).single();
        }
        return total;
    }

    /** Sales registered by the store. */
    public long countSales(Long storeId) {
        return jdbcClient.sql("SELECT COUNT(*) FROM sales WHERE store_id = :storeId")
                .param("storeId", storeId).query(Long.class).single();
    }

    /**
     * Deletes the sales and everything hanging from them (returns, corrections, documents, cash sessions and credit
     * movements), in foreign key order. Catalog, stock, customers, purchases and credit limits stay. Numbers already
     * assigned to documents are kept so a consecutive is never reused. Must run inside a transaction.
     */
    public void resetSales(Long storeId) {
        String salesOfStore = "(SELECT id FROM sales WHERE store_id = :storeId)";

        delete("DELETE FROM sale_return_items WHERE sale_return_id IN (SELECT id FROM sale_returns WHERE store_id = :storeId)", storeId);
        delete("DELETE FROM sale_returns WHERE store_id = :storeId", storeId);
        delete("DELETE FROM electronic_credit_notes WHERE store_id = :storeId", storeId);
        delete("DELETE FROM electronic_debit_notes WHERE store_id = :storeId", storeId);
        delete("DELETE FROM electronic_invoices WHERE store_id = :storeId", storeId);
        delete("DELETE FROM sale_correction_requests WHERE store_id = :storeId", storeId);
        delete("DELETE FROM sale_item_components WHERE sale_item_id IN (SELECT id FROM sale_items WHERE sale_id IN "
                + salesOfStore + ")", storeId);
        delete("DELETE FROM sale_items WHERE sale_id IN " + salesOfStore, storeId);
        delete("DELETE FROM sale_payments WHERE sale_id IN " + salesOfStore, storeId);
        delete("DELETE FROM credit_movements WHERE store_id = :storeId", storeId);
        delete("UPDATE credit_accounts SET balance = 0, updated_at = CURRENT_TIMESTAMP WHERE store_id = :storeId", storeId);
        delete("DELETE FROM sales WHERE store_id = :storeId", storeId);
        delete("DELETE FROM cash_movements WHERE store_id = :storeId", storeId);
        delete("DELETE FROM cash_session_totals WHERE session_id IN (SELECT id FROM cash_sessions WHERE store_id = :storeId)", storeId);
        delete("DELETE FROM cash_sessions WHERE store_id = :storeId", storeId);
    }

    /**
     * Deletes every product of the store with its inventory and all the history hanging from them: sales (see
     * {@link #resetSales}), purchases, stock movements, lots, presentations and combos. Customers, suppliers,
     * subcategories and configuration stay. Must run inside a transaction.
     */
    public void resetCatalog(Long storeId) {
        resetSales(storeId);
        delete("DELETE FROM inventory_movements WHERE store_id = :storeId", storeId);
        delete("DELETE FROM purchase_items WHERE purchase_id IN (SELECT id FROM purchases WHERE store_id = :storeId)", storeId);
        delete("DELETE FROM purchases WHERE store_id = :storeId", storeId);
        delete("DELETE FROM purchase_line_aliases WHERE store_id = :storeId", storeId);
        delete("DELETE FROM combo_items WHERE combo_id IN (SELECT id FROM combos WHERE store_id = :storeId)", storeId);
        delete("DELETE FROM combos WHERE store_id = :storeId", storeId);
        delete("DELETE FROM product_promotions WHERE store_id = :storeId", storeId);
        delete("DELETE FROM product_presentations WHERE store_id = :storeId", storeId);
        delete("DELETE FROM product_lots WHERE store_id = :storeId", storeId);
        delete("DELETE FROM products WHERE store_id = :storeId", storeId);
    }

    /** Products of the store, active or not. */
    public long countProducts(Long storeId) {
        return jdbcClient.sql("SELECT COUNT(*) FROM products WHERE store_id = :storeId")
                .param("storeId", storeId).query(Long.class).single();
    }

    private void delete(String sql, Long storeId) {
        jdbcClient.sql(sql).param("storeId", storeId).update();
    }
}
