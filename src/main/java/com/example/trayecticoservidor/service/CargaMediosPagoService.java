package com.example.trayecticoservidor.service;

import com.example.trayecticoservidor.dao.EquivalenciaRamalDAO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Carga en {@code equivalencias_ramales.acepta_pago_electronico} el medio de pago de cada ramal
 * desde {@code data/medios-pago-ramales.csv} (SCRUM-118, RF-TP-03).
 *
 * <p>ARESEP no publica qué ramales aceptan pago electrónico, así que el dato sale de un archivo
 * de referencia que el equipo arma y documenta en el Drive, con autorización del profesor.
 * La columna {@code criterio} del CSV explica por qué cada ramal tiene su valor.</p>
 *
 * <p>Solo cambian los ramales que ya tienen equivalencia (los demás no tienen fila en
 * {@code equivalencias_ramales}), así que se corre después de cargar las equivalencias.
 * Se puede correr varias veces: la base siempre queda igual que el archivo.</p>
 */
@Service
public class CargaMediosPagoService {

    /** Encabezado esperado del CSV. */
    static final String ENCABEZADO =
            "codigo_ruta_ctp,id_ramal_ctp,codigo_ramal_ctp,descripcion_ctp,acepta_pago_electronico,criterio";

    private static final int CAMPOS = 6;
    private static final int COLUMNA_ID_RAMAL = 1;
    private static final int COLUMNA_PAGO = 4;
    private static final Logger log = LoggerFactory.getLogger(CargaMediosPagoService.class);

    private final EquivalenciaRamalDAO dao;

    /**
     * Construye el servicio con el DAO de equivalencias.
     *
     * @param dao DAO de la tabla {@code equivalencias_ramales}.
     */
    public CargaMediosPagoService(EquivalenciaRamalDAO dao) {
        this.dao = dao;
    }

    /**
     * Lee el CSV completo, lo valida y guarda el medio de pago de cada ramal. Si alguna fila es
     * inválida, no se guarda nada.
     *
     * @param archivo ruta del CSV, por ejemplo {@code data/medios-pago-ramales.csv}.
     * @return conteos de la carga.
     */
    public Resultado cargar(Path archivo) {
        Map<Integer, Boolean> pagos = leer(archivo);
        int conPagoElectronico = 0;
        int soloEfectivo = 0;
        int sinDato = 0;
        for (Boolean acepta : pagos.values()) {
            if (acepta == null) {
                sinDato++;
            } else if (acepta) {
                conPagoElectronico++;
            } else {
                soloEfectivo++;
            }
        }
        int actualizadas = dao.actualizarPagoElectronico(pagos);

        Resultado resultado = new Resultado(pagos.size(), conPagoElectronico, soloEfectivo, sinDato, actualizadas);
        log.info("Carga de medios de pago terminada: {} filas leidas ({} con pago electronico, {} solo efectivo, "
                        + "{} sin dato). {} ramales con equivalencia actualizados; los demas no tienen equivalencia.",
                resultado.leidas(), resultado.conPagoElectronico(), resultado.soloEfectivo(),
                resultado.sinDato(), resultado.actualizadas());
        return resultado;
    }

    /**
     * Lee el CSV en UTF-8 y devuelve el medio de pago por ramal, en el orden del archivo.
     *
     * @param archivo ruta del CSV.
     * @return {@code acepta_pago_electronico} por id del CTP del ramal: {@code true},
     *         {@code false} o {@code null} si la celda está vacía.
     * @throws IllegalStateException si el encabezado no coincide, una fila no tiene 6 campos,
     *                               el valor no es {@code true}, {@code false} ni vacío, o un
     *                               ramal aparece dos veces.
     */
    Map<Integer, Boolean> leer(Path archivo) {
        List<String> lineas;
        try {
            lineas = Files.readAllLines(archivo, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer " + archivo, e);
        }
        if (lineas.isEmpty() || !lineas.getFirst().replace("﻿", "").strip().equals(ENCABEZADO)) {
            throw new IllegalStateException("El archivo " + archivo + " no tiene el encabezado de medios de pago");
        }
        Map<Integer, Boolean> pagos = new LinkedHashMap<>();
        for (int i = 1; i < lineas.size(); i++) {
            String linea = lineas.get(i);
            if (linea.isBlank()) {
                continue;
            }
            int numeroLinea = i + 1;
            List<String> campos = CargaEquivalenciasService.separarCampos(linea);
            if (campos.size() != CAMPOS) {
                throw new IllegalStateException("La linea " + numeroLinea + " tiene " + campos.size()
                        + " campos y se esperaban " + CAMPOS);
            }
            int idRamalCtp = leerIdRamal(campos.get(COLUMNA_ID_RAMAL), numeroLinea);
            if (pagos.containsKey(idRamalCtp)) {
                throw new IllegalStateException("La linea " + numeroLinea + " repite el ramal " + idRamalCtp);
            }
            pagos.put(idRamalCtp, leerPago(campos.get(COLUMNA_PAGO), numeroLinea));
        }
        return pagos;
    }

    /**
     * Convierte el id del ramal a número.
     *
     * @param valor       celda {@code id_ramal_ctp}.
     * @param numeroLinea línea del archivo, para el mensaje de error.
     * @return el id del CTP del ramal.
     */
    private static int leerIdRamal(String valor, int numeroLinea) {
        try {
            return Integer.parseInt(valor.strip());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("La linea " + numeroLinea + " tiene un id_ramal_ctp invalido: '"
                    + valor + "'", e);
        }
    }

    /**
     * Convierte la celda del medio de pago. Solo acepta {@code true}, {@code false} o vacío, para
     * que un error de digitación (por ejemplo {@code si}) no se guarde como {@code false}.
     *
     * @param valor       celda {@code acepta_pago_electronico}.
     * @param numeroLinea línea del archivo, para el mensaje de error.
     * @return {@code true}, {@code false} o {@code null} si la celda está vacía.
     */
    private static Boolean leerPago(String valor, int numeroLinea) {
        return switch (valor.strip().toLowerCase()) {
            case "true" -> true;
            case "false" -> false;
            case "" -> null;
            default -> throw new IllegalStateException("La linea " + numeroLinea
                    + " tiene un acepta_pago_electronico invalido: '" + valor + "' (use true, false o vacio)");
        };
    }

    /**
     * Conteos de una carga de medios de pago.
     *
     * @param leidas             filas del CSV, sin el encabezado.
     * @param conPagoElectronico filas con {@code true}: efectivo y pago electrónico.
     * @param soloEfectivo       filas con {@code false}: solo efectivo.
     * @param sinDato            filas vacías: el ramal queda sin medio de pago registrado.
     * @param actualizadas       ramales con equivalencia que se actualizaron en la base.
     */
    public record Resultado(int leidas, int conPagoElectronico, int soloEfectivo, int sinDato, int actualizadas) {
    }
}