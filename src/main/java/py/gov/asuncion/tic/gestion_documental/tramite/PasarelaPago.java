package py.gov.asuncion.tic.gestion_documental.tramite;

// 💳 Pasarela de pago de las tasas. La real está pendiente de su documentación (proveedor, cómo se genera
// el monto y cómo avisa el pago); mientras tanto hay una simulada para pruebas (PasarelaSimulada).
// Sin ninguna configurada (app.portal.pago=ninguno) los trámites con tasa no se presentan por el portal.
public interface PasarelaPago {

    // Nombre que queda en pagos_solicitud.proveedor
    String proveedor();

    // Dirección a la que se envía al contribuyente para pagar
    String urlDePago(PagoSolicitud pago);
}
