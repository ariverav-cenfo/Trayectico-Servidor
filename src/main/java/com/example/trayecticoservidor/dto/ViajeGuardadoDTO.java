package com.example.trayecticoservidor.dto;

import com.example.trayecticoservidor.model.HistorialViaje;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record ViajeGuardadoDTO (
        UUID id,
        String origin,
        String destination,
        @JsonProperty("origenLat") BigDecimal origenLat,
        @JsonProperty("origenLon") BigDecimal origenLon,
        @JsonProperty("destinoLat") BigDecimal destinoLat,
        @JsonProperty("destinoLon") BigDecimal destinoLon,
        String option,
        String summary,
        String price,
        @JsonProperty("savedAt") OffsetDateTime savedAt
){
    public static ViajeGuardadoDTO fromEntity(HistorialViaje entity){
        return new ViajeGuardadoDTO(
                entity.getId(),
                entity.getOrigin(),
                entity.getDestination(),
                entity.getOrigenLat(),
                entity.getOrigenLon(),
                entity.getDestinoLat(),
                entity.getDestinoLon(),
                entity.getOption(),
                entity.getSummary(),
                entity.getPrice(),
                entity.getSavedAt()
        );
    }
}

