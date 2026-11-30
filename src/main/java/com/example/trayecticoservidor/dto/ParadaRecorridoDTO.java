package com.example.trayecticoservidor.dto;

import java.math.BigDecimal;

/**
 * Representa una parada perteneciente a un recorrido específico,
 * con sus coordenadas en WGS84 (grados decimales) para el mapa.
 *
 * @param codigoParadaRecorrido Código identificador de la parada.
 * @param nombreParadaRecorrido Nombre visible de la parada.
 * @param latParadaRecorrido    Latitud en WGS84.
 * @param lonParadaRecorrido    Longitud en WGS84.
 */
public record ParadaRecorridoDTO(
        String codigoParadaRecorrido,
        String nombreParadaRecorrido,
        BigDecimal latParadaRecorrido,
        BigDecimal lonParadaRecorrido
) {
}