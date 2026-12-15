package com.cleanfresh.ms_cleanfresh_orders.catalog;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** No se puede aceptar la orden: no quedan cupos o el servicio no está en el catálogo de esa sucursal (409). */
public class SinCuposException extends ResponseStatusException {

    public SinCuposException(String mensaje) {
        super(HttpStatus.CONFLICT, mensaje);
    }
}
