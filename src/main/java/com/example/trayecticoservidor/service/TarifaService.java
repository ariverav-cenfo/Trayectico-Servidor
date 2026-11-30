package com.example.trayecticoservidor.service;

import com.example.trayecticoservidor.dto.TarifaRamalDTO;

import java.util.Map;

/**
 * Servicio de consulta de las tarifas de ARESEP (RF-TP-01) y de los medios de pago (RF-TP-03)
 * de los ramales del CTP.
 */
public interface TarifaService {

    /**
     * Obtiene las tarifas de todos los ramales de una ruta.
     *
     * @param codigoRuta código del CTP de la ruta, p. ej. {@code 0002}.
     * @return tarifa por código del CTP del ramal; los ramales sin tarifa disponible no aparecen.
     */
    Map<String, TarifaRamalDTO> obtenerTarifasDeRuta(String codigoRuta);

    /**
     * Obtiene si los ramales de una ruta aceptan pago electrónico.
     *
     * @param codigoRuta código del CTP de la ruta, p. ej. {@code 0002}.
     * @return {@code true} (efectivo y pago electrónico) o {@code false} (solo efectivo) por
     *         código del CTP del ramal; los ramales sin medio de pago registrado no aparecen.
     */
    Map<String, Boolean> obtenerPagoElectronicoDeRuta(String codigoRuta);
}