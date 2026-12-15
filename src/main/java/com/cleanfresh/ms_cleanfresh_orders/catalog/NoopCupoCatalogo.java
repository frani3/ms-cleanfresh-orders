package com.cleanfresh.ms_cleanfresh_orders.catalog;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Sin control de stock ({@code CATALOG_STOCK_ENABLED=false}): para pruebas o desarrollo sin el catálogo levantado. */
@Component
@ConditionalOnProperty(name = "app.catalog.stock-enabled", havingValue = "false")
public class NoopCupoCatalogo implements CupoCatalogo {

    @Override
    public void reservar(String servicio, String sucursal) {
        // sin efecto
    }

    @Override
    public void liberar(String servicio, String sucursal) {
        // sin efecto
    }
}
