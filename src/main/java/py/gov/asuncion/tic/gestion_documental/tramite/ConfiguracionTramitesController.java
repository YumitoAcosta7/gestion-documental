package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import py.gov.asuncion.tic.gestion_documental.domain.Usuario;
import py.gov.asuncion.tic.gestion_documental.repository.UsuarioRepository;
import py.gov.asuncion.tic.gestion_documental.service.DocumentoService;

import java.util.NoSuchElementException;

// 🧩 Pantallas para crear y mapear trámites (/tramites/configuracion). SecurityConfig exige CONFIGURAR_TRAMITES;
// el ámbito, el estado de la versión y los cuatro ojos los controla ConfiguracionTramitesService.
@Controller
@RequestMapping("/tramites/configuracion")
public class ConfiguracionTramitesController {

    private final ConfiguracionTramitesService servicio;
    private final DocumentoService documentoService;
    private final ConfiguracionPortal configuracionPortal;
    private final UsuarioRepository usuarios;

    public ConfiguracionTramitesController(ConfiguracionTramitesService servicio, DocumentoService documentoService,
                                           ConfiguracionPortal configuracionPortal, UsuarioRepository usuarios) {
        this.servicio = servicio;
        this.documentoService = documentoService;
        this.configuracionPortal = configuracionPortal;
        this.usuarios = usuarios;
    }

    @GetMapping
    public String lista(Authentication auth, Model model) {
        Usuario u = actual(auth);
        model.addAttribute("usuario", u);
        model.addAttribute("familias", servicio.familias(u));
        model.addAttribute("dependenciasAgrupadas", documentoService.obtenerDependenciasAgrupadas());
        return "tramites/configuracion/lista";
    }

    @PostMapping
    public String crear(@RequestParam String codigo, @RequestParam String nombre, @RequestParam(required = false) String descripcion,
                        @RequestParam(required = false) Integer dependenciaRecepcionId, @RequestParam(required = false) Long tasa,
                        @RequestParam(defaultValue = "2") Integer diasAdmision, @RequestParam(defaultValue = "10") Integer diasObservacion,
                        Authentication auth, RedirectAttributes flash) {
        try {
            TipoTramite t = servicio.crear(actual(auth), codigo, new ConfiguracionTramitesService.DatosGenerales(nombre, descripcion,
                    dependenciaRecepcionId, tasa, diasAdmision, diasObservacion, null));
            flash.addFlashAttribute("exito", "Trámite creado como borrador. Ahora arme su recorrido, los documentos y el formulario.");
            return "redirect:/tramites/configuracion/" + t.getId();
        } catch (IllegalArgumentException | IllegalStateException | AccessDeniedException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/tramites/configuracion";
        }
    }

    @GetMapping("/{id}")
    public String editor(@PathVariable Integer id, Authentication auth, Model model) {
        Usuario u = actual(auth);
        model.addAttribute("usuario", u);
        model.addAttribute("e", servicio.editor(u, id));
        model.addAttribute("dependenciasAgrupadas", documentoService.obtenerDependenciasAgrupadas());
        model.addAttribute("tiposDocumento", ConfiguracionTramitesService.TIPOS_DOCUMENTO);
        return "tramites/configuracion/editor";
    }

    @GetMapping("/{id}/vista-previa")
    public String vistaPrevia(@PathVariable Integer id, Authentication auth, Model model) {
        model.addAttribute("formulario", servicio.vistaPrevia(actual(auth), id));
        model.addAttribute("vistaPrevia", true);
        model.addAttribute("configuracion", configuracionPortal);
        return "portal/formulario";
    }

    @PostMapping("/{id}/datos")
    public String datos(@PathVariable Integer id, @RequestParam String nombre, @RequestParam(required = false) String descripcion,
                        @RequestParam(required = false) Integer dependenciaRecepcionId, @RequestParam(required = false) Long tasa,
                        @RequestParam Integer diasAdmision, @RequestParam Integer diasObservacion,
                        @RequestParam(required = false) String referenciaGeo, Authentication auth, RedirectAttributes flash) {
        return hacer(id, flash, "Datos guardados.", () -> servicio.actualizarDatos(actual(auth), id,
                new ConfiguracionTramitesService.DatosGenerales(nombre, descripcion, dependenciaRecepcionId, tasa, diasAdmision,
                        diasObservacion, referenciaGeo)));
    }

    // ── Pasos ───────────────────────────────────────────────────────────────────────

    @PostMapping("/{id}/pasos")
    public String paso(@PathVariable Integer id, @RequestParam(required = false) Integer pasoId, @RequestParam String nombre,
                       @RequestParam(required = false) Integer dependenciaId, @RequestParam Integer dias,
                       @RequestParam(required = false) String tipoDocumento, Authentication auth, RedirectAttributes flash) {
        return hacer(id, flash, pasoId == null ? "Paso agregado al recorrido." : "Paso guardado.",
                () -> servicio.guardarPaso(actual(auth), id, pasoId, nombre, dependenciaId, dias, tipoDocumento), "#recorrido");
    }

    @PostMapping("/{id}/pasos/{pasoId}/{accion}")
    public String accionPaso(@PathVariable Integer id, @PathVariable Integer pasoId, @PathVariable String accion,
                             Authentication auth, RedirectAttributes flash) {
        return hacer(id, flash, null, () -> {
            switch (accion) {
                case "subir" -> servicio.moverPaso(actual(auth), id, pasoId, true);
                case "bajar" -> servicio.moverPaso(actual(auth), id, pasoId, false);
                case "quitar" -> servicio.quitarPaso(actual(auth), id, pasoId);
                default -> throw new NoSuchElementException();
            }
        }, "#recorrido");
    }

    // ── Requisitos ──────────────────────────────────────────────────────────────────

    @PostMapping("/{id}/requisitos")
    public String requisito(@PathVariable Integer id, @RequestParam(required = false) Integer requisitoId, @RequestParam String descripcion,
                            @RequestParam(defaultValue = "false") boolean obligatorio, Authentication auth, RedirectAttributes flash) {
        return hacer(id, flash, requisitoId == null ? "Documento agregado." : "Documento guardado.",
                () -> servicio.guardarRequisito(actual(auth), id, requisitoId, descripcion, obligatorio), "#documentos");
    }

    @PostMapping("/{id}/requisitos/{requisitoId}/{accion}")
    public String accionRequisito(@PathVariable Integer id, @PathVariable Integer requisitoId, @PathVariable String accion,
                                  Authentication auth, RedirectAttributes flash) {
        return hacer(id, flash, null, () -> {
            switch (accion) {
                case "subir" -> servicio.moverRequisito(actual(auth), id, requisitoId, true);
                case "bajar" -> servicio.moverRequisito(actual(auth), id, requisitoId, false);
                case "quitar" -> servicio.quitarRequisito(actual(auth), id, requisitoId);
                default -> throw new NoSuchElementException();
            }
        }, "#documentos");
    }

    // ── Datos del formulario ────────────────────────────────────────────────────────

    @PostMapping("/{id}/campos")
    public String campo(@PathVariable Integer id, @RequestParam(required = false) Integer campoId, @RequestParam String etiqueta,
                        @RequestParam(required = false) String ayuda, @RequestParam(defaultValue = "false") boolean obligatorio,
                        @RequestParam(defaultValue = "200") Integer largoMaximo, Authentication auth, RedirectAttributes flash) {
        return hacer(id, flash, campoId == null ? "Dato agregado al formulario." : "Dato guardado.",
                () -> servicio.guardarCampo(actual(auth), id, campoId, etiqueta, ayuda, obligatorio, largoMaximo), "#formulario");
    }

    @PostMapping("/{id}/campos/{campoId}/{accion}")
    public String accionCampo(@PathVariable Integer id, @PathVariable Integer campoId, @PathVariable String accion,
                              Authentication auth, RedirectAttributes flash) {
        return hacer(id, flash, null, () -> {
            switch (accion) {
                case "subir" -> servicio.moverCampo(actual(auth), id, campoId, true);
                case "bajar" -> servicio.moverCampo(actual(auth), id, campoId, false);
                case "quitar" -> servicio.quitarCampo(actual(auth), id, campoId);
                default -> throw new NoSuchElementException();
            }
        }, "#formulario");
    }

    // ── Ciclo de vida ───────────────────────────────────────────────────────────────

    @PostMapping("/{id}/enviar")
    public String enviar(@PathVariable Integer id, Authentication auth, RedirectAttributes flash) {
        return hacer(id, flash, "Enviado a revisión. Lo publica otro configurador.", () -> servicio.enviarARevision(actual(auth), id));
    }

    @PostMapping("/{id}/devolver")
    public String devolver(@PathVariable Integer id, @RequestParam(required = false) String motivo, Authentication auth, RedirectAttributes flash) {
        return hacer(id, flash, "La versión volvió a borrador.", () -> servicio.devolver(actual(auth), id, motivo));
    }

    @PostMapping("/{id}/publicar")
    public String publicar(@PathVariable Integer id, Authentication auth, RedirectAttributes flash) {
        return hacer(id, flash, "Publicado: el trámite ya está disponible en el portal.", () -> servicio.publicar(actual(auth), id));
    }

    @PostMapping("/{id}/descartar")
    public String descartar(@PathVariable Integer id, Authentication auth, RedirectAttributes flash) {
        try {
            servicio.descartarBorrador(actual(auth), id);
            flash.addFlashAttribute("exito", "Borrador descartado.");
            return "redirect:/tramites/configuracion";
        } catch (IllegalArgumentException | IllegalStateException | AccessDeniedException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/tramites/configuracion/" + id;
        }
    }

    @PostMapping("/familias/{familia}/nueva-version")
    public String nuevaVersion(@PathVariable String familia, Authentication auth, RedirectAttributes flash) {
        try {
            TipoTramite t = servicio.nuevaVersion(actual(auth), familia);
            flash.addFlashAttribute("exito", "Versión " + t.getVersion() + " creada como borrador. La publicada sigue vigente hasta que se publique esta.");
            return "redirect:/tramites/configuracion/" + t.getId();
        } catch (IllegalArgumentException | IllegalStateException | AccessDeniedException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/tramites/configuracion";
        }
    }

    @PostMapping("/familias/{familia}/retirar")
    public String retirar(@PathVariable String familia, @RequestParam(required = false) String motivo, Authentication auth,
                          RedirectAttributes flash) {
        try {
            servicio.retirar(actual(auth), familia, motivo);
            flash.addFlashAttribute("exito", "Trámite retirado del portal. Las solicitudes en curso siguen su recorrido.");
        } catch (IllegalArgumentException | IllegalStateException | AccessDeniedException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/tramites/configuracion";
    }

    // ── Auxiliares ──────────────────────────────────────────────────────────────────

    private String hacer(Integer id, RedirectAttributes flash, String exito, Runnable accion) {
        return hacer(id, flash, exito, accion, "");
    }

    private String hacer(Integer id, RedirectAttributes flash, String exito, Runnable accion, String ancla) {
        try {
            accion.run();
            if (exito != null) {
                flash.addFlashAttribute("exito", exito);
            }
        } catch (IllegalArgumentException | IllegalStateException | AccessDeniedException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/tramites/configuracion/" + id + ancla;
    }

    private Usuario actual(Authentication auth) {
        return usuarios.findByUsernameAndActivoTrue(auth.getName()).orElseThrow(() -> new AccessDeniedException("Usuario inactivo"));
    }
}
