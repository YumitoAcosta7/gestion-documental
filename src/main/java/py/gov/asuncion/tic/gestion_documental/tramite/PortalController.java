package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import py.gov.asuncion.tic.gestion_documental.config.PortalSecurityConfig;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

// 🌐 Portal del contribuyente (docs/diseno-piloto-portal-tramites.md §3)
@Controller
@RequestMapping("/portal")
public class PortalController {

    private final PortalService portal;
    private final MetricasTramitesService metricas;
    private final ConfiguracionPortal configuracion;
    private final HttpSessionSecurityContextRepository repositorioContexto;
    private final AvisosService avisos;
    private final RegistroIniciosSesion registroIngresos;

    public PortalController(PortalService portal, MetricasTramitesService metricas, ConfiguracionPortal configuracion,
                            HttpSessionSecurityContextRepository repositorioContextoPortal, AvisosService avisos,
                            RegistroIniciosSesion registroIngresos) {
        this.portal = portal;
        this.metricas = metricas;
        this.configuracion = configuracion;
        this.repositorioContexto = repositorioContextoPortal;
        this.avisos = avisos;
        this.registroIngresos = registroIngresos;
    }

    @ModelAttribute
    public void comunes(Model model, Authentication auth) {
        CiudadanoSesion c = sesion(auth);
        model.addAttribute("configuracion", configuracion);
        model.addAttribute("ciudadano", c);
        model.addAttribute("avisosSinLeer", c == null ? 0 : avisos.sinLeer(c.id()));
    }

    // ── Avisos y datos de contacto ──────────────────────────────────────────────────

    @GetMapping("/avisos")
    public String verAvisos(Authentication auth, Model model) {
        CiudadanoSesion c = sesion(auth);
        model.addAttribute("avisos", avisos.delCiudadano(c.id()));
        avisos.marcarLeidos(c.id());
        return "portal/avisos";
    }

    @GetMapping("/mis-datos")
    public String misDatos(Authentication auth, Model model) {
        model.addAttribute("persona", portal.persona(sesion(auth)));
        return "portal/mis-datos";
    }

    @PostMapping("/mis-datos")
    public String guardarMisDatos(@RequestParam(required = false) String correo, @RequestParam(required = false) String telefono,
                                  Authentication auth, RedirectAttributes flash) {
        try {
            portal.actualizarContacto(sesion(auth), correo, telefono);
            flash.addFlashAttribute("exito", "Datos de contacto guardados. Le avisaremos por correo cada novedad de sus trámites.");
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/portal/mis-datos";
    }

    @GetMapping({"", "/"})
    public String inicio(Model model) {
        model.addAttribute("tramites", portal.catalogo());
        return "portal/inicio";
    }

    // ── Ingreso ─────────────────────────────────────────────────────────────────────

    @GetMapping("/ingresar")
    public String ingresar() {
        return "portal/ingresar";
    }

    // Simulación del proveedor de identidad (solo con app.portal.identidad=simulada)
    @GetMapping("/ingresar/simulado")
    public String identidadSimulada() {
        return configuracion.isIdentidadSimulada() ? "portal/identidad-simulada" : "redirect:/portal/ingresar";
    }

    // Solo con app.portal.identidad=simulada. Con la identidad del MITIC, el ingreso lo resuelve su proveedor.
    @PostMapping("/ingresar/simulado")
    public String ingresarSimulado(@RequestParam String documento, @RequestParam String nombres, @RequestParam String apellidos,
                                   @RequestParam(required = false) String correo,
                                   HttpServletRequest request, HttpServletResponse response, RedirectAttributes flash) {
        if (!configuracion.isIdentidadSimulada()) {
            return "redirect:/portal/ingresar";
        }
        CiudadanoSesion sesion;
        try {
            sesion = portal.ingresar("SIMULADO", documento, nombres, apellidos, correo, "SIMULADO");
        } catch (IllegalArgumentException e) {
            registroIngresos.registrar(InicioSesion.PORTAL, "C.I. " + documento, false, e.getMessage());
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/portal/ingresar/simulado";
        }
        registroIngresos.registrar(InicioSesion.PORTAL, "C.I. " + sesion.documento(), true, "Identidad simulada");
        // Nueva sesión al identificarse (fijación de sesión) y contexto propio del portal
        request.getSession(true);
        request.changeSessionId();
        PreAuthenticatedAuthenticationToken token = new PreAuthenticatedAuthenticationToken(sesion, "N/A",
                List.of(new SimpleGrantedAuthority("ROLE_" + PortalSecurityConfig.ROL)));
        SecurityContext contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(token);
        SecurityContextHolder.setContext(contexto);
        repositorioContexto.saveContext(contexto, request, response);
        return "redirect:/portal/solicitudes";
    }

    // ── Presentación ────────────────────────────────────────────────────────────────

    @GetMapping("/tramites/{codigo}")
    public String formulario(@PathVariable String codigo, Model model) {
        model.addAttribute("formulario", portal.formulario(codigo));
        return "portal/formulario";
    }

    @PostMapping("/tramites/{codigo}")
    public String presentar(@PathVariable String codigo, @RequestParam(defaultValue = "false") boolean declaracion,
                            MultipartHttpServletRequest request, Authentication auth, RedirectAttributes flash) {
        Map<String, String> valores = valoresDelFormulario(request);
        try {
            SolicitudTramite s = portal.presentar(sesion(auth), codigo, valores, archivosPorRequisito(request, "requisito_"), declaracion);
            flash.addFlashAttribute("exito", s.getEstado() == EstadoSolicitud.PENDIENTE_PAGO
                    ? "Solicitud " + s.getNumero() + " cargada. Falta pagar la tasa para que se verifique."
                    : "Solicitud " + s.getNumero() + " presentada. La mesa virtual verificará los requisitos.");
            return "redirect:/portal/solicitudes/" + s.getNumero();
        } catch (IllegalArgumentException | IllegalStateException e) {
            flash.addFlashAttribute("error", e.getMessage());
            flash.addFlashAttribute("valores", valores);
            return "redirect:/portal/tramites/" + codigo;
        }
    }

    // ── Seguimiento ─────────────────────────────────────────────────────────────────

    @GetMapping("/solicitudes")
    public String misSolicitudes(Authentication auth, Model model) {
        model.addAttribute("solicitudes", portal.misSolicitudes(sesion(auth)));
        return "portal/mis-solicitudes";
    }

    @GetMapping("/solicitudes/{numero}")
    public String detalle(@PathVariable String numero, Authentication auth, Model model) {
        PortalService.Detalle detalle = portal.detalle(sesion(auth), numero);
        model.addAttribute("d", detalle);
        model.addAttribute("estimacion", metricas.estimacion(detalle.solicitud()));
        return "portal/solicitud";
    }

    @PostMapping("/solicitudes/{numero}/responder")
    public String responder(@PathVariable String numero, @RequestParam(required = false) String comentario,
                            @RequestParam(required = false) MultipartFile adicional,
                            MultipartHttpServletRequest request, Authentication auth, RedirectAttributes flash) {
        return ejecutar(numero, flash, "Respuesta enviada. La oficina retoma el trámite.",
                () -> portal.responderObservacion(sesion(auth), numero, comentario, valoresDelFormulario(request),
                        archivosPorRequisito(request, "reemplazo_"), adicional));
    }

    @PostMapping("/solicitudes/{numero}/desistir")
    public String desistir(@PathVariable String numero, @RequestParam(required = false) String motivo,
                           Authentication auth, RedirectAttributes flash) {
        return ejecutar(numero, flash, "Desistió de la solicitud.", () -> portal.desistir(sesion(auth), numero, motivo));
    }

    @PostMapping("/solicitudes/{numero}/pagar")
    public String pagar(@PathVariable String numero, Authentication auth, RedirectAttributes flash) {
        try {
            return "redirect:" + portal.iniciarPago(sesion(auth), numero);
        } catch (IllegalStateException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/portal/solicitudes/" + numero;
        }
    }

    @GetMapping("/solicitudes/{numero}/adjuntos/{adjuntoId}")
    public ResponseEntity<byte[]> adjunto(@PathVariable String numero, @PathVariable Long adjuntoId, Authentication auth) {
        return pdf(portal.adjunto(sesion(auth), numero, adjuntoId));
    }

    @GetMapping("/solicitudes/{numero}/resultado")
    public ResponseEntity<byte[]> resultado(@PathVariable String numero, Authentication auth) {
        return pdf(portal.resultado(sesion(auth), numero));
    }

    // ── Pasarela simulada (app.portal.pago=simulado) ──────────────────────────────

    @GetMapping("/pasarela-simulada/{referencia}")
    public String pasarelaSimulada(@PathVariable String referencia, Authentication auth, Model model) {
        exigirPasarelaSimulada();
        model.addAttribute("pago", portal.pagoPendiente(sesion(auth), referencia));
        return "portal/pasarela-simulada";
    }

    @PostMapping("/pasarela-simulada/{referencia}")
    public String pasarelaSimuladaResultado(@PathVariable String referencia, @RequestParam String accion, Authentication auth,
                                            RedirectAttributes flash) {
        exigirPasarelaSimulada();
        portal.pagoPendiente(sesion(auth), referencia); // comprueba que el pago sea de esta persona
        SolicitudTramite s = portal.registrarResultadoPago(referencia, "pagar".equals(accion));
        flash.addFlashAttribute("pagar".equals(accion) ? "exito" : "error",
                "pagar".equals(accion) ? "Pago acreditado. La solicitud pasa a verificación." : "El pago se canceló. Puede intentarlo de nuevo.");
        return "redirect:/portal/solicitudes/" + s.getNumero();
    }

    // ── Auxiliares ──────────────────────────────────────────────────────────────────

    private void exigirPasarelaSimulada() {
        if (!configuracion.isPagoHabilitado()) {
            throw new NoSuchElementException("Pasarela no disponible");
        }
    }

    private String ejecutar(String numero, RedirectAttributes flash, String exito, Runnable accion) {
        try {
            accion.run();
            flash.addFlashAttribute("exito", exito);
        } catch (IllegalArgumentException | IllegalStateException e) {
            flash.addFlashAttribute("error", e.getMessage());
        } catch (ObjectOptimisticLockingFailureException e) {
            flash.addFlashAttribute("error", "La solicitud cambió mientras la revisaba. Vuelva a intentarlo.");
        }
        return "redirect:/portal/solicitudes/" + numero;
    }

    // Datos "campo_<clave>" del formulario
    static Map<String, String> valoresDelFormulario(HttpServletRequest request) {
        Map<String, String> valores = new HashMap<>();
        request.getParameterMap().forEach((clave, v) -> {
            if (clave.startsWith("campo_") && v.length > 0) {
                valores.put(clave.substring("campo_".length()), v[0]);
            }
        });
        return valores;
    }

    // Archivos "prefijo<idRequisito>" del formulario
    static Map<Integer, MultipartFile> archivosPorRequisito(MultipartHttpServletRequest request, String prefijo) {
        Map<Integer, MultipartFile> archivos = new HashMap<>();
        request.getFileMap().forEach((nombre, archivo) -> {
            if (nombre.startsWith(prefijo)) {
                try {
                    archivos.put(Integer.valueOf(nombre.substring(prefijo.length())), archivo);
                } catch (NumberFormatException e) {
                    // campo ajeno al formulario: se ignora
                }
            }
        });
        return archivos;
    }

    static CiudadanoSesion sesion(Authentication auth) {
        return auth != null && auth.getPrincipal() instanceof CiudadanoSesion c ? c : null;
    }

    static ResponseEntity<byte[]> pdf(PortalService.Archivo archivo) {
        return ResponseEntity.ok()
                .header("Content-Security-Policy", "frame-ancestors 'self'")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(archivo.nombre(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(archivo.contenido());
    }
}
