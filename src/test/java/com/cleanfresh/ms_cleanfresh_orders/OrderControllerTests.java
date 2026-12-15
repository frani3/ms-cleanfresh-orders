package com.cleanfresh.ms_cleanfresh_orders;

import com.cleanfresh.ms_cleanfresh_orders.dto.OrderRequest;
import com.cleanfresh.ms_cleanfresh_orders.dto.OrderResponse;
import com.cleanfresh.ms_cleanfresh_orders.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OrderControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OrderService orderService;

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    private com.cleanfresh.ms_cleanfresh_orders.catalog.CupoCatalogo cupos;

    private OrderResponse nuevaOrden() {
        return orderService.create(new OrderRequest("Cliente Http", "Planchado", 9500.0, "Providencia"));
    }

    @Test
    void cambiarEstadoDevuelveLaOrdenActualizada() throws Exception {
        OrderResponse orden = nuevaOrden();

        mockMvc.perform(put("/api/orders/{n}/estado", orden.numeroOrden())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"aceptado\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.numeroOrden").value(orden.numeroOrden()))
                .andExpect(jsonPath("$.estado").value("ACEPTADO"));
    }

    @Test
    void estadoFueraDelFlujoDevuelve400() throws Exception {
        OrderResponse orden = nuevaOrden();

        mockMvc.perform(put("/api/orders/{n}/estado", orden.numeroOrden())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"VOLANDO\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void despacharUnaOrdenQueNoSeAceptoDevuelve409() throws Exception {
        OrderResponse orden = nuevaOrden();

        mockMvc.perform(put("/api/orders/{n}/estado", orden.numeroOrden())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"DESPACHADO\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("No se puede pasar la orden " + orden.numeroOrden() + " de CREADO a DESPACHADO"));
    }

    @Test
    void sinCuposAceptarDevuelve409() throws Exception {
        org.mockito.Mockito.doThrow(new com.cleanfresh.ms_cleanfresh_orders.catalog.SinCuposException("Sin cupos de Planchado en Providencia"))
                .when(cupos).reservar(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
        OrderResponse orden = nuevaOrden();

        mockMvc.perform(put("/api/orders/{n}/estado", orden.numeroOrden())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"ACEPTADO\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Sin cupos de Planchado en Providencia"));
    }

    @Test
    void conElCatalogoCaidoAceptarDevuelve503() throws Exception {
        org.mockito.Mockito.doThrow(new com.cleanfresh.ms_cleanfresh_orders.catalog.CatalogoNoDisponibleException("caído", new RuntimeException()))
                .when(cupos).reservar(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
        OrderResponse orden = nuevaOrden();

        mockMvc.perform(put("/api/orders/{n}/estado", orden.numeroOrden())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"ACEPTADO\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("caído"));
    }

    @Test
    void ordenInexistenteDevuelve404() throws Exception {
        mockMvc.perform(put("/api/orders/ORD-9999/estado")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"ACEPTADO\"}"))
                .andExpect(status().isNotFound());
    }
}
