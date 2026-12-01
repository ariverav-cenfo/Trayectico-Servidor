package com.example.trayecticoservidor.dto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GuardarViajeRequestDTO (
        @NotBlank @Size(max = 255) String origin,
        @NotBlank @Size(max = 255) String destination,
        Double origenLat,
        Double origenLon,
        Double destinoLat,
        Double destinoLon,
        @NotBlank @Size(max = 32) String option,
        @NotBlank @Size(max = 255) String summary,
        @Size(max = 64) String price
){

}