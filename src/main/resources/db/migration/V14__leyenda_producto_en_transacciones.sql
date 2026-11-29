-- =====================================================================
-- Leyenda del producto en el ticket
--
-- Cada compra guarda la leyenda del producto del catalogo de GestoPago
-- (cat_products.leyenda) al momento de comprar, para mostrarla siempre en el
-- ticket (app y correo) aunque despues cambie el catalogo. La columna
-- "leyenda" sigue siendo la que devuelve GestoPago al aprobar la operacion.
-- =====================================================================

ALTER TABLE onboarding.transacciones ADD COLUMN leyenda_producto VARCHAR(5000);
