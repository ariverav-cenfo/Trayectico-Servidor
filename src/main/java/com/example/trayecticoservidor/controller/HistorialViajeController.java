package com.example.trayecticoservidor.controller;

import com.example.trayecticoservidor.dto.ActualizarOpcionViajeRequestDTO;
import com.example.trayecticoservidor.dto.GuardarViajeRequestDTO;
import com.example.trayecticoservidor.dto.ViajeGuardadoDTO;
import com.example.trayecticoservidor.service.HistorialViajeService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/historial")
public class HistorialViajeController {
    private final HistorialViajeService historialService;

    public HistorialViajeController(HistorialViajeService historialService){
        this.historialService = historialService;
    }

    @GetMapping
    public List<ViajeGuardadoDTO> listar(@AuthenticationPrincipal Jwt jwt){
        return historialService.listarPorUsuario(jwt);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ViajeGuardadoDTO guardar(@AuthenticationPrincipal Jwt jwt,
                                    @Valid @RequestBody GuardarViajeRequestDTO request) {
        return historialService.guardar(jwt, request);
    }

    @PutMapping("/{id}")
    public ViajeGuardadoDTO actualizarOpcion(@AuthenticationPrincipal Jwt jwt,
                                             @PathVariable UUID id,
                                             @Valid @RequestBody ActualizarOpcionViajeRequestDTO request) {
        return historialService.actualizarOpcion(jwt, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eliminar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        historialService.eliminar(jwt, id);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void limpiar(@AuthenticationPrincipal Jwt jwt){

        historialService.limpiar(jwt);
    }


}
