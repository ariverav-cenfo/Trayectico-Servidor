CREATE TABLE usuarios(
                         id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                         google_sub VARCHAR(255) NOT NULL UNIQUE,
                         correo VARCHAR(255) NOT NULL UNIQUE,
                         creado_en TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                         ultimo_acceso TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE historia_viajes(
                                id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                usuario_id UUID NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
                                origin VARCHAR(255) NOT NULL,
                                destination VARCHAR(255) NOT NULL,
                                origen_lat DOUBLE PRECISION,
                                origen_lon DOUBLE PRECISION,
                                destino_lat DOUBLE PRECISION,
                                destino_lon DOUBLE PRECISION,
                                option VARCHAR(32) NOT NULL,
                                summary VARCHAR(255) NOT NULL,
                                price VARCHAR(64),
                                saved_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_historial_viajes_usuario_saved_at
    ON historia_viajes(usuario_id,saved_at DESC);