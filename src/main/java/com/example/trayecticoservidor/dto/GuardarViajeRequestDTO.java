package com.example.trayecticoservidor.dto;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record GuardarViajeRequestDTO (
        @NotBlank @Size(max = 255) String origin,
        @NotBlank @Size(max = 255) String destination,
        @JsonProperty("origenLat") BigDecimal origenLat,
        @JsonProperty("origenLon") BigDecimal origenLon,
        @JsonProperty("destinoLat") BigDecimal destinoLat,
        @JsonProperty("destinoLon") BigDecimal destinoLon,
        @NotBlank @Size(max = 32) String option,
        @NotBlank @Size(max = 255) String summary,
        @Size(max = 64) String price
){

}