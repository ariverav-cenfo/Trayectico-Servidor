package com.example.trayecticoservidor.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;

/**
 * Proposito: Representa un segmento del viaje ya sea en bus o a pie, los campos de bus van null cuando es a pie
 * @param @tipo Tipo de viaje
 * @param @distanciaMetros
 * @param @geometria GeoJson con la info de las coordenadas
 * @param @codigoRuta
 * @param @nombreRuta
 * @param @codigoRamal
 * @param @nombreRamal
 * @param @codigoRecorrido
 * @param @paradaAbordaje
 * @param @paradaDescenso
 * @param @tarifa Tarifa regular del ramal en colones; null si ARESEP no tiene tarifa para el ramal
 * @param @tarifaExacta true si el ramal tiene un solo fraccionamiento; si es false, la tarifa es la del viaje completo (la más alta)
 * @param @aceptaPagoElectronico
 */
public sealed interface TramoResponseDTO
        permits TramoResponseDTO.Caminata, TramoResponseDTO.Bus {

    @Nullable Object geometria();

    String tipo();

    record Caminata(
            @JsonProperty("tipo") String tipo,
            @JsonProperty("distancia_metros") Integer distanciaMetros,
            @JsonProperty("geometria") GeoJsonLineStringDTO geometria
    ) implements TramoResponseDTO {}

    record Bus(
            @JsonProperty("tipo") String tipo,
            @JsonProperty("distancia_metros") Integer distanciaMetros,
            @JsonProperty("geometria") GeoJsonLineStringDTO geometria,
            @JsonProperty("codigo_ruta") String codigoRuta,
            @JsonProperty("nombre_ruta") String nombreRuta,
            @JsonProperty("codigo_ramal") String codigoRamal,
            @JsonProperty("nombre_ramal") String nombreRamal,
            @JsonProperty("codigo_recorrido") String codigoRecorrido,
            @JsonProperty("parada_abordaje") ParaResponseDTO paradaAbordaje,
            @JsonProperty("parada_descenso") ParaResponseDTO paradaDescenso,
            @JsonProperty("tarifa") BigDecimal tarifa,
            @JsonProperty("tarifa_exacta") Boolean tarifaExacta,
            @JsonProperty("acepta_pago_electronico") Boolean aceptaPagoElectronico
    ) implements TramoResponseDTO {}

    static TramoResponseDTO segmentoCaminata(Integer distanciaMetros, GeoJsonLineStringDTO geometria) {
        return new Caminata("caminata", distanciaMetros, geometria);
    }

    static TramoResponseDTO segmentoBus(
            Integer distanciaMetros, GeoJsonLineStringDTO geometria,
            String codigoRuta, String nombreRuta,
            String codigoRamal, String nombreRamal,
            String codigoRecorrido, ParaResponseDTO paradaAbordaje,
            ParaResponseDTO paradaDescenso, BigDecimal tarifa,
            Boolean tarifaExacta, Boolean aceptaPagoElectronico
    ) {
        return new Bus(
                "bus", distanciaMetros, geometria,
                codigoRuta, nombreRuta, codigoRamal, nombreRamal,
                codigoRecorrido, paradaAbordaje, paradaDescenso,
                tarifa, tarifaExacta, aceptaPagoElectronico
        );
    }
}