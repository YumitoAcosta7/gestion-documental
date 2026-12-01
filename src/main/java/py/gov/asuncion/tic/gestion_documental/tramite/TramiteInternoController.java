package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import py.gov.asuncion.tic.gestion_documental.domain.Usuario;
import py.gov.asuncion.tic.gestion_documental.repository.UsuarioRepository;
import py.gov.asuncion.tic.gestion_documental.service.DocumentoService;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

// 🏛️ Bandeja y acciones de los funcionarios sobre las solicitudes del portal. SecurityConfig exige
// REGISTRAR_ACTUACION para /tramites; el ámbito y el rol por dependencia los controla TramiteInternoService.
@Controller
@RequestMapping("/tramites")
public class TramiteInternoController {

    private final TramiteInternoService servicio;
    private final MetricasTramitesService metricas;
    private final UsuarioRepository usuarios;
    private final PortalService portal;
    private final DocumentoService documentoService;

    public TramiteInternoController(TramiteInternoService servicio, MetricasTramitesService metricas, UsuarioRepository usuarios,
                                    PortalService portal, DocumentoService documentoService) {
        this.servicio = servicio;
        this.metricas = metricas;
        this.usuarios = usuarios;
        this.portal = portal;
        this.documentoService = documentoService;
    }

    // 📊 Tablero: período por defecto, los últimos 90 días. "porFuncionario" muestra el resumen sensible
    // (solo AUDITOR; cada consulta queda en la auditoría del sistema)
    @GetMapping("/metricas")
    public String tablero(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                          @RequestParam(required = false) String resultado, @RequestParam(required = false) String persona,
                          @RequestParam(required = false) String tipo, @RequestParam(defaultValue = "false") boolean porFuncionario,
                          Authentication auth, Model model) {
        LocalDate[] periodo = periodo(desde, hasta);
        Usuario usuario = actual(auth);
        model.addAttribute("usuario", usuario);
        model.addAttribute("t", metricas.tablero(usuario, periodo[0], periodo[1], new MetricasTramitesService.Filtro(resultado, persona, tipo)));
        model.addAttribute("resultadosDecision", List.of(CalculoMetricas.APROBADO, CalculoMetricas.DENEGADO, CalculoMetricas.NO_ADMITIDO,
                CalculoMetricas.DESISTIDO, CalculoMetricas.ARCHIVADO));
        if (porFuncionario) {
            try {
                model.addAttribute("personas", metricas.resumenPorFuncionario(usuario, periodo[0], periodo[1]));
            } catch (AccessDeniedException e) {
                model.addAttribute("error", e.getMessage());
            }
        }
        return "tramites/metricas";
    }

    @GetMapping("/metricas/decisiones.csv")
    public ResponseEntity<byte[]> exportarDecisiones(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                                     @RequestParam(required = false) String resultado, @RequestParam(required = false) String persona,
                                                     @RequestParam(required = false) String tipo, Authentication auth) {
        LocalDate[] periodo = periodo(desde, hasta);
        byte[] csv = metricas.exportarDecisiones(actual(auth), periodo[0], periodo[1], new MetricasTramitesService.Filtro(resultado, persona, tipo));
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"decisiones-" + periodo[0] + "-a-" + periodo[1] + ".csv\"")
                .body(csv);
    }

    private static LocalDate[] periodo(LocalDate desde, LocalDate hasta) {
        LocalDate fin = hasta != null ? hasta : LocalDate.now();
        LocalDate inicio = desde != null ? desde : fin.minusDays(90);
        if (inicio.isAfter(fin)) {
            inicio = fin;
        }
        if (inicio.isBefore(fin.minusYears(3))) {
            inicio = fin.minusYears(3); // el tablero carga los datos en memoria: períodos acotados
        }
        return new LocalDate[]{inicio, fin};
    }

    @GetMapping
    public String bandeja(@RequestParam(defaultValue = "POR_ADMITIR") String bandeja, Authentication auth, Model model) {
        Usuario usuario = actual(auth);
        model.addAttribute("consultasPendientes", servicio.contarConsultasRecibidas(usuario));
        if ("CONSULTAS".equals(bandeja)) {
            model.addAttribute("usuario", usuario);
            model.addAttribute("bandejas", TramiteInternoService.Bandeja.values());
            model.addAttribute("contadores", servicio.contadores(usuario));
            model.addAttribute("filas", List.of());
            model.addAttribute("consultas", servicio.consultasRecibidas(usuario));
            return "tramites/bandeja";
        }
        TramiteInternoService.Bandeja b;
        try {
            b = TramiteInternoService.Bandeja.valueOf(bandeja);
        } catch (IllegalArgumentException e) {
            b = TramiteInternoService.Bandeja.POR_ADMITIR;
        }
        model.addAttribute("usuario", usuario);
        model.addAttribute("bandejaActual", b);
        model.addAttribute("bandejas", TramiteInternoService.Bandeja.values());
        model.addAttribute("contadores", servicio.contadores(usuario));
        model.addAttribute("filas", servicio.bandeja(usuario, b));
        return "tramites/bandeja";
    }

    @GetMapping("/{id}")
    public String detalle(@PathVariable Long id, Authentication auth, Model model) {
        Usuario usuario = actual(auth);
        model.addAttribute("usuario", usuario);
        TramiteInternoService.Detalle detalle = servicio.detalle(usuario, id);
        model.addAttribute("d", detalle);
        model.addAttribute("estimacion", metricas.estimacion(detalle.solicitud()));
        model.addAttribute("resultados", ResultadoTramite.values());
        if (detalle.acciones().consultar()) {
            model.addAttribute("dependenciasAgrupadas", documentoService.obtenerDependenciasAgrupadas());
        }
        return "tramites/solicitud";
    }

    // ── Ventanilla: quien se presenta en persona ─────────────────────────────────────

    @GetMapping("/presencial")
    public String ventanilla(Authentication auth, Model model) {
        Usuario usuario = actual(auth);
        model.addAttribute("usuario", usuario);
        model.addAttribute("tramites", portal.tramitesDeVentanilla(usuario));
        return "tramites/presencial";
    }

    @GetMapping("/presencial/{familia}")
    public String formularioVentanilla(@PathVariable String familia, Authentication auth, Model model) {
        Usuario usuario = actual(auth);
        model.addAttribute("usuario", usuario);
        model.addAttribute("tramites", portal.tramitesDeVentanilla(usuario));
        model.addAttribute("f", portal.formularioVentanilla(usuario, familia));
        return "tramites/presencial";
    }

    @PostMapping("/presencial/{familia}")
    public String presentarEnVentanilla(@PathVariable String familia, @RequestParam String documento, @RequestParam String nombres,
                                        @RequestParam String apellidos, @RequestParam(required = false) String correo,
                                        @RequestParam(required = false) String telefono, @RequestParam(required = false) String reciboCaja,
                                        MultipartHttpServletRequest request, Authentication auth, RedirectAttributes flash) {
        Usuario usuario = actual(auth);
        try {
            SolicitudTramite s = portal.presentarEnVentanilla(usuario, familia,
                    new PortalService.Persona(documento, nombres, apellidos, correo, telefono),
                    PortalController.valoresDelFormulario(request), PortalController.archivosPorRequisito(request, "requisito_"), reciboCaja);
            flash.addFlashAttribute("exito", "Solicitud " + s.getNumero()
                    + " registrada. Entregue el número a la persona: con su cédula la sigue en el portal.");
            return "redirect:/tramites/" + s.getId();
        } catch (IllegalArgumentException | IllegalStateException | AccessDeniedException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/tramites/presencial/" + familia;
        }
    }

    // ── Consultas a otra oficina (desvío con retorno) ────────────────────────────────

    @PostMapping("/{id}/consultas")
    public String consultar(@PathVariable Long id, @RequestParam(required = false) Integer destinoId, @RequestParam String pregunta,
                            Authentication auth, RedirectAttributes flash) {
        return ejecutar(id, flash, () -> {
            servicio.consultar(actual(auth), id, destinoId, pregunta);
            return "Consulta enviada. El informe del paso no se puede aprobar hasta que respondan.";
        });
    }

    @PostMapping("/{id}/consultas/{consultaId}/responder")
    public String responderConsulta(@PathVariable Long id, @PathVariable Long consultaId, @RequestParam String respuesta,
                                    @RequestParam(value = "archivo", required = false) MultipartFile archivo,
                                    Authentication auth, RedirectAttributes flash) {
        return ejecutar(id, flash, () -> {
            servicio.responderConsulta(actual(auth), id, consultaId, respuesta, archivo);
            return "Respuesta enviada a la oficina que consultó.";
        });
    }

    @PostMapping("/{id}/consultas/{consultaId}/retirar")
    public String retirarConsulta(@PathVariable Long id, @PathVariable Long consultaId, Authentication auth, RedirectAttributes flash) {
        return ejecutar(id, flash, () -> {
            servicio.retirarConsulta(actual(auth), id, consultaId);
            return "Consulta retirada.";
        });
    }

    @GetMapping("/{id}/consultas/{consultaId}/respuesta")
    public ResponseEntity<byte[]> respuestaConsulta(@PathVariable Long id, @PathVariable Long consultaId, Authentication auth) {
        return PortalController.pdf(servicio.respuestaConsulta(actual(auth), id, consultaId));
    }

    @PostMapping("/{id}/admitir")
    public String admitir(@PathVariable Long id, Authentication auth, RedirectAttributes flash) {
        return ejecutar(id, flash, () -> {
            SolicitudTramite s = servicio.admitir(actual(auth), id);
            return "Solicitud admitida. Expediente " + s.getNumeroExpediente() + ".";
        });
    }

    @PostMapping("/{id}/observar")
    public String observar(@PathVariable Long id, @RequestParam String motivo, Authentication auth, RedirectAttributes flash) {
        return ejecutar(id, flash, () -> {
            servicio.observar(actual(auth), id, motivo);
            return "Observación enviada al contribuyente.";
        });
    }

    @PostMapping("/{id}/rechazar")
    public String rechazar(@PathVariable Long id, @RequestParam String motivo, Authentication auth, RedirectAttributes flash) {
        return ejecutar(id, flash, () -> {
            servicio.rechazar(actual(auth), id, motivo);
            return "Solicitud no admitida.";
        });
    }

    @PostMapping("/{id}/archivar")
    public String archivar(@PathVariable Long id, Authentication auth, RedirectAttributes flash) {
        return ejecutar(id, flash, () -> {
            servicio.archivarSinRespuesta(actual(auth), id);
            return "Solicitud archivada por falta de respuesta.";
        });
    }

    @PostMapping("/{id}/informe")
    public String informe(@PathVariable Long id, @RequestParam("archivo") MultipartFile archivo,
                          @RequestParam(required = false) ResultadoTramite resultado, @RequestParam String resumen,
                          Authentication auth, RedirectAttributes flash) {
        return ejecutar(id, flash, () -> {
            servicio.cargarInforme(actual(auth), id, archivo, resultado, resumen);
            return "Informe cargado. Lo aprueba un responsable de la oficina.";
        });
    }

    @PostMapping("/{id}/aprobar")
    public String aprobar(@PathVariable Long id, Authentication auth, RedirectAttributes flash) {
        return ejecutar(id, flash, () -> {
            SolicitudTramite s = servicio.aprobarInforme(actual(auth), id);
            return s.getEstado() == EstadoSolicitud.FINALIZADA
                    ? "Informe aprobado. Se emitió el documento y se avisó al contribuyente."
                    : "Informe aprobado. El expediente pasa al paso siguiente.";
        });
    }

    @PostMapping("/{id}/devolver-informe")
    public String devolverInforme(@PathVariable Long id, @RequestParam String motivo, Authentication auth, RedirectAttributes flash) {
        return ejecutar(id, flash, () -> {
            servicio.devolverInforme(actual(auth), id, motivo);
            return "Informe devuelto para corregir.";
        });
    }

    @PostMapping("/{id}/retroceder")
    public String retroceder(@PathVariable Long id, @RequestParam String motivo, Authentication auth, RedirectAttributes flash) {
        return ejecutar(id, flash, () -> {
            servicio.retroceder(actual(auth), id, motivo);
            return "El expediente volvió al paso anterior.";
        });
    }

    @GetMapping("/{id}/adjuntos/{adjuntoId}")
    public ResponseEntity<byte[]> adjunto(@PathVariable Long id, @PathVariable Long adjuntoId, Authentication auth) {
        return PortalController.pdf(servicio.adjunto(actual(auth), id, adjuntoId));
    }

    @GetMapping("/{id}/informes/{informeId}")
    public ResponseEntity<byte[]> informePdf(@PathVariable Long id, @PathVariable Long informeId, Authentication auth) {
        return PortalController.pdf(servicio.informe(actual(auth), id, informeId));
    }

    @GetMapping("/{id}/emitido")
    public ResponseEntity<byte[]> emitido(@PathVariable Long id, Authentication auth) {
        return PortalController.pdf(servicio.emitido(actual(auth), id));
    }

    private interface Accion {
        String ejecutar();
    }

    private String ejecutar(Long id, RedirectAttributes flash, Accion accion) {
        try {
            flash.addFlashAttribute("exito", accion.ejecutar());
        } catch (IllegalArgumentException | IllegalStateException | AccessDeniedException e) {
            flash.addFlashAttribute("error", e.getMessage());
        } catch (ObjectOptimisticLockingFailureException e) {
            flash.addFlashAttribute("error", "Otra persona modificó la solicitud al mismo tiempo. Revise el estado y vuelva a intentarlo.");
        }
        return "redirect:/tramites/" + id;
    }

    private Usuario actual(Authentication auth) {
        return usuarios.findByUsernameAndActivoTrue(auth.getName())
                .orElseThrow(() -> new AccessDeniedException("Usuario inactivo"));
    }
}
