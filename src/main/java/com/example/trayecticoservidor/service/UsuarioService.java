package com.example.trayecticoservidor.service;

import com.example.trayecticoservidor.model.Usuario;
import com.example.trayecticoservidor.repository.UsuarioRepository;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

@Service
public class UsuarioService {
    private final UsuarioRepository usuarioRepository;
    public UsuarioService(UsuarioRepository usuarioRepository){
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional
    public Usuario obtenerORegistrarDesdeJwt(Jwt jwt){
        String sub = jwt.getSubject();
        String correo = jwt.getClaimAsString("email");

        return usuarioRepository.findByGoogleSub(sub)
                .map(usuario -> {
                    usuario.setUltimoAcceso(OffsetDateTime.now());
                    if (correo != null && !correo.equals(usuario.getCorreo())){
                        usuario.setCorreo(correo);
                    }
                    return usuarioRepository.save(usuario);
                })
                .orElseGet(() -> usuarioRepository.save(new Usuario(sub, correo)));
    }
}
