package com.example.trayecticoservidor.dto;

import java.util.List;

/**
 * Contiene los datos de un desplazamiento o recorrido individual de una ruta,
 * incluyendo sus paradas ordenadas y el trazado geográfico en GeoJSON LineString (WGS84).
 *
 * @param codigoRecorrido  Identificador del recorrido.
 * @param sentidoRecorrido Dirección del trayecto.
 * @param activo           Indica si el recorrido está operativo.
 * @param paradas          Lista ordenada de paradas del recorrido.
 * @param geometria        Trazado del recorrido como GeoJSON LineString [lon, lat] en WGS84.
 */
public record RecorridoResumenDTO(
        String codigoRecorrido,
        String sentidoRecorrido,
        boolean activo,
        List<ParadaRecorridoDTO> paradas,
        GeoJsonLineStringDTO geometria
) {
    public RecorridoResumenDTO(String codigoRecorrido, String sentidoRecorrido, boolean activo) {
        this(codigoRecorrido, sentidoRecorrido, activo, List.of(), null);
    }
}