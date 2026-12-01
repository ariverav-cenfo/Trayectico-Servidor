package com.example.trayecticoservidor.repository;

import com.example.trayecticoservidor.model.HistorialViaje;
import com.example.trayecticoservidor.model.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HistorialViajeRepository extends JpaRepository<HistorialViaje, UUID> {
    List<HistorialViaje> findTop100ByUsuarioOrderBySavedAtDesc(Usuario usuario);
    Optional<HistorialViaje> findByIdAndUsuario(UUID id, Usuario usuario);
    void deleteByIdAndUsuario(UUID id, Usuario usuario);
    void deleteAllByUsuario(Usuario usuario);
}
