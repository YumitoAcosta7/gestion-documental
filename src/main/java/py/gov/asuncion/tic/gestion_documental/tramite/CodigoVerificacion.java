package py.gov.asuncion.tic.gestion_documental.tramite;

import java.security.SecureRandom;
import java.util.Locale;

// 🔑 Código de verificación de un documento emitido: 12 caracteres al azar en 3 grupos (XXXX-XXXX-XXXX).
// Sin letras ni números que se confunden al leerlos (0/O, 1/I/L). 31^12 ≈ 8·10^17 combinaciones:
// no se puede adivinar el de otra persona.
public final class CodigoVerificacion {

    static final String ALFABETO = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final SecureRandom AZAR = new SecureRandom();

    private CodigoVerificacion() {
    }

    public static String nuevo() {
        StringBuilder sb = new StringBuilder(14);
        for (int i = 0; i < 12; i++) {
            if (i > 0 && i % 4 == 0) {
                sb.append('-');
            }
            sb.append(ALFABETO.charAt(AZAR.nextInt(ALFABETO.length())));
        }
        return sb.toString();
    }

    // Lo que tipea una persona: minúsculas, espacios o sin guiones. Devuelve null si no tiene la forma válida.
    public static String normalizar(String texto) {
        if (texto == null) {
            return null;
        }
        String limpio = texto.toUpperCase(Locale.ROOT).replaceAll("[^0-9A-Z]", "");
        if (limpio.length() != 12) {
            return null;
        }
        for (char c : limpio.toCharArray()) {
            if (ALFABETO.indexOf(c) < 0) {
                return null;
            }
        }
        return limpio.substring(0, 4) + "-" + limpio.substring(4, 8) + "-" + limpio.substring(8);
    }
}
