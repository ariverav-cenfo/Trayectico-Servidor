package com.example.trayecticoservidor.dao;

import com.example.trayecticoservidor.AbstractIntegrationTest;
import com.example.trayecticoservidor.model.EquivalenciaRamal;
import com.example.trayecticoservidor.model.TarifaAresep;
import com.example.trayecticoservidor.model.TarifaRamal;
import com.example.trayecticoservidor.model.TipoCoincidencia;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de {@link EquivalenciaRamalDAO} contra PostgreSQL con Testcontainers.
 * Cada prueba corre en una transacción que se revierte al terminar.
 */
@Transactional
class EquivalenciaRamalDAOTest extends AbstractIntegrationTest {

    /** Id del CTP del ramal que se crea antes de cada prueba. */
    private static final int ID_RAMAL_PRUEBA = 900001;

    /** Id del CTP de un ramal que no existe en {@code ramales}. */
    private static final int ID_RAMAL_INEXISTENTE = 900099;

    /** Código del CTP de la ruta de prueba. */
    private static final String CODIGO_RUTA_PRUEBA = "TEST-9001";

    @Autowired
    private EquivalenciaRamalDAO dao;

    @Autowired
    private TarifaAresepDAO tarifaDao;

    @Autowired
    private JdbcTemplate jdbc;

    /**
     * Crea la ruta {@code TEST-9001} con un ramal {@code TEST-9001-A}, porque
     * {@code equivalencias_ramales} exige que el ramal del CTP exista.
     */
    @BeforeEach
    void crearRamalDePrueba() {
        jdbc.update("INSERT INTO rutas (codigo_ctp, id_ctp, nombre) VALUES (?, ?, ?)",
                CODIGO_RUTA_PRUEBA, 900001, "Ruta de prueba");
        jdbc.update("INSERT INTO ramales (ruta_id, codigo_ctp, id_ctp, descripcion) VALUES (?, ?, ?, ?)",
                idRutaPrueba(), "TEST-9001-A", ID_RAMAL_PRUEBA, "Ramal de prueba");
    }

    /** Cargar dos veces las mismas equivalencias actualiza la fila en vez de duplicarla. */
    @Test
    void cargarLasMismasEquivalenciasDosVecesNoAgregaFilas() {
        long cantidadInicial = dao.contar();
        List<EquivalenciaRamal> equivalencias = List.of(equivalencia(ID_RAMAL_PRUEBA, 1.0));

        dao.insertarOActualizarTodas(equivalencias);
        assertEquals(cantidadInicial + 1, dao.contar());

        dao.insertarOActualizarTodas(equivalencias);
        assertEquals(cantidadInicial + 1, dao.contar());
    }

    /** Una equivalencia nueva queda con el pago electrónico sin verificar ({@code NULL}). */
    @Test
    void unaEquivalenciaNuevaQuedaConElPagoElectronicoSinVerificar() {
        dao.insertarOActualizarTodas(List.of(equivalencia(ID_RAMAL_PRUEBA, 1.0)));

        assertNull(jdbc.queryForObject(
                "SELECT acepta_pago_electronico FROM equivalencias_ramales WHERE id_ramal_ctp = ?",
                Boolean.class, ID_RAMAL_PRUEBA));
    }

    /**
     * Recargar actualiza los datos de ARESEP, pero conserva el pago electrónico, que se carga
     * aparte desde {@code data/medios-pago-ramales.csv} (SCRUM-118).
     */
    @Test
    void recargarConservaElPagoElectronicoIngresadoManualmente() {
        dao.insertarOActualizarTodas(List.of(equivalencia(ID_RAMAL_PRUEBA, 0.90)));
        jdbc.update("UPDATE equivalencias_ramales SET acepta_pago_electronico = TRUE WHERE id_ramal_ctp = ?",
                ID_RAMAL_PRUEBA);

        dao.insertarOActualizarTodas(List.of(equivalencia(ID_RAMAL_PRUEBA, 1.0)));

        assertEquals(Boolean.TRUE, jdbc.queryForObject(
                "SELECT acepta_pago_electronico FROM equivalencias_ramales WHERE id_ramal_ctp = ?",
                Boolean.class, ID_RAMAL_PRUEBA));
        assertEquals(new BigDecimal("1.00"), jdbc.queryForObject(
                "SELECT puntaje FROM equivalencias_ramales WHERE id_ramal_ctp = ?",
                BigDecimal.class, ID_RAMAL_PRUEBA));
    }

    /** La llave foránea impide guardar la equivalencia de un ramal que no está importado. */
    @Test
    void rechazaUnRamalQueNoEstaImportado() {
        assertThrows(DataIntegrityViolationException.class, () ->
                dao.insertarOActualizarTodas(List.of(equivalencia(ID_RAMAL_INEXISTENTE, 1.0))));
    }

    /** La tabla solo acepta tipos de coincidencia de ramal, no los de ruta como {@code EXACTA}. */
    @Test
    void rechazaUnTipoDeCoincidenciaDeRuta() {
        EquivalenciaRamal deRuta = new EquivalenciaRamal(CODIGO_RUTA_PRUEBA, ID_RAMAL_PRUEBA, "TEST-9001-A",
                "Ramal de prueba", "99", "TEST-R9001", "RAMAL DE PRUEBA", TipoCoincidencia.EXACTA, 1.0);

        assertThrows(DataIntegrityViolationException.class, () ->
                dao.insertarOActualizarTodas(List.of(deRuta)));
    }

    /** Encuentra los ramales del CTP importados y los ramales de ARESEP que tienen tarifa. */
    @Test
    void buscaLosRamalesImportadosYLosQueTienenTarifa() {
        tarifaDao.insertarOActualizarTodas(List.of(tarifa("TEST-R9001", "TEST-T9001", "350.00")));

        assertTrue(dao.buscarIdsRamalesCtp().contains(ID_RAMAL_PRUEBA));
        assertFalse(dao.buscarIdsRamalesCtp().contains(ID_RAMAL_INEXISTENTE));
        assertTrue(dao.buscarCodigosRamalAresepConTarifa().contains("TEST-R9001"));
        assertFalse(dao.buscarCodigosRamalAresepConTarifa().contains("TEST-R9999"));
    }

    /** Ramal con un solo fraccionamiento: la tarifa es exacta. */
    @Test
    void unRamalConUnaFraccionTieneTarifaExacta() {
        dao.insertarOActualizarTodas(List.of(equivalencia(ID_RAMAL_PRUEBA, 1.0)));
        tarifaDao.insertarOActualizarTodas(List.of(tarifa("TEST-R9001", "TEST-T9001", "350.00")));

        TarifaRamal tarifa = dao.buscarTarifaRamal(ID_RAMAL_PRUEBA).orElseThrow();

        assertEquals(new BigDecimal("350.00"), tarifa.tarifaViajeCompleto());
        assertEquals(1, tarifa.fracciones());
        assertTrue(tarifa.esExacta());
    }

    /** Ramal con dos fraccionamientos: se toma la tarifa más alta y no es exacta. */
    @Test
    void unRamalConVariasFraccionesDevuelveLaTarifaMasAltaYNoEsExacta() {
        dao.insertarOActualizarTodas(List.of(equivalencia(ID_RAMAL_PRUEBA, 1.0)));
        tarifaDao.insertarOActualizarTodas(List.of(
                tarifa("TEST-R9001", "TEST-T9001", "350.00"),
                tarifa("TEST-R9001", "TEST-T9002", "500.00")));

        TarifaRamal tarifa = dao.buscarTarifaRamal(ID_RAMAL_PRUEBA).orElseThrow();

        assertEquals(new BigDecimal("500.00"), tarifa.tarifaViajeCompleto());
        assertEquals(2, tarifa.fracciones());
        assertFalse(tarifa.esExacta());
    }

    /** Sin equivalencia, o con equivalencia pero sin tarifas en ARESEP, no hay tarifa. */
    @Test
    void sinEquivalenciaOSinTarifasNoHayTarifa() {
        assertTrue(dao.buscarTarifaRamal(ID_RAMAL_PRUEBA).isEmpty());

        dao.insertarOActualizarTodas(List.of(equivalencia(ID_RAMAL_PRUEBA, 1.0)));

        assertTrue(dao.buscarTarifaRamal(ID_RAMAL_PRUEBA).isEmpty());
    }

    /**
     * De una ruta solo aparecen los ramales con tarifa, con su código del CTP como llave
     * (SCRUM-116). El ramal B se crea sin equivalencia, así que no debe aparecer.
     */
    @Test
    void lasTarifasDeUnaRutaSoloTraenLosRamalesConTarifa() {
        jdbc.update("INSERT INTO ramales (ruta_id, codigo_ctp, id_ctp, descripcion) VALUES (?, ?, ?, ?)",
                idRutaPrueba(), "TEST-9001-B", 900002, "Ramal sin tarifa");
        dao.insertarOActualizarTodas(List.of(equivalencia(ID_RAMAL_PRUEBA, 1.0)));
        tarifaDao.insertarOActualizarTodas(List.of(tarifa("TEST-R9001", "TEST-T9001", "350.00")));

        Map<String, TarifaRamal> tarifas = dao.buscarTarifasPorCodigoRuta(CODIGO_RUTA_PRUEBA);

        assertEquals(1, tarifas.size());
        assertEquals(new BigDecimal("350.00"), tarifas.get("TEST-9001-A").tarifaViajeCompleto());
        assertTrue(tarifas.get("TEST-9001-A").esExacta());
        assertFalse(tarifas.containsKey("TEST-9001-B"));
    }

    /** Una ruta que no existe no trae tarifas: el mapa queda vacío (SCRUM-116). */
    @Test
    void unaRutaQueNoExisteNoTraeTarifas() {
        assertTrue(dao.buscarTarifasPorCodigoRuta("TEST-NO-EXISTE").isEmpty());
    }

    /**
     * De una ruta solo aparece el pago electrónico de los ramales que lo tienen registrado
     * (SCRUM-118): A acepta pago electrónico, B solo efectivo y C queda sin verificar (NULL).
     */
    @Test
    void elPagoElectronicoDeUnaRutaSoloTraeLosRamalesConElDatoRegistrado() {
        jdbc.update("INSERT INTO ramales (ruta_id, codigo_ctp, id_ctp, descripcion) VALUES (?, ?, ?, ?)",
                idRutaPrueba(), "TEST-9001-B", 900002, "Ramal solo efectivo");
        jdbc.update("INSERT INTO ramales (ruta_id, codigo_ctp, id_ctp, descripcion) VALUES (?, ?, ?, ?)",
                idRutaPrueba(), "TEST-9001-C", 900003, "Ramal sin verificar");
        dao.insertarOActualizarTodas(List.of(
                equivalencia(ID_RAMAL_PRUEBA, 1.0), equivalencia(900002, 1.0), equivalencia(900003, 1.0)));
        jdbc.update("UPDATE equivalencias_ramales SET acepta_pago_electronico = TRUE WHERE id_ramal_ctp = ?",
                ID_RAMAL_PRUEBA);
        jdbc.update("UPDATE equivalencias_ramales SET acepta_pago_electronico = FALSE WHERE id_ramal_ctp = ?",
                900002);

        Map<String, Boolean> pagos = dao.buscarPagoElectronicoPorCodigoRuta(CODIGO_RUTA_PRUEBA);

        assertEquals(2, pagos.size());
        assertEquals(Boolean.TRUE, pagos.get("TEST-9001-A"));
        assertEquals(Boolean.FALSE, pagos.get("TEST-9001-B"));
        assertFalse(pagos.containsKey("TEST-9001-C"));
    }

    /** Una ruta que no existe no trae medios de pago: el mapa queda vacío (SCRUM-118). */
    @Test
    void unaRutaQueNoExisteNoTraeMediosDePago() {
        assertTrue(dao.buscarPagoElectronicoPorCodigoRuta("TEST-NO-EXISTE").isEmpty());
    }

    /**
     * La carga del CSV guarda {@code true}, {@code false} y {@code null} en los ramales con
     * equivalencia, e ignora los que no la tienen (SCRUM-118). B se crea sin equivalencia y
     * 900099 ni siquiera existe en {@code ramales}, así que solo cuentan A y C.
     */
    @Test
    void actualizarElPagoElectronicoSoloCambiaLosRamalesConEquivalencia() {
        jdbc.update("INSERT INTO ramales (ruta_id, codigo_ctp, id_ctp, descripcion) VALUES (?, ?, ?, ?)",
                idRutaPrueba(), "TEST-9001-B", 900002, "Ramal sin equivalencia");
        jdbc.update("INSERT INTO ramales (ruta_id, codigo_ctp, id_ctp, descripcion) VALUES (?, ?, ?, ?)",
                idRutaPrueba(), "TEST-9001-C", 900003, "Ramal solo efectivo");
        dao.insertarOActualizarTodas(List.of(equivalencia(ID_RAMAL_PRUEBA, 1.0), equivalencia(900003, 1.0)));
        Map<Integer, Boolean> pagos = new HashMap<>();
        pagos.put(ID_RAMAL_PRUEBA, true);
        pagos.put(900002, true);
        pagos.put(900003, false);
        pagos.put(ID_RAMAL_INEXISTENTE, true);

        int actualizadas = dao.actualizarPagoElectronico(pagos);

        assertEquals(2, actualizadas);
        assertEquals(Map.of("TEST-9001-A", true, "TEST-9001-C", false),
                dao.buscarPagoElectronicoPorCodigoRuta(CODIGO_RUTA_PRUEBA));
    }

    /**
     * Una fila vacía en el CSV ({@code null}) borra un dato que ya estaba, para que la base
     * siempre quede igual que el archivo (SCRUM-118).
     */
    @Test
    void actualizarConNullDejaElRamalSinDato() {
        dao.insertarOActualizarTodas(List.of(equivalencia(ID_RAMAL_PRUEBA, 1.0)));
        dao.actualizarPagoElectronico(Map.of(ID_RAMAL_PRUEBA, true));
        Map<Integer, Boolean> sinDato = new HashMap<>();
        sinDato.put(ID_RAMAL_PRUEBA, null);

        int actualizadas = dao.actualizarPagoElectronico(sinDato);

        assertEquals(1, actualizadas);
        assertNull(jdbc.queryForObject(
                "SELECT acepta_pago_electronico FROM equivalencias_ramales WHERE id_ramal_ctp = ?",
                Boolean.class, ID_RAMAL_PRUEBA));
    }

    /**
     * Id interno de la ruta de prueba.
     *
     * @return {@code rutas.id} de la ruta {@code TEST-9001}.
     */
    private Long idRutaPrueba() {
        return jdbc.queryForObject("SELECT id FROM rutas WHERE codigo_ctp = ?", Long.class, CODIGO_RUTA_PRUEBA);
    }

    /**
     * Equivalencia {@code NOMBRE_EXACTO} entre un ramal del CTP y el ramal {@code TEST-R9001} de ARESEP.
     *
     * @param idRamalCtp id del CTP del ramal.
     * @param puntaje similitud entre los nombres, de 0 a 1.
     * @return la equivalencia lista para guardarse.
     */
    private static EquivalenciaRamal equivalencia(int idRamalCtp, double puntaje) {
        return new EquivalenciaRamal(CODIGO_RUTA_PRUEBA, idRamalCtp, "TEST-9001-A", "Ramal de prueba",
                "99", "TEST-R9001", "RAMAL DE PRUEBA", TipoCoincidencia.NOMBRE_EXACTO, puntaje);
    }

    /**
     * Fraccionamiento de ARESEP de prueba.
     *
     * @param codigoRamal código del ramal de ARESEP.
     * @param codigoFraccion código único del fraccionamiento.
     * @param tarifaRegular tarifa regular en colones, como texto, p. ej. {@code "350.00"}.
     * @return la tarifa lista para guardarse.
     */
    private static TarifaAresep tarifa(String codigoRamal, String codigoFraccion, String tarifaRegular) {
        LocalDate vigencia = LocalDate.of(2026, 9, 4);
        return new TarifaAresep("99", "RUTA DE PRUEBA", codigoRamal, "RAMAL DE PRUEBA",
                codigoFraccion, "RAMAL DE PRUEBA", new BigDecimal("5.00"),
                new BigDecimal(tarifaRegular), new BigDecimal("0.00"), "RE-001", vigencia,
                "100", null, vigencia, vigencia, "ET-001", "Operador de prueba",
                "Regular", "San Jose");
    }
}