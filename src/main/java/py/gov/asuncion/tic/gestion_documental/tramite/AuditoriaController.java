package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import py.gov.asuncion.tic.gestion_documental.domain.Usuario;
import py.gov.asuncion.tic.gestion_documental.repository.UsuarioRepository;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

// 🛡️ Sección de auditoría (/auditoria). SecurityConfig exige VER_DECISIONES (rol AUDITOR); el ámbito lo controla el servicio.
@Controller
@RequestMapping("/auditoria")
public class AuditoriaController {

    private final AuditoriaTramitesService servicio;
    private final UsuarioRepository usuarios;

    public AuditoriaController(AuditoriaTramitesService servicio, UsuarioRepository usuarios) {
        this.servicio = servicio;
        this.usuarios = usuarios;
    }

    @GetMapping
    public String inicio() {
        return "redirect:/auditoria/usuarios";
    }

    @GetMapping("/usuarios")
    public String usuarios(@RequestParam(required = false) Integer usuarioId,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                           Authentication auth, Model model) {
        Usuario auditor = base(auth, model, "usuarios", desde, hasta);
        model.addAttribute("usuarios", servicio.usuariosAuditables(auditor));
        model.addAttribute("usuarioId", usuarioId);
        if (usuarioId != null) {
            try {
                model.addAttribute("actividad", servicio.actividad(auditor, usuarioId, (LocalDate) model.getAttribute("desde"),
                        (LocalDate) model.getAttribute("hasta")));
            } catch (AccessDeniedException e) {
                model.addAttribute("error", e.getMessage());
            }
        }
        return "auditoria/auditoria";
    }

    @GetMapping("/tramites")
    public String tramites(@RequestParam(required = false) String tipo, @RequestParam(required = false) String texto,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                           Authentication auth, Model model) {
        Usuario auditor = base(auth, model, "tramites", desde, hasta);
        model.addAttribute("tipo", tipo);
        model.addAttribute("texto", texto);
        model.addAttribute("tiposEvento", servicio.tiposDeEvento());
        model.addAttribute("eventos", servicio.eventos(auditor, (LocalDate) model.getAttribute("desde"), (LocalDate) model.getAttribute("hasta"), tipo, texto));
        return "auditoria/auditoria";
    }

    @GetMapping("/tramites.csv")
    public ResponseEntity<byte[]> exportar(@RequestParam(required = false) String tipo, @RequestParam(required = false) String texto,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                           Authentication auth) {
        LocalDate[] p = periodo(desde, hasta);
        byte[] csv = servicio.exportarEventos(actual(auth), p[0], p[1], tipo, texto);
        return ResponseEntity.ok().contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"auditoria-tramites-" + p[0] + "-a-" + p[1] + ".csv\"")
                .body(csv);
    }

    @GetMapping("/solicitudes/{id}")
    public String solicitud(@PathVariable Long id, Authentication auth, Model model) {
        Usuario auditor = actual(auth);
        model.addAttribute("usuario", auditor);
        model.addAttribute("b", servicio.bitacora(auditor, id));
        return "auditoria/solicitud";
    }

    @GetMapping("/inicios")
    public String inicios(@RequestParam(required = false) String cuenta, @RequestParam(required = false) String resultado,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                          Authentication auth, Model model) {
        Usuario auditor = base(auth, model, "inicios", desde, hasta);
        Boolean exito = "ok".equals(resultado) ? Boolean.TRUE : "fallido".equals(resultado) ? Boolean.FALSE : null;
        model.addAttribute("cuenta", cuenta);
        model.addAttribute("resultado", resultado);
        model.addAttribute("inicios", servicio.inicios(auditor, (LocalDate) model.getAttribute("desde"), (LocalDate) model.getAttribute("hasta"), cuenta, exito));
        return "auditoria/auditoria";
    }

    @GetMapping("/configuracion")
    public String configuracion(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                Authentication auth, Model model) {
        Usuario auditor = base(auth, model, "configuracion", desde, hasta);
        model.addAttribute("cambios", servicio.cambiosDeConfiguracion(auditor, (LocalDate) model.getAttribute("desde"), (LocalDate) model.getAttribute("hasta")));
        return "auditoria/auditoria";
    }

    private Usuario base(Authentication auth, Model model, String seccion, LocalDate desde, LocalDate hasta) {
        Usuario auditor = actual(auth);
        LocalDate[] p = periodo(desde, hasta);
        model.addAttribute("usuario", auditor);
        model.addAttribute("seccion", seccion);
        model.addAttribute("desde", p[0]);
        model.addAttribute("hasta", p[1]);
        return auditor;
    }

    private static LocalDate[] periodo(LocalDate desde, LocalDate hasta) {
        LocalDate fin = hasta != null ? hasta : LocalDate.now();
        LocalDate inicio = desde != null ? desde : fin.minusDays(30);
        if (inicio.isAfter(fin)) {
            inicio = fin;
        }
        if (inicio.isBefore(fin.minusYears(2))) {
            inicio = fin.minusYears(2);
        }
        return new LocalDate[]{inicio, fin};
    }

    private Usuario actual(Authentication auth) {
        return usuarios.findByUsernameAndActivoTrue(auth.getName()).orElseThrow(() -> new AccessDeniedException("Usuario inactivo"));
    }
}
