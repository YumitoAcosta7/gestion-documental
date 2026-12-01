package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.stereotype.Component;
import py.gov.asuncion.tic.gestion_documental.service.FeriadoService;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

// 📅 Vencimientos en días hábiles: sin sábados, domingos ni los feriados de la tabla feriados (V18)
@Component
public class PlazosHabiles {

    private final FeriadoService feriadoService;

    public PlazosHabiles(FeriadoService feriadoService) {
        this.feriadoService = feriadoService;
    }

    // Fecha en que vence un plazo de "dias" hábiles contados desde el día siguiente a "desde"
    public LocalDate vencimiento(LocalDate desde, int dias) {
        // Margen amplio para cubrir fines de semana y feriados seguidos
        Set<LocalDate> feriados = feriadoService.feriadosEntre(desde, desde.plusDays(dias * 2L + 30));
        return sumarDiasHabiles(desde, dias, feriados);
    }

    public static LocalDate sumarDiasHabiles(LocalDate desde, int dias, Set<LocalDate> feriados) {
        if (dias < 0) {
            throw new IllegalArgumentException("El plazo no puede ser negativo");
        }
        LocalDate fecha = desde;
        int contados = 0;
        while (contados < dias) {
            fecha = fecha.plusDays(1);
            if (esHabil(fecha, feriados)) {
                contados++;
            }
        }
        return fecha;
    }

    public static boolean esHabil(LocalDate fecha, Set<LocalDate> feriados) {
        DayOfWeek dia = fecha.getDayOfWeek();
        return dia != DayOfWeek.SATURDAY && dia != DayOfWeek.SUNDAY && !feriados.contains(fecha);
    }
}
