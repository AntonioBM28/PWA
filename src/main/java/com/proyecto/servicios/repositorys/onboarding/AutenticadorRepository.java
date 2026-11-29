package com.proyecto.servicios.repositorys.onboarding;

import com.proyecto.servicios.entity.onboarding.Autenticador;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface AutenticadorRepository extends JpaRepository<Autenticador, Integer> {

    /** Bloquea la fila al validar: dos peticiones con el mismo codigo no pueden pasar las dos. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Autenticador a where a.usuarioId = :usuarioId")
    Optional<Autenticador> bloquear(@Param("usuarioId") Integer usuarioId);
}
