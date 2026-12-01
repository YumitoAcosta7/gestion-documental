package py.gov.asuncion.tic.gestion_documental.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// El perfil "demo" borra y recrea la base: solo arranca con una base de demostración
class GuardaDemoTest {

    @Test
    void aceptaUnaBaseDeDemostracion() {
        assertDoesNotThrow(() -> GuardaDemo.verificar("jdbc:postgresql://localhost:5432/gestion_documental_demo"));
        assertDoesNotThrow(() -> GuardaDemo.verificar("jdbc:postgresql://db:5432/DEMO_municipal?sslmode=disable"));
    }

    @Test
    void rechazaProduccionPruebasYUrlsRaras() {
        assertThrows(IllegalStateException.class, () -> GuardaDemo.verificar("jdbc:postgresql://192.168.129.72:5432/gestion_documental"));
        assertThrows(IllegalStateException.class, () -> GuardaDemo.verificar("jdbc:postgresql://192.168.129.73:5432/gestion_documental_pruebas"));
        // "demo" en el servidor o en los parámetros no cuenta: tiene que estar en el nombre de la base
        assertThrows(IllegalStateException.class, () -> GuardaDemo.verificar("jdbc:postgresql://demo-servidor:5432/gestion_documental"));
        assertThrows(IllegalStateException.class, () -> GuardaDemo.verificar("jdbc:postgresql://srv:5432/gestion_documental?app=demo"));
        assertThrows(IllegalStateException.class, () -> GuardaDemo.verificar(""));
    }

    @Test
    void elMensajeNoMuestraLaContrasena() {
        var e = assertThrows(IllegalStateException.class,
                () -> GuardaDemo.verificar("jdbc:postgresql://srv:5432/gestion_documental?user=x&password=secreta"));
        assertFalse(e.getMessage().contains("secreta"));
    }
}
