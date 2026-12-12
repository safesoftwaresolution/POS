package com.sciencebot.pos.sales;

/** Qué se vendió en una línea: un producto del inventario, un servicio del catálogo (sin stock) o un combo de productos. */
public enum SaleItemType {
    PRODUCT,
    SERVICE,
    COMBO
}
