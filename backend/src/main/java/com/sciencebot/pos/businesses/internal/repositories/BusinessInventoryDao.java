package com.sciencebot.pos.businesses.internal.repositories;

import com.sciencebot.pos.businesses.BranchInventoryDto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Read-only stock listing across the branches of one business (same exception as {@link BusinessStatsDao}). The store
 * ids always come from the business of the authenticated owner.
 */
@Repository
public class BusinessInventoryDao {

    private static final String WHERE = """
            FROM products p
            WHERE p.store_id IN (:storeIds) AND p.active = TRUE
              AND (LOWER(p.name) LIKE :q OR LOWER(p.internal_code) LIKE :q OR LOWER(COALESCE(p.barcode, '')) LIKE :q)
            """;

    private final JdbcClient jdbcClient;

    public BusinessInventoryDao(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public long count(Collection<Long> storeIds, String pattern) {
        return jdbcClient.sql("SELECT COUNT(p.id) " + WHERE)
                .param("storeIds", storeIds).param("q", pattern)
                .query(Long.class).single();
    }

    public List<BranchInventoryDto.Item> items(Collection<Long> storeIds, Map<Long, String> storeNames, String pattern,
                                               long offset, int limit) {
        return jdbcClient.sql("SELECT p.id, p.store_id, p.internal_code, p.barcode, p.name, p.quantity_available, "
                        + "p.min_stock, p.purchase_price, p.sale_price " + WHERE
                        + "ORDER BY LOWER(p.name), p.store_id, p.id LIMIT :limit OFFSET :offset")
                .param("storeIds", storeIds).param("q", pattern).param("limit", limit).param("offset", offset)
                .query((rs, i) -> new BranchInventoryDto.Item(rs.getLong("store_id"), storeNames.get(rs.getLong("store_id")),
                        rs.getLong("id"), rs.getString("internal_code"), rs.getString("barcode"), rs.getString("name"),
                        rs.getInt("quantity_available"), rs.getInt("min_stock"), rs.getBigDecimal("purchase_price"),
                        rs.getBigDecimal("sale_price")))
                .list();
    }
}
