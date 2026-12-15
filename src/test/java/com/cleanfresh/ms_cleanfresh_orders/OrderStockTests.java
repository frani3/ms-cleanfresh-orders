package com.cleanfresh.ms_cleanfresh_orders;

import com.cleanfresh.ms_cleanfresh_orders.catalog.CatalogoNoDisponibleException;
import com.cleanfresh.ms_cleanfresh_orders.catalog.CupoCatalogo;
import com.cleanfresh.ms_cleanfresh_orders.catalog.SinCuposException;
import com.cleanfresh.ms_cleanfresh_orders.catalog.TransicionInvalidaException;
import com.cleanfresh.ms_cleanfresh_orders.dto.OrderRequest;
import com.cleanfresh.ms_cleanfresh_orders.dto.OrderResponse;
import com.cleanfresh.ms_cleanfresh_orders.entity.OrderEntity;
import com.cleanfresh.ms_cleanfresh_orders.repository.OrderJpaRepository;
import com.cleanfresh.ms_cleanfresh_orders.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Spec 048: el flujo de estados es estricto y aceptar o cancelar mueve el stock del catálogo. */
@SpringBootTest
class OrderStockTests {

    private static final List<String> ESTADOS = List.of("CREADO", "ACEPTADO", "EN_PREPARACION", "DESPACHADO", "ENTREGADO", "CANCELADO");
    private static final AtomicInteger CONTADOR = new AtomicInteger();

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderJpaRepository repository;

    @MockitoBean
    private CupoCatalogo cupos;

    private OrderResponse nueva() {
        return orderService.create(new OrderRequest("Cliente Stock", "Planchado", 9500.0, "Providencia"));
    }

    /** Una orden que ya está en {@code estado}, sin pasar por el flujo (sin haber reservado stock). */
    private String ordenEn(String estado) {
        OrderEntity orden = new OrderEntity("TEST-" + CONTADOR.incrementAndGet(), "Cliente Estado", "Planchado", estado,
                LocalDate.now(), 9500.0, "Providencia");
        return repository.save(orden).getNumeroOrden();
    }

    @Test
    void soloSePermitenLasTransicionesDelFlujoDelCaso() {
        for (String desde : ESTADOS) {
            for (String hacia : ESTADOS) {
                if (desde.equals(hacia)) {
                    continue;
                }
                String numero = ordenEn(desde);
                boolean permitida = OrderService.TRANSICIONES.get(desde).contains(hacia);
                if (permitida) {
                    assertEquals(hacia, orderService.cambiarEstado(numero, hacia).orElseThrow().estado(), desde + " -> " + hacia);
                } else {
                    assertThrows(TransicionInvalidaException.class, () -> orderService.cambiarEstado(numero, hacia), desde + " -> " + hacia);
                    assertEquals(desde, repository.findByNumeroOrden(numero).orElseThrow().getEstado(), "no debe cambiar");
                }
            }
        }
    }

    @Test
    void elFlujoCompletoSeRecorreEnOrden() {
        String numero = nueva().numeroOrden();

        for (String estado : List.of("ACEPTADO", "EN_PREPARACION", "DESPACHADO", "ENTREGADO")) {
            assertEquals(estado, orderService.cambiarEstado(numero, estado).orElseThrow().estado());
        }
    }

    @Test
    void repetirElEstadoActualNoEsUnErrorNiVuelveAReservar() {
        String numero = nueva().numeroOrden();

        orderService.cambiarEstado(numero, "ACEPTADO");
        orderService.cambiarEstado(numero, "ACEPTADO");

        verify(cupos, times(1)).reservar("Planchado", "Providencia");
    }

    @Test
    void aceptarDescuentaUnCupoDelServicioYLaSucursalDeLaOrden() {
        String numero = nueva().numeroOrden();

        orderService.cambiarEstado(numero, "ACEPTADO");

        verify(cupos).reservar("Planchado", "Providencia");
        assertTrue(repository.findByNumeroOrden(numero).orElseThrow().isStockReservado());
    }

    @Test
    void sinCuposLaOrdenNoSeAceptaYSigueCreada() {
        doThrow(new SinCuposException("Sin cupos de Planchado en Providencia")).when(cupos).reservar(anyString(), anyString());
        String numero = nueva().numeroOrden();

        assertThrows(SinCuposException.class, () -> orderService.cambiarEstado(numero, "ACEPTADO"));

        OrderEntity orden = repository.findByNumeroOrden(numero).orElseThrow();
        assertEquals("CREADO", orden.getEstado());
        assertFalse(orden.isStockReservado());
    }

    @Test
    void conElCatalogoCaidoLaOrdenNoSeAceptaYSigueCreada() {
        doThrow(new CatalogoNoDisponibleException("El catálogo no está disponible", new RuntimeException("conexión rechazada")))
                .when(cupos).reservar(anyString(), anyString());
        String numero = nueva().numeroOrden();

        CatalogoNoDisponibleException error = assertThrows(CatalogoNoDisponibleException.class,
                () -> orderService.cambiarEstado(numero, "ACEPTADO"));

        assertEquals(503, error.getStatusCode().value());
        assertEquals("CREADO", repository.findByNumeroOrden(numero).orElseThrow().getEstado());
    }

    @Test
    void cancelarUnaOrdenAceptadaDevuelveElCupo() {
        String numero = nueva().numeroOrden();
        orderService.cambiarEstado(numero, "ACEPTADO");

        orderService.cambiarEstado(numero, "CANCELADO");

        verify(cupos).liberar("Planchado", "Providencia");
        assertFalse(repository.findByNumeroOrden(numero).orElseThrow().isStockReservado());
    }

    @Test
    void cancelarUnaOrdenEnPreparacionTambienDevuelveElCupo() {
        String numero = nueva().numeroOrden();
        orderService.cambiarEstado(numero, "ACEPTADO");
        orderService.cambiarEstado(numero, "EN_PREPARACION");

        orderService.cambiarEstado(numero, "CANCELADO");

        verify(cupos).liberar("Planchado", "Providencia");
    }

    @Test
    void cancelarUnaOrdenQueNuncaReservoNoToCaElStock() {
        String numero = nueva().numeroOrden();

        orderService.cambiarEstado(numero, "CANCELADO");

        verify(cupos, never()).liberar(anyString(), anyString());
    }

    @Test
    void cancelarUnaOrdenAnteriorALaSpecQueYaEstabaAceptadaNoInventaUnCupo() {
        // como las órdenes de ejemplo: ACEPTADO desde antes de que existiera el stock, sin cupo descontado
        String numero = ordenEn("ACEPTADO");

        orderService.cambiarEstado(numero, "CANCELADO");

        verify(cupos, never()).liberar(anyString(), anyString());
        assertEquals("CANCELADO", repository.findByNumeroOrden(numero).orElseThrow().getEstado());
    }
}
