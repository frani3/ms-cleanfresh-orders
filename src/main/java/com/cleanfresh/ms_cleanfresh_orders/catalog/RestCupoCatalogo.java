package com.cleanfresh.ms_cleanfresh_orders.catalog;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.Map;

/**
 * Llama al catálogo por HTTP. En AWS vive en la misma red de Docker que {@code orders} ({@code http://catalog:8082}); la URL
 * sale de {@code CATALOG_SERVICE_URL}. Con tiempos acotados, para que un catálogo caído devuelva 503 pronto en vez de colgar la orden.
 */
@Component
@ConditionalOnProperty(name = "app.catalog.stock-enabled", havingValue = "true", matchIfMissing = true)
public class RestCupoCatalogo implements CupoCatalogo {

    private static final Logger log = LoggerFactory.getLogger(RestCupoCatalogo.class);

    private final RestClient client;

    public RestCupoCatalogo(@Value("${app.catalog.base-url:http://localhost:8082}") String baseUrl) {
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(Duration.ofSeconds(2));
        fabrica.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(fabrica).build();
    }

    @Override
    public void reservar(String servicio, String sucursal) {
        try {
            enviar("/api/catalog/cupos/reservar", servicio, sucursal);
        } catch (RestClientResponseException e) {
            int codigo = e.getStatusCode().value();
            if (codigo == 409) {
                throw new SinCuposException("Sin cupos de " + servicio + " en " + sucursal);
            }
            if (codigo == 404) {
                throw new SinCuposException("El servicio " + servicio + " no está en el catálogo de " + sucursal);
            }
            throw noDisponible(e);
        } catch (RestClientException e) {
            throw noDisponible(e);
        }
    }

    @Override
    public void liberar(String servicio, String sucursal) {
        try {
            enviar("/api/catalog/cupos/liberar", servicio, sucursal);
        } catch (RestClientResponseException e) {
            // 404: el servicio se eliminó del catálogo después de aceptarse la orden; no hay cupo que devolver.
            if (e.getStatusCode().value() == 404) {
                log.warn("No se devolvió el cupo de {} en {}: ya no está en el catálogo", servicio, sucursal);
                return;
            }
            throw noDisponible(e);
        } catch (RestClientException e) {
            throw noDisponible(e);
        }
    }

    private void enviar(String ruta, String servicio, String sucursal) {
        client.post().uri(ruta)
                .body(Map.of("servicio", servicio, "sucursal", sucursal))
                .retrieve()
                .toBodilessEntity();
    }

    private CatalogoNoDisponibleException noDisponible(Exception causa) {
        log.error("El catálogo no pudo atender la reserva o la devolución de un cupo: {}", causa.getMessage());
        return new CatalogoNoDisponibleException("El catálogo no está disponible: no se pudo actualizar el stock", causa);
    }
}
