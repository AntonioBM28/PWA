-- =====================================================================
-- Catalogo de ocupaciones especificas
--
-- Las categorias generales (empleado del sector privado, oficio, etc.) se
-- reemplazan por ocupaciones concretas (ingeniero en sistemas, contador...).
-- Las que tienen un equivalente directo se convierten; las demas quedan
-- como 'OTRA' para que el cliente elija la suya al editar su perfil.
-- =====================================================================

ALTER TABLE onboarding.clientes DROP CONSTRAINT ck_clientes_ocupacion;

UPDATE onboarding.clientes SET ocupacion = CASE ocupacion
    WHEN 'AGROPECUARIO'              THEN 'AGRICULTOR'
    WHEN 'FUERZAS_ARMADAS_SEGURIDAD' THEN 'POLICIA'
    WHEN 'PROFESIONAL_DE_LA_SALUD'   THEN 'MEDICO'
    ELSE 'OTRA'
END
WHERE ocupacion IN (
    'EMPLEADO_SECTOR_PRIVADO', 'PROFESIONISTA_INDEPENDIENTE', 'TRABAJADOR_POR_CUENTA_PROPIA',
    'OFICIO_TECNICO', 'PROFESIONAL_DE_LA_SALUD', 'FUERZAS_ARMADAS_SEGURIDAD', 'AGROPECUARIO');

ALTER TABLE onboarding.clientes
    ADD CONSTRAINT ck_clientes_ocupacion CHECK (ocupacion IN (
        'INGENIERO_SISTEMAS', 'INGENIERO_SOFTWARE', 'INGENIERO_ELECTRICO', 'INGENIERO_ELECTRONICO',
        'INGENIERO_MECANICO', 'INGENIERO_MECATRONICO', 'INGENIERO_INDUSTRIAL', 'INGENIERO_CIVIL',
        'INGENIERO_QUIMICO', 'INGENIERO_AGRONOMO', 'PROGRAMADOR', 'TECNICO_SOPORTE', 'ARQUITECTO',
        'CONTADOR', 'ADMINISTRADOR', 'ECONOMISTA', 'ACTUARIO', 'MERCADOLOGO', 'EMPRESARIO',
        'COMERCIANTE', 'VENDEDOR',
        'MEDICO', 'ENFERMERO', 'DENTISTA', 'PSICOLOGO', 'NUTRIOLOGO', 'QUIMICO_FARMACEUTICO', 'VETERINARIO',
        'ABOGADO', 'DOCENTE', 'DISENADOR_GRAFICO', 'COMUNICOLOGO',
        'ELECTRICISTA', 'MECANICO_AUTOMOTRIZ', 'PLOMERO', 'CARPINTERO', 'ALBANIL', 'CHOFER', 'CHEF',
        'ESTILISTA', 'AGRICULTOR',
        'SERVIDOR_PUBLICO', 'MILITAR', 'POLICIA',
        'ESTUDIANTE', 'HOGAR', 'JUBILADO_PENSIONADO', 'DESEMPLEADO', 'OTRA'));
