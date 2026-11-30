package com.example.trayecticoservidor.service;

import com.example.trayecticoservidor.dao.CalculoViajeDAO;
import com.example.trayecticoservidor.dto.LocalizacionRequestDTO;
import com.example.trayecticoservidor.dto.OpcionesViajeResponseDTO;
import com.example.trayecticoservidor.dto.TramoResponseDTO;
import com.example.trayecticoservidor.dto.ViajeRequestDTO;
import com.example.trayecticoservidor.dto.ViajeResponseDTO;
import com.example.trayecticoservidor.model.TramoRutaInterno;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CalculoViajeServiceImplTest {

    @Mock
    private CalculoViajeDAO calculoViajeDAO;

    private CalculoViajeService service;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = JsonMapper.builder().build();
        service = new CalculoViajeServiceImpl(calculoViajeDAO, objectMapper);
    }

    @Test
    void geoJsonInvalido_noLanzaExcepcion_yElTramoSaleSinGeometria() {
        TramoRutaInterno tramo = crearTramoBus("esto no es GeoJSON", null);

        when(calculoViajeDAO.buscarOpcionesViaje(any(), any(), any(), any(), eq(1000.0)))
                .thenReturn(List.of(List.of(tramo)));

        ViajeRequestDTO request = crearRequestValido();

        ViajeResponseDTO respuesta = assertDoesNotThrow(() -> service.calcularViaje(request));

        TramoResponseDTO tramoBus = respuesta.opciones().get(0).tramos().stream()
                .filter(t -> "bus".equals(t.tipo()))
                .findFirst()
                .orElseThrow();
        assertNull(tramoBus.geometria());
    }

    @Test
    void calcularViaje_conGeoJsonValidoYTarifa_retornaTramosYGeometria() {
        String geoJsonValido = """
                {
                  "type": "LineString",
                  "coordinates": [[-84.09485, 9.93650], [-84.12055, 9.95890]]
                }
                """;
        TramoRutaInterno tramo = crearTramoBus(geoJsonValido, new BigDecimal("500.00"));

        when(calculoViajeDAO.buscarOpcionesViaje(any(), any(), any(), any(), eq(1000.0)))
                .thenReturn(List.of(List.of(tramo)));

        ViajeResponseDTO respuesta = service.calcularViaje(crearRequestValido());

        assertEquals(1, respuesta.opciones().size());
        OpcionesViajeResponseDTO opcion = respuesta.opciones().get(0);
        assertEquals(0, opcion.transbordos());
        // Caminata inicial + tramo bus + caminata final
        assertEquals(3, opcion.tramos().size());

        TramoResponseDTO tramoBus = opcion.tramos().stream()
                .filter(t -> "bus".equals(t.tipo()))
                .findFirst()
                .orElseThrow();
        assertNotNull(tramoBus.geometria());
    }

    @Test
    void calcularViaje_ordenaOpcionesPorCantidadDeTransbordos() {
        TramoRutaInterno tramo1 = crearTramoBus("{}", new BigDecimal("400.00"));
        TramoRutaInterno tramo2 = crearTramoBus("{}", new BigDecimal("450.00"));

        // Primera opción con 2 buses (1 transbordo), segunda con 1 bus (0 transbordos)
        when(calculoViajeDAO.buscarOpcionesViaje(any(), any(), any(), any(), eq(1000.0)))
                .thenReturn(List.of(
                        List.of(tramo1, tramo2),
                        List.of(tramo1)
                ));

        ViajeResponseDTO respuesta = service.calcularViaje(crearRequestValido());

        assertEquals(2, respuesta.opciones().size());
        assertEquals(0, respuesta.opciones().get(0).transbordos());
        assertEquals(1, respuesta.opciones().get(1).transbordos());
    }

    @Test
    void calcularViaje_sinResultados_retornaListaVacia() {
        when(calculoViajeDAO.buscarOpcionesViaje(any(), any(), any(), any(), eq(1000.0)))
                .thenReturn(List.of());

        ViajeResponseDTO respuesta = service.calcularViaje(crearRequestValido());

        assertTrue(respuesta.opciones().isEmpty());
    }

    @Test
    void calcularViaje_conRequestNuloOCoordenadasNulas_lanzaIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> service.calcularViaje(null));

        ViajeRequestDTO sinOrigen = new ViajeRequestDTO(
                null,
                new LocalizacionRequestDTO(new BigDecimal("9.95890"), new BigDecimal("-84.12055"))
        );
        assertThrows(IllegalArgumentException.class, () -> service.calcularViaje(sinOrigen));

        ViajeRequestDTO conLatNula = new ViajeRequestDTO(
                new LocalizacionRequestDTO(null, new BigDecimal("-84.09485")),
                new LocalizacionRequestDTO(new BigDecimal("9.95890"), new BigDecimal("-84.12055"))
        );
        assertThrows(IllegalArgumentException.class, () -> service.calcularViaje(conLatNula));
    }

    @Test
    void calcularViaje_conCoordenadasFueraDeRango_lanzaIllegalArgumentException() {
        ViajeRequestDTO latInvalida = new ViajeRequestDTO(
                new LocalizacionRequestDTO(new BigDecimal("95.0"), new BigDecimal("-84.09485")),
                new LocalizacionRequestDTO(new BigDecimal("9.95890"), new BigDecimal("-84.12055"))
        );
        assertThrows(IllegalArgumentException.class, () -> service.calcularViaje(latInvalida));

        ViajeRequestDTO lonInvalida = new ViajeRequestDTO(
                new LocalizacionRequestDTO(new BigDecimal("9.93650"), new BigDecimal("-185.0")),
                new LocalizacionRequestDTO(new BigDecimal("9.95890"), new BigDecimal("-84.12055"))
        );
        assertThrows(IllegalArgumentException.class, () -> service.calcularViaje(lonInvalida));
    }

    @Test
    void viajeConTransbordo_sumaLaTarifaDeCadaTramoEnBus() {
        TramoRutaInterno primero = tramoBus("0010", "P1", "9.93650", "-84.09485", "P2", "9.95890", "-84.12055",
                new BigDecimal("355.00"), true, true);
        TramoRutaInterno segundo = tramoBus("0020", "P3", "9.95900", "-84.12060", "P4", "9.97000", "-84.13000",
                new BigDecimal("480.00"), false, null);

        ViajeResponseDTO respuesta = calcular(List.of(primero, segundo));
        OpcionesViajeResponseDTO opcion = respuesta.opciones().get(0);

        assertEquals(1, opcion.transbordos());
        assertEquals(0, new BigDecimal("835.00").compareTo(opcion.costoTotal()));

        List<TramoResponseDTO.Bus> buses = tramosEnBus(opcion);
        assertEquals(0, new BigDecimal("355.00").compareTo(buses.get(0).tarifa()));
        assertEquals(Boolean.TRUE, buses.get(0).tarifaExacta());
        assertEquals(Boolean.TRUE, buses.get(0).aceptaPagoElectronico());
        assertEquals(0, new BigDecimal("480.00").compareTo(buses.get(1).tarifa()));
        assertEquals(Boolean.FALSE, buses.get(1).tarifaExacta());
        assertNull(buses.get(1).aceptaPagoElectronico());

        // Los tramos a pie no suman al costo: son Caminata, que no lleva campos de tarifa.
        assertTrue(opcion.tramos().stream()
                .filter(t -> "caminata".equals(t.tipo()))
                .allMatch(TramoResponseDTO.Caminata.class::isInstance));
    }

    @Test
    void tramoSinTarifa_elViajeNoTieneCostoTotal() {
        TramoRutaInterno conTarifa = tramoBus("0010", "P1", "9.93650", "-84.09485", "P2", "9.95890", "-84.12055",
                new BigDecimal("355.00"), true, true);
        TramoRutaInterno sinTarifa = tramoBus("0020", "P3", "9.95900", "-84.12060", "P4", "9.97000", "-84.13000",
                null, null, null);

        OpcionesViajeResponseDTO opcion = calcular(List.of(conTarifa, sinTarifa)).opciones().get(0);

        assertNull(opcion.costoTotal());
        List<TramoResponseDTO.Bus> buses = tramosEnBus(opcion);
        assertEquals(0, new BigDecimal("355.00").compareTo(buses.get(0).tarifa()));
        assertNull(buses.get(1).tarifa());
        assertNull(buses.get(1).tarifaExacta());
    }

    private ViajeRequestDTO crearRequestValido() {
        return new ViajeRequestDTO(
                new LocalizacionRequestDTO(new BigDecimal("9.93650"), new BigDecimal("-84.09485")),
                new LocalizacionRequestDTO(new BigDecimal("9.95890"), new BigDecimal("-84.12055"))
        );
    }

    private TramoRutaInterno crearTramoBus(String geoJson, BigDecimal tarifa) {
        return new TramoRutaInterno(
                "bus", 1000, geoJson,
                "0010", "Ruta prueba", "0010-F", "Ramal prueba", "0010-F-1",
                "P1", "Parada 1", new BigDecimal("9.93650"), new BigDecimal("-84.09485"),
                "P2", "Parada 2", new BigDecimal("9.95890"), new BigDecimal("-84.12055"),
                tarifa, tarifa == null ? null : Boolean.TRUE, true
        );
    }

    /**
     * Corre el cálculo con un DAO falso que devuelve una sola opción con los tramos dados.
     */
    private static ViajeResponseDTO calcular(List<TramoRutaInterno> tramos) {
        CalculoViajeDAO dao = (oLat, oLon, dLat, dLon, max) -> List.of(tramos);
        CalculoViajeService service = new CalculoViajeServiceImpl(dao, JsonMapper.builder().build());
        ViajeRequestDTO request = new ViajeRequestDTO(
                new LocalizacionRequestDTO(new BigDecimal("9.93650"), new BigDecimal("-84.09485")),
                new LocalizacionRequestDTO(new BigDecimal("9.97000"), new BigDecimal("-84.13000")));
        return service.calcularViaje(request);
    }

    private static List<TramoResponseDTO.Bus> tramosEnBus(OpcionesViajeResponseDTO opcion) {
        return opcion.tramos().stream()
                .filter(TramoResponseDTO.Bus.class::isInstance)
                .map(TramoResponseDTO.Bus.class::cast)
                .toList();
    }

    private static TramoRutaInterno tramoBus(String codigoRuta,
                                             String abordaje, String latAbordaje, String lonAbordaje,
                                             String descenso, String latDescenso, String lonDescenso,
                                             BigDecimal tarifa, Boolean tarifaExacta, Boolean aceptaPagoElectronico) {
        return new TramoRutaInterno(
                "bus", 1000, "{\"type\":\"LineString\",\"coordinates\":[[-84.1,9.9],[-84.2,9.95]]}",
                codigoRuta, "Ruta " + codigoRuta, codigoRuta + "-A", "Ramal " + codigoRuta, codigoRuta + "-A-1",
                abordaje, "Parada " + abordaje, new BigDecimal(latAbordaje), new BigDecimal(lonAbordaje),
                descenso, "Parada " + descenso, new BigDecimal(latDescenso), new BigDecimal(lonDescenso),
                tarifa, tarifaExacta, aceptaPagoElectronico);
    }
}