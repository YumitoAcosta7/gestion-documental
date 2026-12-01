package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import py.gov.asuncion.tic.gestion_documental.domain.Accion;
import py.gov.asuncion.tic.gestion_documental.domain.AuditoriaSistema;
import py.gov.asuncion.tic.gestion_documental.domain.Dependencia;
import py.gov.asuncion.tic.gestion_documental.domain.Usuario;
import py.gov.asuncion.tic.gestion_documental.repository.AuditoriaSistemaRepository;
import py.gov.asuncion.tic.gestion_documental.repository.DependenciaRepository;
import py.gov.asuncion.tic.gestion_documental.repository.UsuarioRepository;
import py.gov.asuncion.tic.gestion_documental.service.AuditoriaService;
import py.gov.asuncion.tic.gestion_documental.service.PoliticaAcceso;

import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

// 🧩 Configuración de los trámites desde la pantalla (docs/diseno-piloto-portal-tramites.md §8): crear, mapear el
// recorrido, los requisitos y el formulario, y publicar. Reglas:
// - Solo el rol CONFIGURADOR (CONFIGURAR_TRAMITES), sobre trámites cuya mesa receptora está en su ámbito.
// - Se edita solo un BORRADOR. Un trámite publicado no cambia: se crea una versión nueva, y las solicitudes en curso
//   siguen con la versión con la que empezaron.
// - Cuatro ojos: una persona envía a revisión y OTRA publica (también lo exige la base, V32).
// - Cada cambio queda en la auditoría del sistema (entidad TIPO_TRAMITE).
@Service
public class ConfiguracionTramitesService {

    static final List<String> ROLES_CONFIGURACION = List.of("CONFIGURADOR");
    public static final List<String> TIPOS_DOCUMENTO = List.of("INFORME", "DICTAMEN", "PROVIDENCIA", "RESOLUCION", "CERTIFICADO");

    public record DatosGenerales(String nombre, String descripcion, Integer dependenciaRecepcionId, Long tasaGuaranies,
                                 Integer diasAdmision, Integer diasObservacion, String referenciaGeo) {}

    public record Familia(String familia, String nombre, TipoTramite publicada, TipoTramite enEdicion, List<TipoTramite> versiones,
                          long abiertas) {}

    public record Editor(TipoTramite tipo, List<PasoTramite> pasos, List<RequisitoTramite> requisitos, List<CampoTramite> campos,
                         Map<Integer, String> dependencias, Map<Integer, String> usuarios, List<String> problemas,
                         List<String> advertencias, List<TipoTramite> versiones, boolean puedePublicar) {}

    private final TipoTramiteRepository tipos;
    private final PasoTramiteRepository pasos;
    private final RequisitoTramiteRepository requisitos;
    private final CampoTramiteRepository campos;
    private final SolicitudTramiteRepository solicitudes;
    private final DependenciaRepository dependencias;
    private final UsuarioRepository usuarios;
    private final PoliticaAcceso politica;
    private final AuditoriaSistemaRepository auditoria;

    public ConfiguracionTramitesService(TipoTramiteRepository tipos, PasoTramiteRepository pasos, RequisitoTramiteRepository requisitos,
                                        CampoTramiteRepository campos, SolicitudTramiteRepository solicitudes,
                                        DependenciaRepository dependencias, UsuarioRepository usuarios, PoliticaAcceso politica,
                                        AuditoriaSistemaRepository auditoria) {
        this.tipos = tipos;
        this.pasos = pasos;
        this.requisitos = requisitos;
        this.campos = campos;
        this.solicitudes = solicitudes;
        this.dependencias = dependencias;
        this.usuarios = usuarios;
        this.politica = politica;
        this.auditoria = auditoria;
    }

    // ── Consultas ───────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Familia> familias(Usuario usuario) {
        exigirPermiso(usuario);
        Map<String, List<TipoTramite>> porFamilia = tipos.findAllByOrderByFamiliaAscVersionDesc().stream()
                .collect(Collectors.groupingBy(TipoTramite::getFamilia, TreeMap::new, Collectors.toList()));
        Set<EstadoSolicitud> abiertos = EnumSet.of(EstadoSolicitud.PENDIENTE_PAGO, EstadoSolicitud.PRESENTADA,
                EstadoSolicitud.OBSERVADA, EstadoSolicitud.EN_TRAMITE);
        List<Familia> lista = new ArrayList<>();
        porFamilia.forEach((familia, versiones) -> {
            TipoTramite publicada = versiones.stream().filter(t -> TipoTramite.PUBLICADO.equals(t.getEstado())).findFirst().orElse(null);
            TipoTramite edicion = versiones.stream().filter(t -> TipoTramite.BORRADOR.equals(t.getEstado())
                    || TipoTramite.EN_REVISION.equals(t.getEstado())).findFirst().orElse(null);
            String nombre = (edicion != null ? edicion : versiones.get(0)).getNombre();
            lista.add(new Familia(familia, nombre, publicada, edicion, versiones, tipos.abiertasDeFamilia(familia, abiertos)));
        });
        lista.sort(Comparator.comparing(Familia::nombre, String.CASE_INSENSITIVE_ORDER));
        return lista;
    }

    @Transactional(readOnly = true)
    public Editor editor(Usuario usuario, Integer id) {
        exigirPermiso(usuario);
        TipoTramite t = tipo(id);
        List<PasoTramite> listaPasos = pasos.findByTipoTramiteIdOrderByOrdenAsc(id);
        List<RequisitoTramite> listaRequisitos = requisitos.findByTipoTramiteIdOrderByOrdenAsc(id);
        List<CampoTramite> listaCampos = campos.findByTipoTramiteIdOrderByOrdenAsc(id);
        Set<Integer> idsDeps = new HashSet<>();
        idsDeps.add(t.getDependenciaRecepcionId());
        listaPasos.forEach(p -> idsDeps.add(p.getDependenciaId()));
        Map<Integer, String> nombresDeps = dependencias.findAllById(idsDeps).stream()
                .collect(Collectors.toMap(Dependencia::getId, d -> d.getSigla() != null ? d.getSigla() + " · " + d.getNombre() : d.getNombre()));
        Set<Integer> idsUsuarios = new HashSet<>();
        for (Integer u : new Integer[]{t.getCreadoPorId(), t.getEnviadoRevisionPorId(), t.getPublicadoPorId()}) {
            if (u != null) {
                idsUsuarios.add(u);
            }
        }
        Map<Integer, String> nombresUsuarios = usuarios.findAllById(idsUsuarios).stream()
                .collect(Collectors.toMap(Usuario::getId, Usuario::getNombreCompleto));
        List<Integer> conReceptor = dependencias.findConReceptor(idsDeps);
        List<String> advertencias = new ArrayList<>();
        if (!conReceptor.contains(t.getDependenciaRecepcionId())) {
            advertencias.add("La mesa receptora no tiene a nadie asignado: nadie podría admitir las solicitudes.");
        }
        listaPasos.stream().filter(p -> !conReceptor.contains(p.getDependenciaId()))
                .forEach(p -> advertencias.add("El paso " + p.getOrden() + " va a una oficina sin nadie asignado."));
        boolean puedePublicar = TipoTramite.EN_REVISION.equals(t.getEstado()) && !usuario.getId().equals(t.getEnviadoRevisionPorId());
        return new Editor(t, listaPasos, listaRequisitos, listaCampos, nombresDeps, nombresUsuarios,
                problemas(t, listaPasos, listaRequisitos, listaCampos), advertencias, tipos.findByFamiliaOrderByVersionDesc(t.getFamilia()),
                puedePublicar);
    }

    // El formulario tal como lo verá el contribuyente, de cualquier versión
    @Transactional(readOnly = true)
    public PortalService.Formulario vistaPrevia(Usuario usuario, Integer id) {
        exigirPermiso(usuario);
        TipoTramite t = tipo(id);
        return new PortalService.Formulario(t, campos.findByTipoTramiteIdOrderByOrdenAsc(id),
                requisitos.findByTipoTramiteIdOrderByOrdenAsc(id), pasos.findByTipoTramiteIdOrderByOrdenAsc(id));
    }

    // Lo que impide enviar a revisión o publicar (sin base de datos: se prueba sola)
    static List<String> problemas(TipoTramite t, List<PasoTramite> listaPasos, List<RequisitoTramite> listaRequisitos,
                                  List<CampoTramite> listaCampos) {
        List<String> p = new ArrayList<>();
        if (t.getNombre() == null || t.getNombre().isBlank()) {
            p.add("Falta el nombre del trámite.");
        }
        if (t.getDescripcion() == null || t.getDescripcion().isBlank()) {
            p.add("Falta la descripción: es lo que lee el contribuyente antes de empezar.");
        }
        if (t.getDependenciaRecepcionId() == null) {
            p.add("Falta la oficina que recibe las solicitudes.");
        }
        if (listaPasos.isEmpty()) {
            p.add("El recorrido no tiene pasos: agregue al menos uno.");
        }
        if (listaRequisitos.stream().noneMatch(r -> Boolean.TRUE.equals(r.getObligatorio())) && listaCampos.isEmpty()) {
            p.add("El formulario no pide nada: agregue al menos un dato o un documento obligatorio.");
        }
        return p;
    }

    // ── Alta y datos generales ──────────────────────────────────────────────────────

    @Transactional
    public TipoTramite crear(Usuario usuario, String familia, DatosGenerales datos) {
        exigirPermiso(usuario);
        String codigo = normalizarCodigo(familia);
        if (tipos.existsByFamilia(codigo)) {
            throw new IllegalArgumentException("Ya existe un trámite con el código " + codigo + ".");
        }
        TipoTramite t = new TipoTramite();
        t.setFamilia(codigo);
        t.setCodigo(codigo);
        t.setVersion(1);
        t.setEstado(TipoTramite.BORRADOR);
        t.setPublicadoPortal(false);
        t.setActivo(true);
        t.setCreadoPorId(usuario.getId());
        aplicar(usuario, t, datos);
        t = tipos.save(t);
        registrar(usuario, "TRAMITE_CREADO", t, "Trámite " + codigo + " creado como borrador: " + t.getNombre());
        return t;
    }

    @Transactional
    public void actualizarDatos(Usuario usuario, Integer id, DatosGenerales datos) {
        TipoTramite t = editable(usuario, id);
        String antes = resumen(t);
        aplicar(usuario, t, datos);
        registrar(usuario, "TRAMITE_DATOS", t, "Datos generales: " + antes + " → " + resumen(t));
    }

    private void aplicar(Usuario usuario, TipoTramite t, DatosGenerales d) {
        t.setNombre(texto(d.nombre(), 200, "El nombre", true));
        t.setDescripcion(texto(d.descripcion(), 2000, "La descripción", false));
        if (d.dependenciaRecepcionId() == null || dependencias.findById(d.dependenciaRecepcionId()).isEmpty()) {
            throw new IllegalArgumentException("Elija la oficina que recibe las solicitudes.");
        }
        if (!solicitudes.dependenciasConRol(usuario.getId(), ROLES_CONFIGURACION).contains(d.dependenciaRecepcionId())) {
            throw new AccessDeniedException("La oficina receptora tiene que estar dentro de su ámbito de configuración.");
        }
        t.setDependenciaRecepcionId(d.dependenciaRecepcionId());
        if (d.tasaGuaranies() != null && (d.tasaGuaranies() < 0 || d.tasaGuaranies() > 100_000_000L)) {
            throw new IllegalArgumentException("La tasa no es válida.");
        }
        t.setTasaGuaranies(d.tasaGuaranies() == null || d.tasaGuaranies() == 0 ? null : d.tasaGuaranies());
        t.setDiasAdmision(rango(d.diasAdmision(), 1, 60, "Los días para admitir"));
        t.setDiasObservacion(rango(d.diasObservacion(), 1, 90, "Los días para responder una observación"));
        String geo = d.referenciaGeo() == null ? "" : d.referenciaGeo().strip();
        t.setReferenciaGeo(geo.isEmpty() ? null : texto(geo, 20, "La referencia de GEO", false));
    }

    // ── Pasos del recorrido ─────────────────────────────────────────────────────────

    @Transactional
    public void guardarPaso(Usuario usuario, Integer tipoId, Integer pasoId, String nombre, Integer dependenciaId, Integer dias,
                            String tipoDocumento) {
        TipoTramite t = editable(usuario, tipoId);
        if (dependenciaId == null || dependencias.findById(dependenciaId).isEmpty()) {
            throw new IllegalArgumentException("Elija la oficina que hace el paso.");
        }
        if (!TIPOS_DOCUMENTO.contains(tipoDocumento)) {
            throw new IllegalArgumentException("Elija qué documento produce el paso.");
        }
        PasoTramite p = pasoId == null ? nuevoPaso(tipoId) : pasos.findById(pasoId).filter(x -> x.getTipoTramiteId().equals(tipoId))
                .orElseThrow(() -> new NoSuchElementException("Paso inexistente"));
        p.setNombre(texto(nombre, 200, "El nombre del paso", true));
        p.setDependenciaId(dependenciaId);
        p.setDiasHabiles(rango(dias, 1, 120, "El plazo del paso"));
        p.setTipoDocumento(tipoDocumento);
        pasos.save(p);
        registrar(usuario, pasoId == null ? "TRAMITE_PASO_AGREGADO" : "TRAMITE_PASO_MODIFICADO", t,
                "Paso " + p.getOrden() + ": " + p.getNombre() + " · dependencia " + dependenciaId + " · " + p.getDiasHabiles() + " días · " + tipoDocumento);
    }

    private PasoTramite nuevoPaso(Integer tipoId) {
        PasoTramite p = new PasoTramite();
        p.setTipoTramiteId(tipoId);
        p.setOrden(pasos.findByTipoTramiteIdOrderByOrdenAsc(tipoId).size() + 1);
        return p;
    }

    @Transactional
    public void quitarPaso(Usuario usuario, Integer tipoId, Integer pasoId) {
        TipoTramite t = editable(usuario, tipoId);
        PasoTramite p = pasos.findById(pasoId).filter(x -> x.getTipoTramiteId().equals(tipoId)).orElseThrow();
        pasos.delete(p);
        pasos.flush();
        renumerar(pasos.findByTipoTramiteIdOrderByOrdenAsc(tipoId), PasoTramite::getOrden, PasoTramite::setOrden, pasos::saveAndFlush);
        registrar(usuario, "TRAMITE_PASO_QUITADO", t, "Paso quitado: " + p.getNombre());
    }

    @Transactional
    public void moverPaso(Usuario usuario, Integer tipoId, Integer pasoId, boolean subir) {
        TipoTramite t = editable(usuario, tipoId);
        mover(pasos.findByTipoTramiteIdOrderByOrdenAsc(tipoId), x -> x.getId().equals(pasoId), subir,
                PasoTramite::getOrden, PasoTramite::setOrden, pasos::saveAndFlush);
        registrar(usuario, "TRAMITE_PASO_MOVIDO", t, "Paso " + pasoId + (subir ? " sube" : " baja") + " en el recorrido");
    }

    // ── Requisitos ──────────────────────────────────────────────────────────────────

    @Transactional
    public void guardarRequisito(Usuario usuario, Integer tipoId, Integer requisitoId, String descripcion, boolean obligatorio) {
        TipoTramite t = editable(usuario, tipoId);
        RequisitoTramite r = requisitoId == null ? new RequisitoTramite()
                : requisitos.findById(requisitoId).filter(x -> x.getTipoTramiteId().equals(tipoId)).orElseThrow();
        if (requisitoId == null) {
            r.setTipoTramiteId(tipoId);
            r.setOrden(requisitos.findByTipoTramiteIdOrderByOrdenAsc(tipoId).size() + 1);
        }
        r.setDescripcion(texto(descripcion, 300, "La descripción del documento", true));
        r.setObligatorio(obligatorio);
        requisitos.save(r);
        registrar(usuario, requisitoId == null ? "TRAMITE_REQUISITO_AGREGADO" : "TRAMITE_REQUISITO_MODIFICADO", t,
                r.getDescripcion() + (obligatorio ? " (obligatorio)" : " (opcional)"));
    }

    @Transactional
    public void quitarRequisito(Usuario usuario, Integer tipoId, Integer requisitoId) {
        TipoTramite t = editable(usuario, tipoId);
        RequisitoTramite r = requisitos.findById(requisitoId).filter(x -> x.getTipoTramiteId().equals(tipoId)).orElseThrow();
        requisitos.delete(r);
        requisitos.flush();
        renumerar(requisitos.findByTipoTramiteIdOrderByOrdenAsc(tipoId), RequisitoTramite::getOrden, RequisitoTramite::setOrden, requisitos::saveAndFlush);
        registrar(usuario, "TRAMITE_REQUISITO_QUITADO", t, r.getDescripcion());
    }

    @Transactional
    public void moverRequisito(Usuario usuario, Integer tipoId, Integer requisitoId, boolean subir) {
        TipoTramite t = editable(usuario, tipoId);
        mover(requisitos.findByTipoTramiteIdOrderByOrdenAsc(tipoId), x -> x.getId().equals(requisitoId), subir,
                RequisitoTramite::getOrden, RequisitoTramite::setOrden, requisitos::saveAndFlush);
        registrar(usuario, "TRAMITE_REQUISITO_MOVIDO", t, "Requisito " + requisitoId + (subir ? " sube" : " baja"));
    }

    // ── Datos del formulario ────────────────────────────────────────────────────────

    @Transactional
    public void guardarCampo(Usuario usuario, Integer tipoId, Integer campoId, String etiqueta, String ayuda, boolean obligatorio,
                             Integer largoMaximo) {
        TipoTramite t = editable(usuario, tipoId);
        List<CampoTramite> existentes = campos.findByTipoTramiteIdOrderByOrdenAsc(tipoId);
        CampoTramite c = campoId == null ? new CampoTramite()
                : existentes.stream().filter(x -> x.getId().equals(campoId)).findFirst().orElseThrow();
        String et = texto(etiqueta, 150, "La pregunta del formulario", true);
        if (campoId == null) {
            c.setTipoTramiteId(tipoId);
            c.setOrden(existentes.size() + 1);
            Set<String> usadas = existentes.stream().map(CampoTramite::getClave).collect(Collectors.toSet());
            c.setClave(claveUnica(et, usadas));
        }
        c.setEtiqueta(et);
        String a = ayuda == null ? "" : ayuda.strip();
        c.setAyuda(a.isEmpty() ? null : texto(a, 300, "La ayuda", false));
        c.setObligatorio(obligatorio);
        c.setLargoMaximo(rango(largoMaximo, 1, 2000, "El largo máximo"));
        campos.save(c);
        registrar(usuario, campoId == null ? "TRAMITE_CAMPO_AGREGADO" : "TRAMITE_CAMPO_MODIFICADO", t,
                c.getEtiqueta() + " [" + c.getClave() + "]" + (obligatorio ? " (obligatorio)" : " (opcional)"));
    }

    @Transactional
    public void quitarCampo(Usuario usuario, Integer tipoId, Integer campoId) {
        TipoTramite t = editable(usuario, tipoId);
        CampoTramite c = campos.findById(campoId).filter(x -> x.getTipoTramiteId().equals(tipoId)).orElseThrow();
        campos.delete(c);
        campos.flush();
        renumerar(campos.findByTipoTramiteIdOrderByOrdenAsc(tipoId), CampoTramite::getOrden, CampoTramite::setOrden, campos::saveAndFlush);
        registrar(usuario, "TRAMITE_CAMPO_QUITADO", t, c.getEtiqueta());
    }

    @Transactional
    public void moverCampo(Usuario usuario, Integer tipoId, Integer campoId, boolean subir) {
        TipoTramite t = editable(usuario, tipoId);
        mover(campos.findByTipoTramiteIdOrderByOrdenAsc(tipoId), x -> x.getId().equals(campoId), subir,
                CampoTramite::getOrden, CampoTramite::setOrden, campos::saveAndFlush);
        registrar(usuario, "TRAMITE_CAMPO_MOVIDO", t, "Dato " + campoId + (subir ? " sube" : " baja"));
    }

    // ── Ciclo de vida: revisión, publicación, versiones ────────────────────────────

    @Transactional
    public void enviarARevision(Usuario usuario, Integer id) {
        TipoTramite t = editable(usuario, id);
        List<String> p = problemas(t, pasos.findByTipoTramiteIdOrderByOrdenAsc(id), requisitos.findByTipoTramiteIdOrderByOrdenAsc(id),
                campos.findByTipoTramiteIdOrderByOrdenAsc(id));
        if (!p.isEmpty()) {
            throw new IllegalStateException("Antes de enviar a revisión: " + String.join(" ", p));
        }
        t.setEstado(TipoTramite.EN_REVISION);
        t.setEnviadoRevisionPorId(usuario.getId());
        t.setFechaEnvioRevision(LocalDateTime.now());
        t.setMotivoDevolucion(null);
        registrar(usuario, "TRAMITE_ENVIADO_REVISION", t, "Versión " + t.getVersion() + " enviada a revisión");
    }

    // Quien lo envió lo retira; otra persona lo devuelve con un motivo
    @Transactional
    public void devolver(Usuario usuario, Integer id, String motivo) {
        exigirPermiso(usuario);
        TipoTramite t = tipo(id);
        exigirAmbito(usuario, t);
        if (!TipoTramite.EN_REVISION.equals(t.getEstado())) {
            throw new IllegalStateException("Solo se devuelve una versión en revisión.");
        }
        boolean propio = usuario.getId().equals(t.getEnviadoRevisionPorId());
        String texto = propio ? "Retirada de revisión por quien la envió" : texto(motivo, 2000, "El motivo de la devolución", true);
        t.setEstado(TipoTramite.BORRADOR);
        t.setMotivoDevolucion(propio ? null : texto);
        registrar(usuario, propio ? "TRAMITE_RETIRADO_REVISION" : "TRAMITE_DEVUELTO", t, "Versión " + t.getVersion() + ": " + texto);
    }

    @Transactional
    public void publicar(Usuario usuario, Integer id) {
        exigirPermiso(usuario);
        TipoTramite t = tipo(id);
        exigirAmbito(usuario, t);
        if (!TipoTramite.EN_REVISION.equals(t.getEstado())) {
            throw new IllegalStateException("Solo se publica una versión enviada a revisión.");
        }
        if (usuario.getId().equals(t.getEnviadoRevisionPorId())) {
            throw new AccessDeniedException("Quien envió la versión a revisión no puede publicarla: la publica otro configurador.");
        }
        List<String> p = problemas(t, pasos.findByTipoTramiteIdOrderByOrdenAsc(id), requisitos.findByTipoTramiteIdOrderByOrdenAsc(id),
                campos.findByTipoTramiteIdOrderByOrdenAsc(id));
        if (!p.isEmpty()) {
            throw new IllegalStateException(String.join(" ", p));
        }
        tipos.findByFamiliaAndEstado(t.getFamilia(), TipoTramite.PUBLICADO).ifPresent(anterior -> {
            anterior.setEstado(TipoTramite.RETIRADO);
            anterior.setPublicadoPortal(false);
            tipos.saveAndFlush(anterior);
        });
        t.setEstado(TipoTramite.PUBLICADO);
        t.setPublicadoPortal(true);
        t.setActivo(true);
        t.setPublicadoPorId(usuario.getId());
        t.setFechaPublicacion(LocalDateTime.now());
        registrar(usuario, "TRAMITE_PUBLICADO", t, "Versión " + t.getVersion() + " publicada en el portal");
    }

    // Deja de ofrecerse en el portal; las solicitudes en curso siguen su recorrido
    @Transactional
    public void retirar(Usuario usuario, String familia, String motivo) {
        exigirPermiso(usuario);
        TipoTramite t = tipos.findByFamiliaAndEstado(familia, TipoTramite.PUBLICADO)
                .orElseThrow(() -> new IllegalStateException("El trámite no está publicado."));
        exigirAmbito(usuario, t);
        String texto = texto(motivo, 2000, "El motivo", true);
        t.setEstado(TipoTramite.RETIRADO);
        t.setPublicadoPortal(false);
        registrar(usuario, "TRAMITE_RETIRADO", t, "Versión " + t.getVersion() + " retirada del portal: " + texto);
    }

    // Copia de la última versión (publicada o retirada) como borrador nuevo
    @Transactional
    public TipoTramite nuevaVersion(Usuario usuario, String familia) {
        exigirPermiso(usuario);
        List<TipoTramite> versiones = tipos.findByFamiliaOrderByVersionDesc(familia);
        if (versiones.isEmpty()) {
            throw new NoSuchElementException("Trámite inexistente");
        }
        if (versiones.stream().anyMatch(v -> TipoTramite.BORRADOR.equals(v.getEstado()) || TipoTramite.EN_REVISION.equals(v.getEstado()))) {
            throw new IllegalStateException("Ya hay una versión en preparación: termine esa primero.");
        }
        TipoTramite base = versiones.get(0);
        exigirAmbito(usuario, base);
        TipoTramite n = new TipoTramite();
        n.setFamilia(familia);
        n.setVersion(tipos.ultimaVersion(familia) + 1);
        n.setCodigo(codigoVersion(familia, n.getVersion()));
        n.setEstado(TipoTramite.BORRADOR);
        n.setPublicadoPortal(false);
        n.setActivo(true);
        n.setCreadoPorId(usuario.getId());
        n.setNombre(base.getNombre());
        n.setDescripcion(base.getDescripcion());
        n.setDependenciaRecepcionId(base.getDependenciaRecepcionId());
        n.setTasaGuaranies(base.getTasaGuaranies());
        n.setDiasAdmision(base.getDiasAdmision());
        n.setDiasObservacion(base.getDiasObservacion());
        n.setReferenciaGeo(base.getReferenciaGeo());
        n = tipos.saveAndFlush(n);
        Integer nuevoId = n.getId();
        for (PasoTramite p : pasos.findByTipoTramiteIdOrderByOrdenAsc(base.getId())) {
            PasoTramite c = new PasoTramite();
            c.setTipoTramiteId(nuevoId);
            c.setOrden(p.getOrden());
            c.setNombre(p.getNombre());
            c.setDependenciaId(p.getDependenciaId());
            c.setDiasHabiles(p.getDiasHabiles());
            c.setTipoDocumento(p.getTipoDocumento());
            pasos.save(c);
        }
        for (RequisitoTramite r : requisitos.findByTipoTramiteIdOrderByOrdenAsc(base.getId())) {
            RequisitoTramite c = new RequisitoTramite();
            c.setTipoTramiteId(nuevoId);
            c.setOrden(r.getOrden());
            c.setDescripcion(r.getDescripcion());
            c.setObligatorio(r.getObligatorio());
            requisitos.save(c);
        }
        for (CampoTramite f : campos.findByTipoTramiteIdOrderByOrdenAsc(base.getId())) {
            CampoTramite c = new CampoTramite();
            c.setTipoTramiteId(nuevoId);
            c.setOrden(f.getOrden());
            c.setClave(f.getClave());
            c.setEtiqueta(f.getEtiqueta());
            c.setAyuda(f.getAyuda());
            c.setObligatorio(f.getObligatorio());
            c.setLargoMaximo(f.getLargoMaximo());
            campos.save(c);
        }
        registrar(usuario, "TRAMITE_NUEVA_VERSION", n, "Versión " + n.getVersion() + " creada a partir de la versión " + base.getVersion());
        return n;
    }

    // Un borrador que nunca se publicó se puede descartar
    @Transactional
    public String descartarBorrador(Usuario usuario, Integer id) {
        TipoTramite t = editable(usuario, id);
        if (tipos.solicitudesDe(id) > 0) {
            throw new IllegalStateException("Esta versión ya tiene solicitudes: no se descarta.");
        }
        pasos.deleteAll(pasos.findByTipoTramiteIdOrderByOrdenAsc(id));
        requisitos.deleteAll(requisitos.findByTipoTramiteIdOrderByOrdenAsc(id));
        campos.deleteAll(campos.findByTipoTramiteIdOrderByOrdenAsc(id));
        registrar(usuario, "TRAMITE_BORRADOR_DESCARTADO", t, "Versión " + t.getVersion() + " descartada");
        tipos.delete(t);
        return t.getFamilia();
    }

    // ── Auxiliares ──────────────────────────────────────────────────────────────────

    private TipoTramite editable(Usuario usuario, Integer id) {
        exigirPermiso(usuario);
        TipoTramite t = tipo(id);
        exigirAmbito(usuario, t);
        if (!t.editable()) {
            throw new IllegalStateException("La versión " + t.getVersion() + " está " + t.getEstadoDescripcion().toLowerCase()
                    + ": no se modifica. " + (TipoTramite.EN_REVISION.equals(t.getEstado()) ? "Retírela de revisión para editarla."
                    : "Cree una versión nueva."));
        }
        return t;
    }

    private TipoTramite tipo(Integer id) {
        return tipos.findById(id).orElseThrow(() -> new NoSuchElementException("Trámite inexistente"));
    }

    private void exigirPermiso(Usuario usuario) {
        politica.exigir(usuario, Accion.CONFIGURAR_TRAMITES, "Solo el rol de configurador de trámites configura trámites.");
    }

    private void exigirAmbito(Usuario usuario, TipoTramite t) {
        if (!solicitudes.dependenciasConRol(usuario.getId(), ROLES_CONFIGURACION).contains(t.getDependenciaRecepcionId())) {
            throw new AccessDeniedException("Este trámite lo recibe una oficina fuera de su ámbito de configuración.");
        }
    }

    private void registrar(Usuario usuario, String accion, TipoTramite t, String detalle) {
        auditoria.marcarIp(AuditoriaService.ipDeLaPeticion());
        auditoria.save(AuditoriaSistema.builder()
                .usuario(usuario)
                .accion(accion)
                .entidad("TIPO_TRAMITE")
                .entidadId(t.getId() == null ? null : t.getId().longValue())
                .detalle(t.getFamilia() + " v" + t.getVersion() + ": " + detalle)
                .build());
    }

    private static String resumen(TipoTramite t) {
        return "«" + t.getNombre() + "», recibe " + t.getDependenciaRecepcionId() + ", tasa " + (t.getTasaGuaranies() == null ? "sin" : t.getTasaGuaranies())
                + ", admisión " + t.getDiasAdmision() + " d, observación " + t.getDiasObservacion() + " d";
    }

    static String normalizarCodigo(String texto) {
        String c = sinAcentos(texto == null ? "" : texto).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "-").replaceAll("(^-|-$)", "");
        if (c.length() < 3 || c.length() > 30) {
            throw new IllegalArgumentException("El código debe tener entre 3 y 30 letras o números (por ejemplo, CIERRE-PATENTE).");
        }
        return c;
    }

    static String codigoVersion(String familia, int version) {
        return familia + "-V" + version;
    }

    // Clave interna de un dato del formulario, a partir de su pregunta: "Cuenta catastral" → cuenta_catastral
    static String claveUnica(String etiqueta, Set<String> usadas) {
        String base = sinAcentos(etiqueta).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("(^_+|_+$)", "");
        if (base.isEmpty() || !Character.isLetter(base.charAt(0))) {
            base = "dato_" + base;
        }
        base = base.length() > 34 ? base.substring(0, 34).replaceAll("_+$", "") : base;
        String clave = base;
        for (int i = 2; usadas.contains(clave); i++) {
            clave = base + "_" + i;
        }
        return clave;
    }

    private static String sinAcentos(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    private static String texto(String valor, int maximo, String nombre, boolean obligatorio) {
        String t = PortalService.limpiar(valor);
        if (obligatorio && t.isEmpty()) {
            throw new IllegalArgumentException(nombre + " es obligatorio.");
        }
        if (t.length() > maximo) {
            throw new IllegalArgumentException(nombre + " admite hasta " + maximo + " caracteres.");
        }
        return t;
    }

    private static int rango(Integer valor, int min, int max, String nombre) {
        if (valor == null || valor < min || valor > max) {
            throw new IllegalArgumentException(nombre + " debe estar entre " + min + " y " + max + ".");
        }
        return valor;
    }

    // Intercambia con el vecino de arriba o de abajo (pasa por un orden temporal para no chocar con el índice único)
    static <T> void mover(List<T> lista, java.util.function.Predicate<T> esEste, boolean subir, Function<T, Integer> orden,
                          java.util.function.BiConsumer<T, Integer> fijar, java.util.function.Consumer<T> guardar) {
        int i = -1;
        for (int k = 0; k < lista.size(); k++) {
            if (esEste.test(lista.get(k))) {
                i = k;
            }
        }
        if (i < 0) {
            throw new NoSuchElementException("Elemento inexistente");
        }
        int j = subir ? i - 1 : i + 1;
        if (j < 0 || j >= lista.size()) {
            return;
        }
        T a = lista.get(i);
        T b = lista.get(j);
        int oa = orden.apply(a);
        int ob = orden.apply(b);
        fijar.accept(a, 9999);
        guardar.accept(a);
        fijar.accept(b, oa);
        guardar.accept(b);
        fijar.accept(a, ob);
        guardar.accept(a);
    }

    static <T> void renumerar(List<T> lista, Function<T, Integer> orden, java.util.function.BiConsumer<T, Integer> fijar,
                              java.util.function.Consumer<T> guardar) {
        for (int k = 0; k < lista.size(); k++) {
            if (orden.apply(lista.get(k)) != k + 1) {
                fijar.accept(lista.get(k), k + 1);
                guardar.accept(lista.get(k));
            }
        }
    }
}
