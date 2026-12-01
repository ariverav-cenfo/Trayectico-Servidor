package com.example.trayecticoservidor.dto;

import com.example.trayecticoservidor.model.HistorialViaje;
import java.time.OffsetDateTime;
import java.util.UUID;

public record ViajeGuardadoDTO (
        UUID id,
        String origin,
        String destination,
        Double origenLat,
        Double origenLon,
        Double destinoLat,
        Double destinoLon,
        String option,
        String summary,
        String price,
        OffsetDateTime savedAt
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

