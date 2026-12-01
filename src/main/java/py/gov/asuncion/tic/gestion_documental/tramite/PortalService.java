package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

// 🌐 Lo que hace el contribuyente en el portal: presentar, pagar, responder observaciones, desistir y
// consultar. Cada operación comprueba que la solicitud sea suya (docs/diseno-piloto-portal-tramites.md).
@Service
public class PortalService {

    public record Formulario(TipoTramite tipo, List<CampoTramite> campos, List<RequisitoTramite> requisitos, List<PasoTramite> pasos) {}

    public record Detalle(SolicitudTramite solicitud, List<DatoSolicitud> datos, List<AdjuntoSolicitud> adjuntos,
                          List<RequisitoTramite> requisitos, List<EventoSolicitud> eventos, List<PasoTramite> pasos,
                          Optional<DocumentoEmitido> emitido, List<PagoSolicitud> pagos,
                          List<CampoTramite> campos, Map<String, String> valores) {}

    private final TipoTramiteRepository tipos;
    private final CampoTramiteRepository campos;
    private final RequisitoTramiteRepository requisitos;
    private final PasoTramiteRepository pasos;
    private final CiudadanoRepository ciudadanos;
    private final SolicitudTramiteRepository solicitudes;
    private final DatoSolicitudRepository datos;
    private final AdjuntoSolicitudRepository adjuntos;
    private final PagoSolicitudRepository pagos;
    private final EventoSolicitudRepository eventos;
    private final DocumentoEmitidoRepository emitidos;
    private final AlmacenTramites almacen;
    private final BitacoraSolicitud bitacora;
    private final PlazosHabiles plazos;
    private final ConfiguracionPortal configuracion;
    private final ObjectProvider<PasarelaPago> pasarela;

    public PortalService(TipoTramiteRepository tipos, CampoTramiteRepository campos, RequisitoTramiteRepository requisitos,
                         PasoTramiteRepository pasos, CiudadanoRepository ciudadanos, SolicitudTramiteRepository solicitudes,
                         DatoSolicitudRepository datos, AdjuntoSolicitudRepository adjuntos, PagoSolicitudRepository pagos,
                         EventoSolicitudRepository eventos, DocumentoEmitidoRepository emitidos, AlmacenTramites almacen,
                         BitacoraSolicitud bitacora, PlazosHabiles plazos, ConfiguracionPortal configuracion,
                         ObjectProvider<PasarelaPago> pasarela) {
        this.tipos = tipos;
        this.campos = campos;
        this.requisitos = requisitos;
        this.pasos = pasos;
        this.ciudadanos = ciudadanos;
        this.solicitudes = solicitudes;
        this.datos = datos;
        this.adjuntos = adjuntos;
        this.pagos = pagos;
        this.eventos = eventos;
        this.emitidos = emitidos;
        this.almacen = almacen;
        this.bitacora = bitacora;
        this.plazos = plazos;
        this.configuracion = configuracion;
        this.pasarela = pasarela;
    }

    // ── Catálogo ────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<TipoTramite> catalogo() {
        return tipos.findByPublicadoPortalTrueAndActivoTrueOrderByNombreAsc();
    }

    @Transactional(readOnly = true)
    public Formulario formulario(String codigo) {
        TipoTramite tipo = tipoPublicado(codigo);
        return new Formulario(tipo, campos.findByTipoTramiteIdOrderByOrdenAsc(tipo.getId()),
                requisitos.findByTipoTramiteIdOrderByOrdenAsc(tipo.getId()), pasos.findByTipoTramiteIdOrderByOrdenAsc(tipo.getId()));
    }

    // ── Identidad ───────────────────────────────────────────────────────────────────

    // Alta o actualización del contribuyente con los datos que entrega el proveedor de identidad
    @Transactional
    public CiudadanoSesion ingresar(String proveedor, String documento, String nombres, String apellidos, String correo,
                                    String nivelVerificacion) {
        String doc = normalizarDocumento(documento);
        String nom = texto(nombres, 150, "Nombres");
        String ape = texto(apellidos, 150, "Apellidos");
        Ciudadano c = ciudadanos.findByDocumentoIdentidad(doc).orElseGet(() -> {
            Ciudadano nuevo = new Ciudadano();
            nuevo.setDocumentoIdentidad(doc);
            return nuevo;
        });
        c.setNombres(nom);
        c.setApellidos(ape);
        if (correo != null && !correo.isBlank()) {
            c.setCorreo(texto(correo, 150, "Correo"));
        }
        c.setProveedorIdentidad(proveedor);
        c.setNivelVerificacion(nivelVerificacion);
        c.setUltimoIngreso(LocalDateTime.now());
        c = ciudadanos.save(c);
        return new CiudadanoSesion(c.getId(), c.getDocumentoIdentidad(), c.getNombreCompleto());
    }

    // ── Presentación ────────────────────────────────────────────────────────────────

    @Transactional
    public SolicitudTramite presentar(CiudadanoSesion sesion, String codigo, Map<String, String> valores,
                                      Map<Integer, MultipartFile> archivos, boolean declaracionJurada) {
        TipoTramite tipo = tipoPublicado(codigo);
        Ciudadano ciudadano = ciudadanos.findById(sesion.id()).orElseThrow(() -> new AccessDeniedException("Sesión inválida"));
        if (!declaracionJurada) {
            throw new IllegalArgumentException("Debe aceptar la declaración jurada para presentar la solicitud.");
        }
        if (tipo.tieneTasa() && (!configuracion.isPagoHabilitado() || pasarela.getIfAvailable() == null)) {
            throw new IllegalStateException("Este trámite tiene una tasa y el pago en línea todavía no está disponible. Preséntelo en la mesa de entrada.");
        }
        long hoy = solicitudes.countByCiudadanoIdAndFechaCreacionAfter(ciudadano.getId(), LocalDate.now().atStartOfDay());
        if (hoy >= configuracion.getMaxSolicitudesDia()) {
            throw new IllegalStateException("Alcanzó el máximo de " + configuracion.getMaxSolicitudesDia() + " solicitudes por día. Vuelva a intentar mañana.");
        }

        SolicitudTramite s = crearSolicitud(tipo, ciudadano, valores, archivos,
                tipo.tieneTasa() ? EstadoSolicitud.PENDIENTE_PAGO : EstadoSolicitud.PRESENTADA, "PORTAL", null);

        if (s.getEstado() == EstadoSolicitud.PRESENTADA) {
            marcarPresentada(s);
            bitacora.ciudadano(s, "PRESENTACION", null, "Solicitud presentada con declaración jurada. Huella: " + s.getHuellaPresentacion());
        } else {
            bitacora.ciudadano(s, "PRESENTACION", null, "Solicitud cargada con declaración jurada; falta pagar la tasa ("
                    + guaranies(tipo.getTasaGuaranies()) + "). Huella: " + s.getHuellaPresentacion());
        }
        return s;
    }

    // ── Datos de contacto del contribuyente ─────────────────────────────────────────

    @Transactional(readOnly = true)
    public Ciudadano persona(CiudadanoSesion sesion) {
        return ciudadanos.findById(sesion.id()).orElseThrow(() -> new AccessDeniedException("Sesión inválida"));
    }

    @Transactional
    public void actualizarContacto(CiudadanoSesion sesion, String correo, String telefono) {
        Ciudadano c = persona(sesion);
        String mail = limpiar(correo);
        if (!mail.isEmpty() && !mail.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new IllegalArgumentException("El correo no tiene un formato válido.");
        }
        String tel = limpiar(telefono);
        if (!tel.isEmpty() && !tel.matches("^[0-9+()\\s-]{6,40}$")) {
            throw new IllegalArgumentException("El teléfono solo admite números, espacios, +, guiones y paréntesis.");
        }
        c.setCorreo(mail.isEmpty() ? null : texto(mail, 150, "Correo"));
        c.setTelefono(tel.isEmpty() ? null : tel);
    }

    // ── Ingreso en ventanilla ───────────────────────────────────────────────────────

    public record Persona(String documento, String nombres, String apellidos, String correo, String telefono) {}

    // Un funcionario de la oficina receptora carga la solicitud de quien se presenta en persona. Si el trámite tiene
    // tasa, se pagó en la caja: el recibo queda como referencia del pago. La persona después puede seguirla en el portal.
    @Transactional
    public SolicitudTramite presentarEnVentanilla(py.gov.asuncion.tic.gestion_documental.domain.Usuario funcionario, String familia,
                                                  Persona persona, Map<String, String> valores, Map<Integer, MultipartFile> archivos,
                                                  String reciboCaja) {
        TipoTramite tipo = tipoPublicado(familia);
        if (!solicitudes.dependenciasConRol(funcionario.getId(), TramiteInternoService.ROLES_TRAMITE).contains(tipo.getDependenciaRecepcionId())) {
            throw new AccessDeniedException("Este trámite lo recibe otra oficina: lo carga quien atiende esa mesa.");
        }
        String recibo = limpiar(reciboCaja);
        if (tipo.tieneTasa() && recibo.isEmpty()) {
            throw new IllegalArgumentException("Este trámite tiene una tasa de " + guaranies(tipo.getTasaGuaranies())
                    + ": indique el número de recibo de la caja.");
        }
        String doc = normalizarDocumento(persona.documento());
        Ciudadano c = ciudadanos.findByDocumentoIdentidad(doc).orElseGet(() -> {
            Ciudadano nuevo = new Ciudadano();
            nuevo.setDocumentoIdentidad(doc);
            nuevo.setProveedorIdentidad("PRESENCIAL");
            nuevo.setNivelVerificacion("CEDULA_EN_VENTANILLA");
            nuevo.setNombres(texto(persona.nombres(), 150, "Nombres"));
            nuevo.setApellidos(texto(persona.apellidos(), 150, "Apellidos"));
            return nuevo;
        });
        // Si ya existe (por ejemplo, verificada con la identidad electrónica), su nombre no se toca
        if (persona.correo() != null && !persona.correo().isBlank()) {
            c.setCorreo(texto(persona.correo(), 150, "Correo"));
        }
        if (persona.telefono() != null && !persona.telefono().isBlank()) {
            c.setTelefono(texto(persona.telefono(), 40, "Teléfono"));
        }
        c = ciudadanos.save(c);

        SolicitudTramite s = crearSolicitud(tipo, c, valores, archivos, EstadoSolicitud.PRESENTADA, "PRESENCIAL", funcionario.getId());
        if (tipo.tieneTasa()) {
            PagoSolicitud pago = new PagoSolicitud();
            pago.setSolicitudId(s.getId());
            pago.setMontoGuaranies(tipo.getTasaGuaranies());
            pago.setProveedor("CAJA");
            pago.setReferencia("CAJA-" + recibo);
            pago.setEstado(PagoSolicitud.PAGADO);
            pago.setFechaConfirmacion(LocalDateTime.now());
            pago.setRegistradoPorId(funcionario.getId());
            if (pagos.findByReferencia(pago.getReferencia()).isPresent()) {
                throw new IllegalArgumentException("El recibo " + recibo + " ya se usó en otra solicitud.");
            }
            pagos.save(pago);
        }
        marcarPresentada(s);
        bitacora.funcionario(s, "PRESENTACION_VENTANILLA", null, "Solicitud presentada en ventanilla con declaración jurada firmada"
                + (tipo.tieneTasa() ? "; tasa pagada en caja (recibo " + recibo + ")" : "") + ". Huella: " + s.getHuellaPresentacion(),
                true, funcionario, null);
        return s;
    }

    // Común al portal y a la ventanilla: valida y guarda datos y documentos, y calcula la huella de lo presentado
    private SolicitudTramite crearSolicitud(TipoTramite tipo, Ciudadano ciudadano, Map<String, String> valores,
                                            Map<Integer, MultipartFile> archivos, EstadoSolicitud estado, String origen,
                                            Integer registradaPorId) {
        // Datos del formulario: solo los del catálogo, obligatorios completos y dentro del largo
        List<CampoTramite> listaCampos = campos.findByTipoTramiteIdOrderByOrdenAsc(tipo.getId());
        Map<String, String> aceptados = new LinkedHashMap<>();
        for (CampoTramite campo : listaCampos) {
            String valor = limpiar(valores.get(campo.getClave()));
            if (valor.isEmpty()) {
                if (Boolean.TRUE.equals(campo.getObligatorio())) {
                    throw new IllegalArgumentException("Complete el dato \"" + campo.getEtiqueta() + "\".");
                }
                continue;
            }
            if (valor.length() > campo.getLargoMaximo()) {
                throw new IllegalArgumentException("El dato \"" + campo.getEtiqueta() + "\" admite hasta " + campo.getLargoMaximo() + " caracteres.");
            }
            aceptados.put(campo.getClave(), valor);
        }

        // Requisitos: un PDF por requisito; los obligatorios no pueden faltar
        List<RequisitoTramite> listaRequisitos = requisitos.findByTipoTramiteIdOrderByOrdenAsc(tipo.getId());
        for (RequisitoTramite r : listaRequisitos) {
            MultipartFile f = archivos.get(r.getId());
            if (Boolean.TRUE.equals(r.getObligatorio()) && (f == null || f.isEmpty())) {
                throw new IllegalArgumentException("Falta adjuntar: " + r.getDescripcion() + ".");
            }
        }

        int anio = LocalDate.now().getYear();
        SolicitudTramite s = new SolicitudTramite();
        s.setNumero(String.format("SOL-%d-%06d", anio, solicitudes.siguienteNumero(anio)));
        s.setTipoTramite(tipo);
        s.setCiudadano(ciudadano);
        s.setDeclaracionJurada(true);
        s.setEstado(estado);
        s.setOrigen(origen);
        s.setRegistradaPorId(registradaPorId);
        s.setHuellaPresentacion("-"); // se calcula con los adjuntos guardados
        s = solicitudes.save(s);

        StringBuilder contenido = new StringBuilder(tipo.getCodigo()).append('|').append(ciudadano.getDocumentoIdentidad());
        for (CampoTramite campo : listaCampos) {
            String valor = aceptados.get(campo.getClave());
            if (valor == null) {
                continue;
            }
            DatoSolicitud d = new DatoSolicitud();
            d.setSolicitudId(s.getId());
            d.setClave(campo.getClave());
            d.setEtiqueta(campo.getEtiqueta());
            d.setValor(valor);
            datos.save(d);
            contenido.append('|').append(campo.getClave()).append('=').append(valor);
        }
        for (RequisitoTramite r : listaRequisitos) {
            MultipartFile f = archivos.get(r.getId());
            if (f != null && !f.isEmpty()) {
                AdjuntoSolicitud a = guardarAdjunto(s, r.getId(), f);
                contenido.append('|').append(r.getId()).append(':').append(a.getSha256());
            }
        }
        // Huella de lo presentado: datos y archivos tal como llegaron. Queda en la bitácora y en el comprobante.
        s.setHuellaPresentacion(AlmacenTramites.sha256(contenido.toString().getBytes(StandardCharsets.UTF_8)));
        return s;
    }

    // Para el formulario de ventanilla: los trámites publicados que recibe alguna oficina del funcionario
    @Transactional(readOnly = true)
    public List<TipoTramite> tramitesDeVentanilla(py.gov.asuncion.tic.gestion_documental.domain.Usuario funcionario) {
        List<Integer> deps = solicitudes.dependenciasConRol(funcionario.getId(), TramiteInternoService.ROLES_TRAMITE);
        return catalogo().stream().filter(t -> deps.contains(t.getDependenciaRecepcionId())).toList();
    }

    @Transactional(readOnly = true)
    public Formulario formularioVentanilla(py.gov.asuncion.tic.gestion_documental.domain.Usuario funcionario, String familia) {
        Formulario f = formulario(familia);
        if (!solicitudes.dependenciasConRol(funcionario.getId(), TramiteInternoService.ROLES_TRAMITE).contains(f.tipo().getDependenciaRecepcionId())) {
            throw new AccessDeniedException("Este trámite lo recibe otra oficina.");
        }
        return f;
    }

    // ── Pago ────────────────────────────────────────────────────────────────────────

    @Transactional
    public String iniciarPago(CiudadanoSesion sesion, String numero) {
        SolicitudTramite s = propia(sesion, numero);
        if (s.getEstado() != EstadoSolicitud.PENDIENTE_PAGO) {
            throw new IllegalStateException("Esta solicitud no tiene un pago pendiente.");
        }
        PasarelaPago p = pasarela.getIfAvailable();
        if (p == null) {
            throw new IllegalStateException("El pago en línea no está disponible en este momento.");
        }
        PagoSolicitud pago = new PagoSolicitud();
        pago.setSolicitudId(s.getId());
        pago.setMontoGuaranies(s.getTipoTramite().getTasaGuaranies());
        pago.setProveedor(p.proveedor());
        pago.setReferencia(UUID.randomUUID().toString());
        pagos.save(pago);
        return p.urlDePago(pago);
    }

    @Transactional(readOnly = true)
    public PagoSolicitud pagoPendiente(CiudadanoSesion sesion, String referencia) {
        PagoSolicitud pago = pagos.findByReferencia(referencia).orElseThrow(() -> new NoSuchElementException("Pago inexistente"));
        SolicitudTramite s = solicitudes.findById(pago.getSolicitudId()).orElseThrow();
        exigirPropia(sesion, s);
        return pago;
    }

    // Resultado informado por la pasarela. Idempotente: un aviso repetido no cambia nada.
    @Transactional
    public SolicitudTramite registrarResultadoPago(String referencia, boolean pagado) {
        PagoSolicitud pago = pagos.bloquearPorReferencia(referencia).orElseThrow(() -> new NoSuchElementException("Pago inexistente"));
        SolicitudTramite s = solicitudes.findById(pago.getSolicitudId()).orElseThrow();
        if (!PagoSolicitud.PENDIENTE.equals(pago.getEstado())) {
            return s;
        }
        if (!pagado) {
            pago.setEstado(PagoSolicitud.FALLIDO);
            bitacora.sistema(s, "PAGO_FALLIDO", s.getEstado(), "El pago no se completó. Puede intentarlo de nuevo.", true);
            return s;
        }
        pago.setEstado(PagoSolicitud.PAGADO);
        pago.setFechaConfirmacion(LocalDateTime.now());
        if (s.getEstado() == EstadoSolicitud.PENDIENTE_PAGO) {
            EstadoSolicitud anterior = s.getEstado();
            s.setEstado(EstadoSolicitud.PRESENTADA);
            marcarPresentada(s);
            bitacora.sistema(s, "PAGO", anterior, "Tasa pagada: " + guaranies(pago.getMontoGuaranies()) + " (referencia " + referencia + "). La solicitud pasa a verificación.", true);
        } else {
            // Pagó una solicitud que ya no lo esperaba (por ejemplo, desistida): queda registrado para devolverlo
            bitacora.sistema(s, "PAGO_SIN_EFECTO", s.getEstado(), "Se recibió un pago de " + guaranies(pago.getMontoGuaranies())
                    + " con la solicitud en estado " + s.getEstado().getDescripcion() + ". Corresponde gestionar la devolución.", true);
        }
        return s;
    }

    // ── Observaciones y desistimiento ───────────────────────────────────────────────

    // Un dato del formulario corregido al responder una observación
    public record CambioDato(CampoTramite campo, String anterior, String nuevo) {}

    // Compara lo enviado con lo vigente. Un campo que no viene en el envío no cambia; uno obligatorio no se
    // puede vaciar. Devuelve solo los que cambiaron, en el orden del formulario.
    static List<CambioDato> cambiosDeDatos(List<CampoTramite> listaCampos, Map<String, String> actuales, Map<String, String> enviados) {
        List<CambioDato> cambios = new ArrayList<>();
        for (CampoTramite campo : listaCampos) {
            if (!enviados.containsKey(campo.getClave())) {
                continue;
            }
            String nuevo = limpiar(enviados.get(campo.getClave()));
            String anterior = actuales.getOrDefault(campo.getClave(), "");
            if (nuevo.equals(anterior)) {
                continue;
            }
            if (nuevo.isEmpty() && Boolean.TRUE.equals(campo.getObligatorio())) {
                throw new IllegalArgumentException("El dato \"" + campo.getEtiqueta() + "\" es obligatorio: no puede quedar vacío.");
            }
            if (nuevo.length() > campo.getLargoMaximo()) {
                throw new IllegalArgumentException("El dato \"" + campo.getEtiqueta() + "\" admite hasta " + campo.getLargoMaximo() + " caracteres.");
            }
            cambios.add(new CambioDato(campo, anterior, nuevo));
        }
        return cambios;
    }

    @Transactional
    public void responderObservacion(CiudadanoSesion sesion, String numero, String comentario, Map<String, String> valores,
                                     Map<Integer, MultipartFile> reemplazos, MultipartFile adicional) {
        SolicitudTramite s = propia(sesion, numero);
        if (s.getEstado() != EstadoSolicitud.OBSERVADA) {
            throw new IllegalStateException("La solicitud no tiene una observación pendiente.");
        }
        String texto = limpiar(comentario);
        if (texto.length() < 5) {
            throw new IllegalArgumentException("Escriba una respuesta a la observación.");
        }
        if (texto.length() > 2000) {
            throw new IllegalArgumentException("La respuesta admite hasta 2000 caracteres.");
        }

        // Datos corregidos: se actualiza el valor vigente y la bitácora guarda el anterior y el nuevo
        Map<String, DatoSolicitud> vigentes = new HashMap<>();
        datos.findBySolicitudIdOrderByIdAsc(s.getId()).forEach(d -> vigentes.put(d.getClave(), d));
        Map<String, String> actuales = new HashMap<>();
        vigentes.forEach((clave, d) -> actuales.put(clave, d.getValor()));
        List<CambioDato> cambios = cambiosDeDatos(campos.findByTipoTramiteIdOrderByOrdenAsc(s.getTipoTramite().getId()), actuales, valores);
        for (CambioDato c : cambios) {
            DatoSolicitud d = vigentes.get(c.campo().getClave());
            if (c.nuevo().isEmpty()) {
                datos.delete(d);
                continue;
            }
            if (d == null) {
                d = new DatoSolicitud();
                d.setSolicitudId(s.getId());
                d.setClave(c.campo().getClave());
                d.setEtiqueta(c.campo().getEtiqueta());
            }
            d.setValor(c.nuevo());
            datos.save(d);
        }

        Set<Integer> requisitosDelTipo = new HashSet<>();
        requisitos.findByTipoTramiteIdOrderByOrdenAsc(s.getTipoTramite().getId()).forEach(r -> requisitosDelTipo.add(r.getId()));
        int nuevos = 0;
        for (Map.Entry<Integer, MultipartFile> e : reemplazos.entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty() || !requisitosDelTipo.contains(e.getKey())) {
                continue;
            }
            adjuntos.findBySolicitudIdAndRequisitoIdAndVigenteTrue(s.getId(), e.getKey()).forEach(a -> a.setVigente(false));
            guardarAdjunto(s, e.getKey(), e.getValue());
            nuevos++;
        }
        if (adicional != null && !adicional.isEmpty()) {
            guardarAdjunto(s, null, adicional);
            nuevos++;
        }
        EstadoSolicitud anterior = s.getEstado();
        // Vuelve a quien observó, con el plazo completo de nuevo (la observación suspendió el anterior)
        if (s.getPasoActual() == null) {
            s.setEstado(EstadoSolicitud.PRESENTADA);
            s.setPlazoVence(plazos.vencimiento(LocalDate.now(), s.getTipoTramite().getDiasAdmision()));
        } else {
            s.setEstado(EstadoSolicitud.EN_TRAMITE);
            PasoTramite paso = pasos.findByTipoTramiteIdAndOrden(s.getTipoTramite().getId(), s.getPasoActual()).orElseThrow();
            s.setPlazoVence(plazos.vencimiento(LocalDate.now(), paso.getDiasHabiles()));
        }
        StringBuilder detalle = new StringBuilder("Respuesta: ").append(texto);
        if (nuevos > 0) {
            detalle.append(" (").append(nuevos).append(nuevos > 1 ? " documentos nuevos)" : " documento nuevo)");
        }
        if (!cambios.isEmpty()) {
            detalle.append(" Datos corregidos: ");
            for (int i = 0; i < cambios.size(); i++) {
                CambioDato c = cambios.get(i);
                detalle.append(i > 0 ? "; " : "").append(c.campo().getEtiqueta()).append(": «")
                        .append(c.anterior().isEmpty() ? "(vacío)" : c.anterior()).append("» → «")
                        .append(c.nuevo().isEmpty() ? "(vacío)" : c.nuevo()).append("»");
            }
            detalle.append('.');
        }
        bitacora.ciudadano(s, "RESPUESTA_OBSERVACION", anterior, detalle.toString());
    }

    @Transactional
    public void desistir(CiudadanoSesion sesion, String numero, String motivo) {
        SolicitudTramite s = propia(sesion, numero);
        if (!s.getEstado().esAbierta()) {
            throw new IllegalStateException("La solicitud ya está cerrada.");
        }
        EstadoSolicitud anterior = s.getEstado();
        String texto = limpiar(motivo);
        s.setEstado(EstadoSolicitud.DESISTIDA);
        s.setFechaFinalizacion(LocalDateTime.now());
        s.setPlazoVence(null);
        s.setObservacion(texto.isEmpty() ? "Desistida por el contribuyente" : texto);
        bitacora.ciudadano(s, "DESISTIMIENTO", anterior, "El contribuyente desistió" + (texto.isEmpty() ? "." : ": " + texto));
    }

    // ── Consultas ───────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<SolicitudTramite> misSolicitudes(CiudadanoSesion sesion) {
        List<SolicitudTramite> lista = solicitudes.findByCiudadanoIdOrderByFechaCreacionDesc(sesion.id());
        lista.forEach(s -> s.getTipoTramite().getNombre()); // inicializa el tipo para la vista
        return lista;
    }

    @Transactional(readOnly = true)
    public Detalle detalle(CiudadanoSesion sesion, String numero) {
        SolicitudTramite s = propia(sesion, numero);
        Integer tipoId = s.getTipoTramite().getId();
        List<DatoSolicitud> listaDatos = datos.findBySolicitudIdOrderByIdAsc(s.getId());
        Map<String, String> valores = new HashMap<>();
        listaDatos.forEach(d -> valores.put(d.getClave(), d.getValor()));
        return new Detalle(s, listaDatos, adjuntos.findBySolicitudIdOrderByFechaSubidaAscIdAsc(s.getId()),
                requisitos.findByTipoTramiteIdOrderByOrdenAsc(tipoId),
                eventos.findBySolicitudIdAndVisibleCiudadanoTrueOrderByFechaHoraAscIdAsc(s.getId()),
                pasos.findByTipoTramiteIdOrderByOrdenAsc(tipoId),
                emitidos.findFirstBySolicitudIdOrderByFechaEmisionDesc(s.getId()),
                pagos.findBySolicitudIdOrderByFechaCreacionAsc(s.getId()),
                campos.findByTipoTramiteIdOrderByOrdenAsc(tipoId), valores);
    }

    @Transactional(readOnly = true)
    public Archivo adjunto(CiudadanoSesion sesion, String numero, Long adjuntoId) {
        SolicitudTramite s = propia(sesion, numero);
        AdjuntoSolicitud a = adjuntos.findByIdAndSolicitudId(adjuntoId, s.getId()).orElseThrow(() -> new NoSuchElementException("Adjunto inexistente"));
        return new Archivo(a.getNombreOriginal(), almacen.leer(a.getRutaAlmacenamiento()));
    }

    @Transactional(readOnly = true)
    public Archivo resultado(CiudadanoSesion sesion, String numero) {
        SolicitudTramite s = propia(sesion, numero);
        DocumentoEmitido d = emitidos.findFirstBySolicitudIdOrderByFechaEmisionDesc(s.getId())
                .orElseThrow(() -> new NoSuchElementException("La solicitud todavía no tiene un documento emitido"));
        return new Archivo(s.getNumeroExpediente() + "_" + d.getCodigoVerificacion() + ".pdf", almacen.leer(d.getRutaAlmacenamiento()));
    }

    public record Archivo(String nombre, byte[] contenido) {}

    // ── Auxiliares ──────────────────────────────────────────────────────────────────

    private TipoTramite tipoPublicado(String codigo) {
        TipoTramite tipo = tipos.findByFamiliaAndEstado(codigo, TipoTramite.PUBLICADO).orElseThrow(() -> new NoSuchElementException("Trámite inexistente"));
        if (!Boolean.TRUE.equals(tipo.getPublicadoPortal()) || !Boolean.TRUE.equals(tipo.getActivo())) {
            throw new NoSuchElementException("Trámite no disponible en el portal");
        }
        return tipo;
    }

    private SolicitudTramite propia(CiudadanoSesion sesion, String numero) {
        SolicitudTramite s = solicitudes.findByNumero(numero).orElseThrow(() -> new NoSuchElementException("Solicitud inexistente"));
        exigirPropia(sesion, s);
        return s;
    }

    // Otra persona no puede ver ni tocar la solicitud: se responde igual que si no existiera
    private static void exigirPropia(CiudadanoSesion sesion, SolicitudTramite s) {
        if (sesion == null || !s.getCiudadano().getId().equals(sesion.id())) {
            throw new NoSuchElementException("Solicitud inexistente");
        }
    }

    private void marcarPresentada(SolicitudTramite s) {
        s.setFechaPresentacion(LocalDateTime.now());
        s.setPlazoVence(plazos.vencimiento(LocalDate.now(), s.getTipoTramite().getDiasAdmision()));
    }

    private AdjuntoSolicitud guardarAdjunto(SolicitudTramite s, Integer requisitoId, MultipartFile f) {
        AlmacenTramites.Guardado g = almacen.guardarPdf(f, "SOL_" + s.getNumero());
        AdjuntoSolicitud a = new AdjuntoSolicitud();
        a.setSolicitudId(s.getId());
        a.setRequisitoId(requisitoId);
        a.setNombreOriginal(nombreSeguro(f.getOriginalFilename()));
        a.setRutaAlmacenamiento(g.nombre());
        a.setSha256(g.sha256());
        a.setTamanioBytes(g.tamanio());
        return adjuntos.save(a);
    }

    static String normalizarDocumento(String documento) {
        String doc = documento == null ? "" : documento.replaceAll("[^0-9]", "");
        if (doc.length() < 4 || doc.length() > 12) {
            throw new IllegalArgumentException("Número de cédula inválido.");
        }
        return doc;
    }

    private static String texto(String valor, int maximo, String nombre) {
        String t = limpiar(valor);
        if (t.isEmpty() || t.length() > maximo) {
            throw new IllegalArgumentException(nombre + ": dato inválido.");
        }
        return t;
    }

    // Sin caracteres de control (salvo saltos de línea) ni espacios sobrantes
    static String limpiar(String valor) {
        if (valor == null) {
            return "";
        }
        return valor.replaceAll("[\\p{Cntrl}&&[^\\n]]", "").strip();
    }

    private static String nombreSeguro(String nombre) {
        String n = nombre == null ? "documento.pdf" : nombre.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").strip();
        if (n.isEmpty()) {
            n = "documento.pdf";
        }
        return n.length() > 255 ? n.substring(n.length() - 255) : n;
    }

    static String guaranies(Long monto) {
        return monto == null ? "-" : String.format(Locale.ROOT, "%,d", monto).replace(',', '.') + " Gs.";
    }
}
