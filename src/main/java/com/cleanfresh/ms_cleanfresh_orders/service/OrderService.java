package com.cleanfresh.ms_cleanfresh_orders.service;

import com.cleanfresh.ms_cleanfresh_orders.catalog.CupoCatalogo;
import com.cleanfresh.ms_cleanfresh_orders.catalog.TransicionInvalidaException;
import com.cleanfresh.ms_cleanfresh_orders.dto.OrderRequest;
import com.cleanfresh.ms_cleanfresh_orders.dto.OrderResponse;
import com.cleanfresh.ms_cleanfresh_orders.entity.OrderEntity;
import com.cleanfresh.ms_cleanfresh_orders.repository.OrderJpaRepository;
import com.cleanfresh.ms_cleanfresh_orders.event.Actor;
import com.cleanfresh.ms_cleanfresh_orders.event.OrdenCreadaEvent;
import com.cleanfresh.ms_cleanfresh_orders.event.OrdenEstadoEvent;
import com.cleanfresh.ms_cleanfresh_orders.event.OrdenListaEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class OrderService {

    public static final Set<String> ESTADOS_VALIDOS =
            Set.of("CREADO", "ACEPTADO", "EN_PREPARACION", "DESPACHADO", "ENTREGADO", "CANCELADO");

    // Estado en el que una orden se considera "lista" para avisar al cliente.
    private static final String ESTADO_LISTO = "DESPACHADO";
    // Estados que le avisan al Cliente con ORDEN_ESTADO (DESPACHADO tiene ORDEN_LISTA).
    private static final Set<String> ESTADOS_CON_AVISO = Set.of("ACEPTADO", "EN_PREPARACION", "ENTREGADO", "CANCELADO");

    /**
     * Flujo del caso (Spec 048): solo se avanza en orden y se puede cancelar hasta antes de despachar. Por eso no se
     * puede despachar una orden que no pasó por ACEPTADO. ENTREGADO y CANCELADO son finales.
     */
    public static final Map<String, Set<String>> TRANSICIONES = Map.of(
            "CREADO", Set.of("ACEPTADO", "CANCELADO"),
            "ACEPTADO", Set.of("EN_PREPARACION", "CANCELADO"),
            "EN_PREPARACION", Set.of("DESPACHADO", "CANCELADO"),
            "DESPACHADO", Set.of("ENTREGADO"),
            "ENTREGADO", Set.of(),
            "CANCELADO", Set.of());

    private final OrderJpaRepository repository;
    private final ApplicationEventPublisher events;
    private final CupoCatalogo cupos;

    public OrderService(OrderJpaRepository repository, ApplicationEventPublisher events, CupoCatalogo cupos) {
        this.repository = repository;
        this.events = events;
        this.cupos = cupos;
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> findAll() {
        return repository.findAllByOrderByIdAsc().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public Optional<OrderResponse> findById(Long id) {
        return repository.findById(id).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> findByEstado(String estado) {
        return repository.findByEstadoIgnoreCaseOrderByIdAsc(estado).stream().map(this::toResponse).toList();
    }

    @Transactional
    public OrderResponse create(OrderRequest request) {
        return create(request, Actor.DESCONOCIDO);
    }

    /** {@code actor} es quien hizo la solicitud (auditoría, Spec 044); sin dato, se toma al cliente de la orden. */
    @Transactional
    public OrderResponse create(OrderRequest request, Actor actor) {
        OrderEntity nueva = new OrderEntity(
                null,
                request.cliente(),
                request.servicio(),
                "CREADO",
                LocalDate.now(),
                request.total(),
                request.sucursal()
        );
        // Un nombre en blanco se trata como "sin nombre": la pantalla usa cliente.
        String nombre = request.clienteNombre() == null ? "" : request.clienteNombre().trim();
        nueva.setClienteNombre(nombre.isEmpty() ? null : nombre);
        // Microsegundos, que es lo que guarda la base: así la respuesta al crear y las lecturas siguientes coinciden.
        nueva.setFechaHora(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
        OrderEntity order = repository.save(nueva);
        // El N° de orden se deriva del id que asigna la base; al ser una entidad
        // gestionada, el cambio se guarda solo al cerrar la transacción.
        order.setNumeroOrden(String.format("ORD-%04d", order.getId()));
        OrderResponse response = toResponse(order);
        // Se publica en RabbitMQ recién cuando la transacción se confirma (ver OrdenEventListener).
        Actor quien = Actor.DESCONOCIDO.equals(actor) ? new Actor(request.cliente(), null) : actor;
        events.publishEvent(new OrdenCreadaEvent(response, quien));
        return response;
    }

    /**
     * Cambia el estado de la orden. Devuelve vacío si no existe y lanza
     * IllegalArgumentException si el estado no es uno de ESTADOS_VALIDOS, y
     * TransicionInvalidaException (409) si el salto no está en {@link #TRANSICIONES}. Aceptar descuenta un
     * cupo del catálogo (409 sin cupos, 503 si no responde) y cancelar una orden con cupo reservado lo devuelve. Cada
     * cambio real de estado le avisa al Cliente (tras confirmarse la transacción):
     * al pasar a DESPACHADO publica ORDEN_LISTA (aviso y boleta) y a ACEPTADO,
     * EN_PREPARACION, ENTREGADO o CANCELADO, ORDEN_ESTADO (Spec 035). Repetir el
     * estado actual no avisa de nuevo, y volver a CREADO no genera aviso.
     */
    @Transactional
    public Optional<OrderResponse> cambiarEstado(String numeroOrden, String estado) {
        return cambiarEstado(numeroOrden, estado, Actor.DESCONOCIDO);
    }

    /** {@code actor} es quien hizo el cambio (auditoría, Spec 044). */
    @Transactional
    public Optional<OrderResponse> cambiarEstado(String numeroOrden, String estado, Actor actor) {
        String nuevo = estado == null ? "" : estado.trim().toUpperCase();
        if (!ESTADOS_VALIDOS.contains(nuevo)) {
            throw new IllegalArgumentException("Estado inválido: " + estado);
        }
        return repository.findByNumeroOrden(numeroOrden).map(order -> {
            String actual = order.getEstado();
            boolean cambio = !nuevo.equals(actual);
            if (cambio) {
                if (!TRANSICIONES.getOrDefault(actual, Set.of()).contains(nuevo)) {
                    throw new TransicionInvalidaException(numeroOrden, actual, nuevo);
                }
                ajustarStock(order, nuevo);
            }
            order.setEstado(nuevo);
            OrderResponse response = toResponse(order);
            if (cambio && ESTADO_LISTO.equals(nuevo)) {
                events.publishEvent(new OrdenListaEvent(response, actor));
            } else if (cambio && ESTADOS_CON_AVISO.contains(nuevo)) {
                events.publishEvent(new OrdenEstadoEvent(response, actor));
            }
            return response;
        });
    }

    /**
     * Stock (Spec 048): aceptar descuenta 1 cupo y cancelar una orden que lo había descontado lo devuelve. Se hace antes de
     * guardar el estado: si el catálogo dice que no hay cupos (409) o no responde (503), la orden no cambia.
     */
    private void ajustarStock(OrderEntity order, String nuevo) {
        if ("ACEPTADO".equals(nuevo)) {
            cupos.reservar(order.getServicio(), order.getSucursal());
            order.setStockReservado(true);
        } else if ("CANCELADO".equals(nuevo) && order.isStockReservado()) {
            cupos.liberar(order.getServicio(), order.getSucursal());
            order.setStockReservado(false);
        }
    }

    private OrderResponse toResponse(OrderEntity order) {
        return new OrderResponse(
                order.getId(),
                order.getNumeroOrden(),
                order.getCliente(),
                order.getServicio(),
                order.getEstado(),
                order.getFecha().toString(),
                order.getTotal(),
                order.getSucursal(),
                order.getClienteNombre(),
                order.getFechaHora() == null ? null : order.getFechaHora().toString()
        );
    }
}
