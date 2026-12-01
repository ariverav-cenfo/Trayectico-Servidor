package com.example.trayecticoservidor.dao;

import com.example.trayecticoservidor.model.TramoRutaInterno;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementSetter;
import org.springframework.jdbc.core.RowMapper;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CalculoViajeDAOImplTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private PreparedStatement preparedStatement;

    @Mock
    private ResultSet resultSet;

    private CalculoViajeDAOImpl dao;

    @BeforeEach
    void setUp() {
        dao = new CalculoViajeDAOImpl(jdbcTemplate);
    }

    @Test
    @SuppressWarnings("unchecked")
    void buscarOpcionesViaje_conResultados_asignaParametrosYMapeaTramo() throws Exception {
        BigDecimal origenLat = new BigDecimal("9.93650");
        BigDecimal origenLon = new BigDecimal("-84.09485");
        BigDecimal destinoLat = new BigDecimal("9.95890");
        BigDecimal destinoLon = new BigDecimal("-84.12055");
        double maxDistancia = 1000.0;

        when(resultSet.getInt("distancia_bus")).thenReturn(2500);
        when(resultSet.getString("geometria_geojson"))
                .thenReturn("{\"type\":\"LineString\",\"coordinates\":[[-84.09485,9.93650],[-84.12055,9.95890]]}");
        when(resultSet.getString("codigo_ruta")).thenReturn("0010");
        when(resultSet.getString("nombre_ruta")).thenReturn("Ruta San José - Heredia");
        when(resultSet.getString("codigo_ramal")).thenReturn("0010-F");
        when(resultSet.getString("nombre_ramal")).thenReturn("Ramal Principal");
        when(resultSet.getString("codigo_recorrido")).thenReturn("0010-F-1");
        when(resultSet.getString("parada_origen_codigo")).thenReturn("P1");
        when(resultSet.getString("parada_origen_nombre")).thenReturn("Parada Origen");
        when(resultSet.getBigDecimal("parada_origen_lat")).thenReturn(origenLat);
        when(resultSet.getBigDecimal("parada_origen_lon")).thenReturn(origenLon);
        when(resultSet.getString("parada_destino_codigo")).thenReturn("P2");
        when(resultSet.getString("parada_destino_nombre")).thenReturn("Parada Destino");
        when(resultSet.getBigDecimal("parada_destino_lat")).thenReturn(destinoLat);
        when(resultSet.getBigDecimal("parada_destino_lon")).thenReturn(destinoLon);
        when(resultSet.getBigDecimal("tarifa")).thenReturn(new BigDecimal("355.00"));
        when(resultSet.getInt("fracciones")).thenReturn(1);
        when(resultSet.getObject("acepta_pago_electronico", Boolean.class)).thenReturn(true);

        when(jdbcTemplate.query(anyString(), any(PreparedStatementSetter.class), any(RowMapper.class)))
                .thenAnswer(invocation -> {
                    PreparedStatementSetter pss = invocation.getArgument(1);
                    RowMapper<List<TramoRutaInterno>> rowMapper = invocation.getArgument(2);
                    pss.setValues(preparedStatement);
                    return List.of(rowMapper.mapRow(resultSet, 0));
                });

        List<List<TramoRutaInterno>> resultado = dao.buscarOpcionesViaje(
                origenLat, origenLon, destinoLat, destinoLon, maxDistancia
        );

        // Verifica orden exacto de parámetros en el PreparedStatement (lon antes que lat para ST_MakePoint)
        verify(preparedStatement).setDouble(1, origenLon.doubleValue());
        verify(preparedStatement).setDouble(2, origenLat.doubleValue());
        verify(preparedStatement).setDouble(3, destinoLon.doubleValue());
        verify(preparedStatement).setDouble(4, destinoLat.doubleValue());
        verify(preparedStatement).setDouble(5, maxDistancia);
        verify(preparedStatement).setDouble(6, maxDistancia);

        assertEquals(1, resultado.size());
        assertEquals(1, resultado.get(0).size());

        TramoRutaInterno tramo = resultado.get(0).get(0);
        assertEquals("bus", tramo.tipo());
        assertEquals(2500, tramo.distanciaMetros());
        assertEquals("0010", tramo.codigoRuta());
        assertEquals("Ruta San José - Heredia", tramo.nombreRuta());
        assertEquals("0010-F", tramo.codigoRamal());
        assertEquals("Ramal Principal", tramo.nombreRamal());
        assertEquals("0010-F-1", tramo.codigoRecorrido());
        assertEquals("P1", tramo.paradaAbordajeCodigo());
        assertEquals("Parada Origen", tramo.paradaAbordajeNombre());
        assertEquals(origenLat, tramo.paradaAbordajeLat());
        assertEquals(origenLon, tramo.paradaAbordajeLon());
        assertEquals("P2", tramo.paradaDescensoCodigo());
        assertEquals("Parada Destino", tramo.paradaDescensoNombre());
        assertEquals(destinoLat, tramo.paradaDescensoLat());
        assertEquals(destinoLon, tramo.paradaDescensoLon());
        assertEquals(new BigDecimal("355.00"), tramo.tarifa());
        assertEquals(Boolean.TRUE, tramo.tarifaExacta());
        assertEquals(Boolean.TRUE, tramo.aceptaPagoElectronico());
    }

    @Test
    @SuppressWarnings("unchecked")
    void buscarOpcionesViaje_sinResultados_retornaListaVacia() {
        when(jdbcTemplate.query(anyString(), any(PreparedStatementSetter.class), any(RowMapper.class)))
                .thenReturn(List.of());

        List<List<TramoRutaInterno>> resultado = dao.buscarOpcionesViaje(
                new BigDecimal("9.93650"),
                new BigDecimal("-84.09485"),
                new BigDecimal("9.95890"),
                new BigDecimal("-84.12055"),
                1000.0
        );

        assertTrue(resultado.isEmpty());
    }
}