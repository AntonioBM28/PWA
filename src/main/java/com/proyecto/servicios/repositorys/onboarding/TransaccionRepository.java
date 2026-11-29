package com.proyecto.servicios.repositorys.onboarding;

import com.proyecto.servicios.entity.onboarding.Transaccion;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Compras registradas. Las busquedas del historial se arman con TransaccionSpecifications. */
public interface TransaccionRepository extends JpaRepository<Transaccion, UUID>, JpaSpecificationExecutor<Transaccion> {

    Optional<Transaccion> findByClienteIdAndClaveIdempotencia(Integer clienteId, String claveIdempotencia);

    @Query("select t from Transaccion t where t.clienteId = :clienteId and t.claveIdempotencia = :clave")
    Optional<Transaccion> buscarPorClave(@Param("clienteId") Integer clienteId, @Param("clave") String clave);

    /** Cuantas veces se solicito un producto (sin importar si la compra se aprobo). */
    interface ProductoSolicitado {
        Integer getIdProducto();

        Long getSolicitudes();
    }

    /**
     * Productos con mas solicitudes de compra desde una fecha, de todos los clientes. Solo
     * devuelve el id y el conteo: ningun dato de los clientes ni de sus operaciones.
     */
    @Query("select t.idProducto as idProducto, count(t) as solicitudes from Transaccion t "
            + "where t.idProducto is not null and t.fechaCreacion >= :desde "
            + "group by t.idProducto order by count(t) desc, t.idProducto")
    List<ProductoSolicitado> masSolicitados(@Param("desde") OffsetDateTime desde, Pageable pagina);
}
