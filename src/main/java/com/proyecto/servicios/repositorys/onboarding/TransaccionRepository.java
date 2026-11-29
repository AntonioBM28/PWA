package com.proyecto.servicios.repositorys.onboarding;

import com.proyecto.servicios.entity.onboarding.Transaccion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

/** Compras registradas. Las busquedas del historial se arman con TransaccionSpecifications. */
public interface TransaccionRepository extends JpaRepository<Transaccion, UUID>, JpaSpecificationExecutor<Transaccion> {

    Optional<Transaccion> findByClienteIdAndClaveIdempotencia(Integer clienteId, String claveIdempotencia);

    @Query("select t from Transaccion t where t.clienteId = :clienteId and t.claveIdempotencia = :clave")
    Optional<Transaccion> buscarPorClave(@Param("clienteId") Integer clienteId, @Param("clave") String clave);
}
