package com.cleanfresh.ms_cleanfresh_orders.catalog;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** El catálogo no respondió: la orden no cambia de estado, para no aceptar sin haber reservado el cupo (503). */
public class CatalogoNoDisponibleException extends ResponseStatusException {

    public CatalogoNoDisponibleException(String mensaje, Throwable causa) {
        super(HttpStatus.SERVICE_UNAVAILABLE, mensaje, causa);
    }
}
