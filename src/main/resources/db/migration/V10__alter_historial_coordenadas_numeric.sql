ALTER TABLE historia_viajes
    ALTER COLUMN origen_lat TYPE NUMERIC(10, 7),
    ALTER COLUMN origen_lon TYPE NUMERIC(10, 7),
    ALTER COLUMN destino_lat TYPE NUMERIC(10, 7),
    ALTER COLUMN destino_lon TYPE NUMERIC(10, 7);