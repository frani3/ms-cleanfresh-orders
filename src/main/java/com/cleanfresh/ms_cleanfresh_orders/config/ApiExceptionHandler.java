package com.cleanfresh.ms_cleanfresh_orders.config;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Los errores que este servicio decide a propósito (404, 409, 503...) llevan su motivo en {@code message}
 * ("Sin cupos de Planchado en Providencia"); el BFF lo reenvía y la pantalla se lo muestra al usuario (Specs 048 y 050).
 * Los errores inesperados no pasan por acá: siguen sin exponer detalles.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> respuestaDeError(ResponseStatusException error) {
        HttpStatusCode codigo = error.getStatusCode();
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("status", codigo.value());
        cuerpo.put("error", HttpStatus.resolve(codigo.value()) != null ? HttpStatus.resolve(codigo.value()).getReasonPhrase() : "Error");
        cuerpo.put("message", error.getReason() == null ? "" : error.getReason());
        return ResponseEntity.status(codigo).body(cuerpo);
    }
}
