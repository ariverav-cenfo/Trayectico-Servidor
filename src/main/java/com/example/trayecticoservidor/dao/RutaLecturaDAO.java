package com.example.trayecticoservidor.dao;

import com.example.trayecticoservidor.dto.GeoJsonLineStringDTO;
import com.example.trayecticoservidor.dto.ParadaRecorridoDTO;
import com.example.trayecticoservidor.dto.RamalResumenDTO;
import com.example.trayecticoservidor.dto.RecorridoResumenDTO;
import com.example.trayecticoservidor.dto.RutaDetalleDTO;
import com.example.trayecticoservidor.dto.RutaResumenDTO;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DAO encargado exclusivamente de la lectura del catálogo de rutas.
 * Utiliza JdbcTemplate para ejecutar consultas SQL nativas sobre las tablas
 * del esquema V2 (rutas, ramales, recorridos).
 */
@Repository
public class RutaLecturaDAO {
    private static final Logger log = LoggerFactory.getLogger(RutaLecturaDAO.class);

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public RutaLecturaDAO(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    /**
     * Obtiene una lista resumida de todas las rutas disponibles en el sistema.
     * Propósito: Alimentar la vista principal de Angular con el código y nombre
     * de las rutas de manera rápida y ligera, sin cargar ramales ni desplazamientos.
     *
     * @return Lista de RutaResumenDTO ordenada alfabéticamente por el código del CTP.
     */
    public List<RutaResumenDTO> obtenerRutas() {
        String sql = """
            SELECT r.codigo_ctp,
                   COALESCE(r.nombre, (
                       SELECT b.descripcion
                       FROM ramales b
                       WHERE b.ruta_id = r.id
                       ORDER BY b.codigo_ctp
                       LIMIT 1
                   )) AS name
            FROM rutas r
            ORDER BY r.codigo_ctp
        """;

        return jdbc.query(sql,
                (rs, rowNum) -> new RutaResumenDTO(
                        rs.getString("codigo_ctp"),
                        rs.getString("name"))
        );
    }

    /**
     * Obtiene el detalle completo de una ruta específica, incluyendo sus ramales
     * y los desplazamientos (recorridos) asociados a cada ramal.
     * Propósito: Resolver el endpoint GET /rutas/{codigo} con una única ida a la base
     * de datos, optimizando el rendimiento.
     *
     * @param codigo El código CTP de la ruta (ej. "0002").
     * @return RutaDetalleDTO con la jerarquía completa, o null si la ruta no existe.
     */
    public RutaDetalleDTO obtenerRutaDetalle(String codigo) {
        Map<Long, List<ParadaRecorridoDTO>> paradasPorRecorrido = obtenerParadasPorRuta(codigo);

        String sql = """
                SELECT r.codigo_ctp AS route_code,
                       r.nombre AS route_name,
                       b.codigo_ctp AS branch_code,
                       b.descripcion AS branch_name,
                       d.id AS desp_id,
                       d.codigo_ctp AS desp_code,
                       d.direccion AS desp_direction,
                       d.activo AS desp_active,
                       ST_AsGeoJSON(ST_Transform(d.geometria, 4326), 6) AS desp_geojson
                FROM rutas r
                LEFT JOIN ramales b ON b.ruta_id = r.id
                LEFT JOIN recorridos d ON d.ramal_id = b.id
                WHERE r.codigo_ctp = ?
                ORDER BY b.codigo_ctp, d.codigo_ctp
                """;

        return jdbc.query(sql, rs -> {
            if (!rs.next()) return null;

            String routeName = rs.getString("route_name");
            if (routeName == null) {
                routeName = rs.getString("branch_name");
            }

            Map<String, RamalBuilder> ramalesMap = new LinkedHashMap<>();

            do {
                String branchCode = rs.getString("branch_code");

                if (branchCode != null) {
                    ramalesMap.putIfAbsent(branchCode, new RamalBuilder(branchCode, rs.getString("branch_name")));

                    String despCode = rs.getString("desp_code");

                    if (despCode != null) {
                        long despId = rs.getLong("desp_id");
                        List<ParadaRecorridoDTO> paradas = paradasPorRecorrido.getOrDefault(despId, List.of());
                        GeoJsonLineStringDTO geometria = parseGeoJson(rs.getString("desp_geojson"));

                        ramalesMap.get(branchCode).desplazamientos.add(new RecorridoResumenDTO(
                                despCode,
                                rs.getString("desp_direction"),
                                rs.getBoolean("desp_active"),
                                paradas,
                                geometria
                        ));
                    }
                }
            } while (rs.next());

            List<RamalResumenDTO> ramales = ramalesMap.values().stream()
                    .map(b -> new RamalResumenDTO(b.codigo, b.nombre, null, null, b.desplazamientos))
                    .toList();

            return new RutaDetalleDTO(codigo, routeName, ramales);
        }, codigo);
    }

    /**
     * Clase auxiliar interna de alcance privado.
     * Propósito: Actuar como un acumulador mutable temporal para los datos del ramal
     * mientras se procesan las filas del ResultSet. Al finalizar, se convierte
     * en el RamalResumenDTO que es inmutable.
     */
    private static class RamalBuilder{
        String codigo;
        String nombre;
        List<RecorridoResumenDTO> desplazamientos = new ArrayList<>();

        RamalBuilder(String codigo, String nombre) {
            this.codigo = codigo;
            this.nombre = nombre;
        }
    }

    private Map<Long, List<ParadaRecorridoDTO>> obtenerParadasPorRuta(String codigoRuta) {
        String sql = """
                SELECT rp.recorrido_id,
                       p.codigo_ctp AS stop_code,
                       p.descripcion AS stop_name,
                       ROUND(CAST(ST_Y(ST_Transform(p.geometria, 4326)) AS NUMERIC), 6) AS lat,
                       ROUND(CAST(ST_X(ST_Transform(p.geometria, 4326)) AS NUMERIC), 6) AS lon
                FROM rutas r
                JOIN ramales b ON b.ruta_id = r.id
                JOIN recorridos d ON d.ramal_id = b.id
                JOIN paradas_recorridos rp ON rp.recorrido_id = d.id
                JOIN paradas p ON p.id = rp.parada_id
                WHERE r.codigo_ctp = ?
                ORDER BY rp.recorrido_id, rp.orden_parada ASC
                """;

        return jdbc.query(sql, rs -> {
            Map<Long, List<ParadaRecorridoDTO>> resultado = new HashMap<>();
            while (rs.next()) {
                long recorridoId = rs.getLong("recorrido_id");
                ParadaRecorridoDTO parada = new ParadaRecorridoDTO(
                        rs.getString("stop_code"),
                        rs.getString("stop_name"),
                        rs.getBigDecimal("lat"),
                        rs.getBigDecimal("lon")
                );
                resultado.computeIfAbsent(recorridoId, k -> new ArrayList<>()).add(parada);
            }
            return resultado;
        }, codigoRuta);
    }

    private GeoJsonLineStringDTO parseGeoJson(String geoJsonStr) {
        if (geoJsonStr == null || geoJsonStr.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(geoJsonStr, GeoJsonLineStringDTO.class);
        } catch (Exception e) {
            log.warn("No se pudo parsear el GeoJSON del recorrido; se devuelve sin geometría", e);
            return null;
        }
    }
}