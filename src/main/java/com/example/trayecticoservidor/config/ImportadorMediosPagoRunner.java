package com.example.trayecticoservidor.config;

import com.example.trayecticoservidor.service.CargaMediosPagoService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/**
 * Carga el medio de pago de cada ramal al arrancar, solo si se pasa
 * {@code --trayectico.importar-medios-pago=<ruta del CSV>} (SCRUM-118).
 *
 * <p>Se corre después de cargar las equivalencias: el medio de pago se guarda en
 * {@code equivalencias_ramales}, así que los ramales sin equivalencia no cambian (ver README).</p>
 */
@Component
@ConditionalOnProperty(name = "trayectico.importar-medios-pago")
public class ImportadorMediosPagoRunner implements CommandLineRunner {

    private final CargaMediosPagoService servicio;
    private final String archivo;

    /**
     * Construye el runner con el servicio de carga y la ruta del CSV.
     *
     * @param servicio servicio que lee, valida y guarda los medios de pago.
     * @param archivo  ruta del CSV, por ejemplo {@code data/medios-pago-ramales.csv}.
     */
    public ImportadorMediosPagoRunner(CargaMediosPagoService servicio,
                                      @Value("${trayectico.importar-medios-pago}") String archivo) {
        this.servicio = servicio;
        this.archivo = archivo;
    }

    /**
     * Ejecuta la carga. Los conteos quedan en el log del servicio.
     *
     * @param args argumentos de la línea de comandos (no se usan).
     */
    @Override
    public void run(String... args) {
        servicio.cargar(Path.of(archivo));
    }
}
