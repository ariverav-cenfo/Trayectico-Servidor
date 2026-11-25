package com.example.trayecticoservidor.dto;

import java.math.BigDecimal;

/**
 * Representa una parada perteneciente a un recorrido específico,
 * con sus coordenadas en WGS84 (grados decimales) para el mapa.
 *
 * @param codigo_Parada_Recorrido Código identificador de la parada.
 * @param nombre_Parada_Recorrido Nombre visible de la parada.
 * @param lat_Parada_Recorrido    Latitud en WGS84.
 * @param lon_Parada_Recorrido    Longitud en WGS84.
 */
public record ParadaRecorridoDTO(
        String codigo_Parada_Recorrido,
        String nombre_Parada_Recorrido,
        BigDecimal lat_Parada_Recorrido,
        BigDecimal lon_Parada_Recorrido
) {
}