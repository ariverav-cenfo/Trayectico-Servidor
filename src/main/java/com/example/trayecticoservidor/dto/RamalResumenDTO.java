package com.example.trayecticoservidor.dto;

import java.util.List;

/**
 *Propósito: Agrupar y organizar los recorridos bajo una variante específica de la ruta (ramal).
 *Funcionalidad:
 *Sirve como nodo intermedio en el endpoint detallado "GET /rutas/{codigo}".
 *Modela la realidad de negocio del CTP donde una ruta matriz puede tener varias desviaciones.
 *Contiene una lista de los recorridos que pertenecen única y exclusivamente a este ramal,
 *permitiendo que el frontend de Angular organice la información en el panel lateral.
 *@param codigoRamal El identificador único del ramal.
 *@param nombreRamal El nombre o descripción del ramal.
 *@param recorridos Colección de recorridos asociados a este ramal.
 *@param tarifa Tarifa del ramal según ARESEP, o {@code null} si no hay tarifa disponible.
 *@param aceptaPagoElectronico {@code true} si acepta efectivo y pago electrónico, {@code false}
 *       si solo acepta efectivo, o {@code null} si el medio de pago no está registrado (RF-TP-03).
 */
public record RamalResumenDTO(
        String codigoRamal,
        String nombreRamal,
        TarifaRamalDTO tarifa,
        Boolean aceptaPagoElectronico,
        List<RecorridoResumenDTO> recorridos
) {

    /**
     * Devuelve una copia de este ramal con la tarifa y el medio de pago indicados.
     *
     * @param tarifa Tarifa del ramal, o {@code null} si no hay tarifa disponible.
     * @param aceptaPagoElectronico Medio de pago del ramal, o {@code null} si no está registrado.
     * @return un ramal igual a este, con la tarifa y el medio de pago.
     */
    public RamalResumenDTO conTarifaYPago(TarifaRamalDTO tarifa, Boolean aceptaPagoElectronico) {
        return new RamalResumenDTO(codigoRamal, nombreRamal, tarifa, aceptaPagoElectronico, recorridos);
    }
}