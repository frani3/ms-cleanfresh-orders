package com.cleanfresh.ms_cleanfresh_orders.catalog;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** El salto de estado no está permitido por el flujo del caso (409), por ejemplo despachar una orden que no se aceptó. */
public class TransicionInvalidaException extends ResponseStatusException {

    public TransicionInvalidaException(String numeroOrden, String desde, String hacia) {
        super(HttpStatus.CONFLICT, "No se puede pasar la orden " + numeroOrden + " de " + desde + " a " + hacia);
    }
}
