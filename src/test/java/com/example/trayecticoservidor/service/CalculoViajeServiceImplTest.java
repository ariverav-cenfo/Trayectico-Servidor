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
                tarifa, true
        );
    }
}