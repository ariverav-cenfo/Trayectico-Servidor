package com.example.trayecticoservidor.repository;

import com.example.trayecticoservidor.model.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface UsuarioRepository extends JpaRepository<Usuario, UUID> {
    Optional<Usuario> findByGoogleSub(String googleSub);
    Optional<Usuario> findByCorreo(String correo);
}
