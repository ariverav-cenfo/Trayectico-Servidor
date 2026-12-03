package com.example.trayecticoservidor.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "usuarios")
@Getter
@Setter
public class Usuario {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "google_sub", nullable = false, unique = true)
    private String googleSub;

    @Column(name = "correo",nullable = false, unique = true)
    private String correo;

    @Column(name = "creado_en", nullable = false)
    private OffsetDateTime creadoEn;

    @Column(name = "ultimo_acceso", nullable = false)
    private OffsetDateTime ultimoAcceso;

    protected Usuario(){}

    public Usuario(String googleSub, String correo){
        this.googleSub = googleSub;
        this.correo = correo;
        this.creadoEn = OffsetDateTime.now();
        this.ultimoAcceso = this.creadoEn;
    }

}