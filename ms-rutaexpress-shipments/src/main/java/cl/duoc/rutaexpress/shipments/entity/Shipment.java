package cl.duoc.rutaexpress.shipments.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "shipments")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Shipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String origen;

    @Column(nullable = false)
    private String destino;

    @Column(name = "peso_kg", nullable = false)
    private BigDecimal pesoKg;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ShipmentStatus estado;

    @Column(name = "cliente_nombre", nullable = false)
    private String clienteNombre;

    /**
     * Identifica al cliente: a este correo se le notifican los cambios de
     * estado y es el que filtra "mis envios" para el rol Cliente. Nullable en
     * la base para no romper los envios creados antes de agregar la columna.
     */
    @Column(name = "cliente_email")
    private String clienteEmail;

    /**
     * Servicio del catalogo (ms-rutaexpress-catalog) con el que se despacha el
     * envio. Opcional: los envios creados antes de existir este campo, o sin
     * servicio elegido, quedan en null. No es FK: catalog tiene su propio dominio.
     */
    @Column(name = "service_id")
    private Long serviceId;

    /**
     * Nombre del servicio tal como se eligio al crear el envio (lo envia el
     * frontend junto con serviceId). Se guarda aqui y viaja en el evento para
     * que los consumidores (report) no dependan de catalog: si luego el servicio
     * se renombra o elimina, el envio conserva el nombre con que se despacho.
     */
    @Column(name = "service_name")
    private String serviceName;

    @CreationTimestamp
    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private LocalDateTime fechaCreacion;

}
