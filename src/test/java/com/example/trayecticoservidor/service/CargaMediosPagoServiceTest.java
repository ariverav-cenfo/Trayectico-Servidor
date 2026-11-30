package com.example.trayecticoservidor.service;

import com.example.trayecticoservidor.AbstractIntegrationTest;
import com.example.trayecticoservidor.dao.EquivalenciaRamalDAO;
import com.example.trayecticoservidor.model.EquivalenciaRamal;
import com.example.trayecticoservidor.model.TipoCoincidencia;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de {@link CargaMediosPagoService} (SCRUM-118) con archivos CSV temporales y
 * PostgreSQL en Testcontainers. Cada prueba corre en una transacción que se revierte al terminar.
 *
 * <p>Antes de cada prueba se crea la ruta {@code TEST-9001} con tres ramales: 900001 y 900002 con
 * equivalencia, y 900003 sin equivalencia.</p>
 */
@Transactional
class CargaMediosPagoServiceTest extends AbstractIntegrationTest {

    /** Ruta del CSV real del repositorio, relativa a la raíz del proyecto. */
    private static final Path CSV_DEL_REPO = Path.of("data", "medios-pago-ramales.csv");

    @Autowired
    private CargaMediosPagoService servicio;

    @Autowired
    private EquivalenciaRamalDAO dao;

    @Autowired
    private JdbcTemplate jdbc;

    @TempDir
    Path carpetaTemporal;

    /** Crea la ruta de prueba, sus tres ramales y la equivalencia de 900001 y 900002. */
    @BeforeEach
    void prepararBase() {
        jdbc.update("INSERT INTO rutas (codigo_ctp, id_ctp, nombre) VALUES (?, ?, ?)",
                "TEST-9001", 900001, "Ruta de prueba");
        Long rutaId = jdbc.queryForObject(
                "SELECT id FROM rutas WHERE codigo_ctp = ?", Long.class, "TEST-9001");
        for (int idCtp : new int[] {900001, 900002, 900003}) {
            jdbc.update("INSERT INTO ramales (ruta_id, codigo_ctp, id_ctp, descripcion) VALUES (?, ?, ?, ?)",
                    rutaId, "TEST-" + idCtp, idCtp, "Ramal de prueba");
        }
        dao.insertarOActualizarTodas(List.of(equivalencia(900001), equivalencia(900002)));
    }

    /**
     * Guarda {@code true} y {@code false} en los ramales con equivalencia y cuenta aparte el que
     * no la tiene.
     */
    @Test
    void cargaElMedioDePagoDeLosRamalesConEquivalencia() throws IOException {
        Path csv = csv(
                "TEST-9001,900001,TEST-900001,RAMAL A,true,GAM: San Jose",
                "TEST-9001,900002,TEST-900002,RAMAL B,false,Fuera de la GAM: Limon",
                "TEST-9001,900003,TEST-900003,RAMAL C,true,GAM: San Jose");

        CargaMediosPagoService.Resultado resultado = servicio.cargar(csv);

        assertEquals(new CargaMediosPagoService.Resultado(3, 2, 1, 0, 2), resultado);
        assertEquals(Map.of("TEST-900001", true, "TEST-900002", false),
                dao.buscarPagoElectronicoPorCodigoRuta("TEST-9001"));
    }

    /** Una celda vacía deja el ramal sin dato, aunque antes tuviera uno. */
    @Test
    void unaCeldaVaciaDejaElRamalSinDato() throws IOException {
        servicio.cargar(csv("TEST-9001,900001,TEST-900001,RAMAL A,true,GAM: San Jose"));

        CargaMediosPagoService.Resultado resultado =
                servicio.cargar(csv("TEST-9001,900001,TEST-900001,RAMAL A,,Sin criterio: se deja sin dato"));

        assertEquals(new CargaMediosPagoService.Resultado(1, 0, 0, 1, 1), resultado);
        assertNull(jdbc.queryForObject(
                "SELECT acepta_pago_electronico FROM equivalencias_ramales WHERE id_ramal_ctp = ?",
                Boolean.class, 900001));
    }

    /** Cargar dos veces el mismo archivo deja la base igual. */
    @Test
    void cargarDosVecesDejaLaBaseIgual() throws IOException {
        Path archivo = csv(
                "TEST-9001,900001,TEST-900001,RAMAL A,true,GAM: San Jose",
                "TEST-9001,900002,TEST-900002,RAMAL B,false,Fuera de la GAM: Limon");
        servicio.cargar(archivo);
        Map<String, Boolean> antes = dao.buscarPagoElectronicoPorCodigoRuta("TEST-9001");

        servicio.cargar(archivo);

        assertEquals(antes, dao.buscarPagoElectronicoPorCodigoRuta("TEST-9001"));
    }

    /**
     * Un valor que no es {@code true}, {@code false} ni vacío detiene la carga sin guardar nada,
     * aunque las filas anteriores estén bien.
     */
    @Test
    void unValorInvalidoDetieneLaCargaSinGuardarNada() throws IOException {
        Path archivo = csv(
                "TEST-9001,900001,TEST-900001,RAMAL A,true,GAM: San Jose",
                "TEST-9001,900002,TEST-900002,RAMAL B,si,GAM: San Jose");

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> servicio.cargar(archivo));

        assertTrue(error.getMessage().contains("linea 3"));
        assertTrue(dao.buscarPagoElectronicoPorCodigoRuta("TEST-9001").isEmpty());
    }

    /** Un ramal repetido en el archivo es un error: no se sabría cuál valor vale. */
    @Test
    void rechazaUnRamalRepetido() throws IOException {
        Path archivo = csv(
                "TEST-9001,900001,TEST-900001,RAMAL A,true,GAM: San Jose",
                "TEST-9001,900001,TEST-900001,RAMAL A,false,Fuera de la GAM: Limon");

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> servicio.cargar(archivo));

        assertTrue(error.getMessage().contains("repite el ramal 900001"));
    }

    /** Un archivo sin el encabezado de medios de pago se rechaza antes de leer las filas. */
    @Test
    void rechazaUnArchivoConOtroEncabezado() throws IOException {
        Path archivo = carpetaTemporal.resolve("otro.csv");
        Files.writeString(archivo, "id,valor\n900001,true\n", StandardCharsets.UTF_8);

        assertThrows(IllegalStateException.class, () -> servicio.cargar(archivo));
    }

    /**
     * El CSV real del repositorio se puede leer completo: cumple el formato y no repite ramales.
     * Si alguien lo edita a mano y lo daña, esta prueba lo detecta.
     */
    @Test
    void elCsvDelRepositorioEsValido() {
        Map<Integer, Boolean> pagos = servicio.leer(CSV_DEL_REPO);

        assertEquals(1485, pagos.size());
    }

    /**
     * Escribe un CSV temporal con el encabezado de medios de pago y las filas indicadas.
     *
     * @param filas filas del CSV, sin el encabezado.
     * @return ruta del archivo creado.
     * @throws IOException si no se puede escribir el archivo.
     */
    private Path csv(String... filas) throws IOException {
        Path archivo = Files.createTempFile(carpetaTemporal, "medios-pago", ".csv");
        String contenido = CargaMediosPagoService.ENCABEZADO + "\n" + String.join("\n", filas) + "\n";
        Files.writeString(archivo, contenido, StandardCharsets.UTF_8);
        return archivo;
    }

    /**
     * Equivalencia {@code NOMBRE_EXACTO} de prueba para un ramal del CTP.
     *
     * @param idRamalCtp id del CTP del ramal.
     * @return la equivalencia lista para guardarse.
     */
    private static EquivalenciaRamal equivalencia(int idRamalCtp) {
        return new EquivalenciaRamal("TEST-9001", idRamalCtp, "TEST-" + idRamalCtp, "Ramal de prueba",
                "99", "TEST-R9001", "RAMAL DE PRUEBA", TipoCoincidencia.NOMBRE_EXACTO, 1.0);
    }
}