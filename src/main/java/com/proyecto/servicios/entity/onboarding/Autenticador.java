package com.proyecto.servicios.entity.onboarding;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/** Google Authenticator vinculado a un usuario. El secreto se guarda cifrado. */
@Entity
@Table(name = "autenticadores", schema = "onboarding")
@Getter
@Setter
public class Autenticador {

    @Id
    @Column(name = "usuario_id")
    private Integer usuarioId;

    @Column(name = "secreto_cifrado", nullable = false, length = 255)
    private String secretoCifrado;

    /** Se activa cuando el usuario escribe su primer codigo correcto. */
    @Column(name = "activo", nullable = false)
    private boolean activo;

    /** Ultimo periodo de 30 s usado: un codigo no se acepta dos veces. */
    @Column(name = "ultimo_paso")
    private Long ultimoPaso;

    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private OffsetDateTime fechaCreacion;

    @Column(name = "fecha_activacion")
    private OffsetDateTime fechaActivacion;
}
