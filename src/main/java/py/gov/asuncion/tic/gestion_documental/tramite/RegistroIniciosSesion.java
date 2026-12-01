package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import py.gov.asuncion.tic.gestion_documental.repository.UsuarioRepository;
import py.gov.asuncion.tic.gestion_documental.service.AuditoriaService;

// 🔐 Bitácora de inicios de sesión (V32): cada intento, exitoso o fallido, del sistema interno y del portal,
// con IP y navegador. Inmutable en la base. Antes solo quedaba en el registro de la aplicación.
@Component
public class RegistroIniciosSesion {

    private static final Logger log = LoggerFactory.getLogger(RegistroIniciosSesion.class);

    private final InicioSesionRepository repositorio;
    private final UsuarioRepository usuarios;

    public RegistroIniciosSesion(InicioSesionRepository repositorio, UsuarioRepository usuarios) {
        this.repositorio = repositorio;
        this.usuarios = usuarios;
    }

    // Solo el formulario interno publica estos eventos con usuario y contraseña
    @EventListener
    public void alEntrar(AuthenticationSuccessEvent evento) {
        if (evento.getAuthentication() instanceof UsernamePasswordAuthenticationToken) {
            registrar(InicioSesion.INTERNO, evento.getAuthentication().getName(), true, null);
        }
    }

    @EventListener
    public void alFallar(AbstractAuthenticationFailureEvent evento) {
        if (evento.getAuthentication() instanceof UsernamePasswordAuthenticationToken) {
            String motivo = evento.getException() instanceof LockedException ? "Cuenta bloqueada por intentos fallidos" : "Usuario o contraseña incorrectos";
            registrar(InicioSesion.INTERNO, String.valueOf(evento.getAuthentication().getPrincipal()), false, motivo);
        }
    }

    // En una transacción propia: un fallo al registrar no impide entrar, y lo registrado no se revierte con otra cosa
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrar(String tipo, String cuenta, boolean exito, String motivo) {
        try {
            InicioSesion i = new InicioSesion();
            i.setTipo(tipo);
            String c = cuenta == null ? "" : cuenta.strip();
            i.setCuenta(c.length() > 150 ? c.substring(0, 150) : c);
            if (InicioSesion.INTERNO.equals(tipo)) {
                usuarios.findByUsernameAndActivoTrue(c).ifPresent(u -> i.setUsuarioId(u.getId()));
            }
            i.setExito(exito);
            i.setMotivo(motivo);
            i.setDireccionIp(recortar(AuditoriaService.ipDeLaPeticion(), 45));
            i.setNavegador(recortar(navegador(), 300));
            repositorio.save(i);
        } catch (RuntimeException e) {
            log.warn("No se pudo registrar el inicio de sesión de {}: {}", cuenta, e.getMessage());
        }
    }

    private static String navegador() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest r = attrs.getRequest();
            return r.getHeader("User-Agent");
        }
        return null;
    }

    private static String recortar(String s, int maximo) {
        return s == null || s.length() <= maximo ? s : s.substring(0, maximo);
    }
}
