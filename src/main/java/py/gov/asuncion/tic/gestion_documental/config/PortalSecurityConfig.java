package py.gov.asuncion.tic.gestion_documental.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

// 🌐 Seguridad del portal del contribuyente (docs/diseno-piloto-portal-tramites.md §3).
// Cadena propia para /portal y /verificar, evaluada antes que la interna (SecurityConfig):
// - el contribuyente queda en otro atributo de la sesión (PORTAL_CONTEXTO): su ingreso no abre el sistema
//   interno, y la sesión de un funcionario no abre el portal;
// - solo existe el rol CIUDADANO; las acciones del sistema interno no se otorgan nunca aquí.
@Configuration
public class PortalSecurityConfig {

    public static final String ATRIBUTO_CONTEXTO = "PORTAL_CONTEXTO";
    public static final String ROL = "CIUDADANO";

    @Bean
    public HttpSessionSecurityContextRepository repositorioContextoPortal() {
        HttpSessionSecurityContextRepository repositorio = new HttpSessionSecurityContextRepository();
        repositorio.setSpringSecurityContextKey(ATRIBUTO_CONTEXTO);
        return repositorio;
    }

    @Bean
    @Order(1)
    public SecurityFilterChain cadenaPortal(HttpSecurity http, HttpSessionSecurityContextRepository repositorioContextoPortal) throws Exception {
        http
            .securityMatcher("/portal", "/portal/**", "/verificar", "/verificar/**")
            .securityContext(contexto -> contexto.securityContextRepository(repositorioContextoPortal))
            .csrf(csrf -> csrf.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse()))
            .headers(headers -> headers
                .cacheControl(cache -> cache.disable())
                .contentSecurityPolicy(csp -> csp.policyDirectives(SecurityConfig.POLITICA_CONTENIDO))
                .frameOptions(marcos -> marcos.sameOrigin())
                .referrerPolicy(referencia -> referencia.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.SAME_ORIGIN))
                .permissionsPolicyHeader(permisos -> permisos.policy("camera=(), microphone=(), geolocation=(), payment=()")))
            .authorizeHttpRequests(auth -> auth
                // Públicos: catálogo, ingreso y verificación de documentos emitidos
                .requestMatchers("/portal", "/portal/", "/portal/ingresar", "/portal/ingresar/**", "/portal/ayuda").permitAll()
                .requestMatchers("/verificar", "/verificar/**").permitAll()
                .anyRequest().hasRole(ROL))
            .exceptionHandling(e -> e.authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint("/portal/ingresar")))
            // Salir del portal borra solo el contexto del portal (no la sesión entera)
            .logout(logout -> logout
                .logoutUrl("/portal/salir")
                .logoutSuccessUrl("/portal?salida")
                .invalidateHttpSession(false)
                .clearAuthentication(true));
        return http.build();
    }
}
