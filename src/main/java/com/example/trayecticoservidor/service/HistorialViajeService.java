package com.example.trayecticoservidor.service;

import com.example.trayecticoservidor.dto.ActualizarOpcionViajeRequestDTO;
import com.example.trayecticoservidor.dto.GuardarViajeRequestDTO;
import com.example.trayecticoservidor.dto.ViajeGuardadoDTO;
import com.example.trayecticoservidor.model.HistorialViaje;
import com.example.trayecticoservidor.model.Usuario;
import com.example.trayecticoservidor.repository.HistorialViajeRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class HistorialViajeService {
    private final HistorialViajeRepository historialRepository;
    private final UsuarioService usuarioService;

    public HistorialViajeService(HistorialViajeRepository historialRepository, UsuarioService usuarioService){
        this.historialRepository = historialRepository;
        this.usuarioService = usuarioService;
    }

    @Transactional
    public List<ViajeGuardadoDTO> listarPorUsuario(Jwt jwt){
        Usuario usuario = usuarioService.obtenerORegistrarDesdeJwt(jwt);
        return historialRepository.findTop100ByUsuarioOrderBySavedAtDesc(usuario).stream()
                .map(ViajeGuardadoDTO::fromEntity)
                .toList();
    }

    @Transactional
    public ViajeGuardadoDTO guardar(Jwt jwt, GuardarViajeRequestDTO req) {
        Usuario usuario = usuarioService.obtenerORegistrarDesdeJwt(jwt);
        HistorialViaje nuevo = new HistorialViaje(
                usuario,
                req.origin(),
                req.destination(),
                req.origenLat(),
                req.origenLon(),
                req.destinoLat(),
                req.destinoLon(),
                req.option(),
                req.summary(),
                req.price()
        );
        HistorialViaje guardado = historialRepository.save(nuevo);

        // Mantener un máximo de 100 viajes por usuario
        List<HistorialViaje> todos = historialRepository.findTop100ByUsuarioOrderBySavedAtDesc(usuario);
        if (todos.size() == 100) {
            // Si hay excedentes más antiguos fuera del top 100, se pueden podar en lote si es necesario
        }

        return ViajeGuardadoDTO.fromEntity(guardado);
    }

    @Transactional
    public ViajeGuardadoDTO actualizarOpcion(Jwt jwt, UUID id, ActualizarOpcionViajeRequestDTO req){
        Usuario usuario = usuarioService.obtenerORegistrarDesdeJwt(jwt);
        HistorialViaje viaje = historialRepository.findByIdAndUsuario(id, usuario)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Viaje no encontrado"));
        viaje.setOption(req.option());
        viaje.setSummary(req.summary());
        viaje.setPrice(req.price());
        return ViajeGuardadoDTO.fromEntity(historialRepository.save(viaje));
    }

    @Transactional
    public void eliminar(Jwt jwt, UUID id){
        Usuario usuario = usuarioService.obtenerORegistrarDesdeJwt(jwt);
        historialRepository.deleteByIdAndUsuario(id,usuario);
    }

    @Transactional
    public void  limpiar(Jwt jwt){
        Usuario usuario = usuarioService.obtenerORegistrarDesdeJwt(jwt);
        historialRepository.deleteAllByUsuario(usuario);
    }
}
