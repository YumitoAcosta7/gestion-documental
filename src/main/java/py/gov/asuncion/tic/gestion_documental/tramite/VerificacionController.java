package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Optional;

// 🔎 Verificación pública de un documento emitido: con el código (o el QR) cualquiera comprueba que existe,
// quién y cuándo lo emitió, y descarga el original para compararlo con el que recibió.
// No muestra datos personales del contribuyente más allá de lo que ya figura en el documento.
@Controller
public class VerificacionController {

    private final DocumentoEmitidoRepository emitidos;
    private final AlmacenTramites almacen;
    private final ConfiguracionPortal configuracion;

    public VerificacionController(DocumentoEmitidoRepository emitidos, AlmacenTramites almacen, ConfiguracionPortal configuracion) {
        this.emitidos = emitidos;
        this.almacen = almacen;
        this.configuracion = configuracion;
    }

    @GetMapping("/verificar")
    public String formulario(@RequestParam(required = false) String codigo) {
        if (codigo != null && !codigo.isBlank()) {
            String normalizado = CodigoVerificacion.normalizar(codigo);
            return "redirect:/verificar/" + (normalizado != null ? normalizado : "invalido");
        }
        return "portal/verificar";
    }

    @GetMapping("/verificar/{codigo}")
    @Transactional(readOnly = true)
    public String verificar(@PathVariable String codigo, Model model) {
        model.addAttribute("configuracion", configuracion);
        Optional<DocumentoEmitido> d = buscar(codigo);
        model.addAttribute("codigo", codigo);
        model.addAttribute("encontrado", d.isPresent());
        d.ifPresent(doc -> {
            model.addAttribute("doc", doc);
            model.addAttribute("solicitud", doc.getSolicitud());
            model.addAttribute("tramite", doc.getSolicitud().getTipoTramite().getNombre());
            model.addAttribute("integro", almacen.resolver(doc.getRutaAlmacenamiento()) != null
                    && AlmacenTramites.sha256(almacen.leer(doc.getRutaAlmacenamiento())).equals(doc.getSha256()));
        });
        return "portal/verificar";
    }

    @GetMapping("/verificar/{codigo}/pdf")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> pdf(@PathVariable String codigo) {
        return buscar(codigo)
                .map(d -> PortalController.pdf(new PortalService.Archivo(d.getSolicitud().getNumeroExpediente() + "_" + d.getCodigoVerificacion() + ".pdf",
                        almacen.leer(d.getRutaAlmacenamiento()))))
                .orElse(ResponseEntity.notFound().build());
    }

    private Optional<DocumentoEmitido> buscar(String codigo) {
        String normalizado = CodigoVerificacion.normalizar(codigo);
        return normalizado == null ? Optional.empty() : emitidos.findByCodigoVerificacion(normalizado);
    }
}
