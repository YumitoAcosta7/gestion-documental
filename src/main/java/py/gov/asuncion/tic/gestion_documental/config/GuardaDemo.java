package py.gov.asuncion.tic.gestion_documental.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 🛑 Protección del perfil "demo" (demo/README.md): ese perfil BORRA Y RECREA las tablas en cada arranque y carga
// datos inventados. Corre antes de crear cualquier bean (también antes de conectarse a la base): si el nombre de la
// base no contiene "demo", la aplicación no arranca. Así nunca se aplica por error a pruebas o producción.
@Component
@Profile("demo")
public class GuardaDemo implements BeanFactoryPostProcessor, EnvironmentAware {

    private static final Pattern NOMBRE_BASE = Pattern.compile("jdbc:postgresql://[^/]+/([^?;]+)");

    private Environment entorno;

    @Override
    public void setEnvironment(Environment environment) {
        this.entorno = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        verificar(entorno.getProperty("spring.datasource.url", ""));
    }

    static void verificar(String url) {
        Matcher m = NOMBRE_BASE.matcher(url);
        if (!m.find() || !m.group(1).toLowerCase(Locale.ROOT).contains("demo")) {
            throw new IllegalStateException("El perfil 'demo' borra y recrea la base en cada arranque: solo se permite con una base "
                    + "cuyo nombre contenga 'demo'. URL recibida: " + url.replaceAll("password=[^&;]*", "password=***"));
        }
    }
}
