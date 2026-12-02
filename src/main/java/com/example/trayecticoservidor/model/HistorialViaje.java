package com.example.trayecticoservidor.model;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Getter
@Setter

@Table(name = "historia_viajes")


public class HistorialViaje {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(nullable = false)
    private String origin;

    @Column(nullable = false)
    private String destination;

    @Column(name = "origen_lat")
    private BigDecimal origenLat;

    @Column(name = "origen_lon")
    private BigDecimal origenLon;

    @Column(name = "destino_lat")
    private BigDecimal destinoLat;

    @Column(name = "destino_lon")
    private BigDecimal destinoLon;

    @Column(nullable = false, length = 32)
    private String option;

    @Column(nullable = false)
    private String summary;

    @Column(length = 64)
    private String price;

    @Column(name = "saved_at", nullable = false)
    private OffsetDateTime savedAt;

    public HistorialViaje(
            Usuario usuario,
            String origin,
            String destination,
            BigDecimal origenLat,
            BigDecimal origenLon,
            BigDecimal destinoLat,
            BigDecimal destinoLon,
            String option,
            String summary,
            String price) {
        this.usuario = usuario;
        this.origin = origin;
        this.destination = destination;
        this.origenLat = origenLat;
        this.origenLon = origenLon;
        this.destinoLat = destinoLat;
        this.destinoLon = destinoLon;
        this.option = option;
        this.summary = summary;
        this.price = price;
        this.savedAt = OffsetDateTime.now();
    }

    public HistorialViaje() {

    }

    public UUID getId() { return id; }
    public Usuario getUsuario() { return usuario; }
    public String getOrigin() { return origin; }
    public String getDestination() { return destination; }
    public BigDecimal getOrigenLat() { return origenLat; }
    public BigDecimal getOrigenLon() { return origenLon; }
    public BigDecimal getDestinoLat() { return destinoLat; }
    public BigDecimal getDestinoLon() { return destinoLon; }
    public String getOption() { return option; }
    public void setOption(String option) { this.option = option; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getPrice() { return price; }
    public void setPrice(String price) { this.price = price; }
    public OffsetDateTime getSavedAt() { return savedAt; }

}
