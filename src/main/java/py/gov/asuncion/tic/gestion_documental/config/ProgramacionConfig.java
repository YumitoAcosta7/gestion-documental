package py.gov.asuncion.tic.gestion_documental.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// Tareas programadas (envío de los avisos por correo). Se apagan con app.tareas-programadas=false (pruebas).
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.tareas-programadas", havingValue = "true", matchIfMissing = true)
public class ProgramacionConfig {
}
