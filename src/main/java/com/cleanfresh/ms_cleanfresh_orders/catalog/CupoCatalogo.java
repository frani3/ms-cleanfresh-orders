package com.cleanfresh.ms_cleanfresh_orders.catalog;

/**
 * Stock del catálogo (Spec 048): aceptar una orden descuenta 1 cupo del servicio en su sucursal y cancelar una orden que
 * ya lo había descontado lo devuelve. {@code orders} no guarda stock: se lo pide a {@code ms-cleanfresh-catalog}.
 */
public interface CupoCatalogo {

    /** Descuenta 1 cupo. Lanza {@link SinCuposException} si no hay o no existe el servicio, y {@link CatalogoNoDisponibleException} si el catálogo no responde. */
    void reservar(String servicio, String sucursal);

    /** Devuelve 1 cupo. Lanza {@link CatalogoNoDisponibleException} si el catálogo no responde. */
    void liberar(String servicio, String sucursal);
}
