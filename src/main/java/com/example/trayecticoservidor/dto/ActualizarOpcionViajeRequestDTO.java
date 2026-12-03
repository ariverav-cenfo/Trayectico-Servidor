package com.example.trayecticoservidor.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ActualizarOpcionViajeRequestDTO (
    @NotBlank @Size(max = 32) String option,
    @NotBlank @Size(max = 255) String summary,
    @Size(max = 64) String price
){}
