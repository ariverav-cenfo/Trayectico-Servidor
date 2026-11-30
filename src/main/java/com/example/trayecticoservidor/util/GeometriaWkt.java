package com.example.trayecticoservidor.util;


import ctpcliente.model.Coordenada;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

// Convierte una lista de puntos en el texto que entiende PostGIS: LINESTRING(x yt, x y, ..)
public final class GeometriaWkt {

    private GeometriaWkt() { }

    // null si no hay al menos dos puntos: un LINESTRING de un solo punto es inválido
    public static String linea(List<Coordenada> puntos) {
        if (puntos == null || puntos.size() < 2) {
            return null;
        }
        // Locale.ROOT es obligatorio: con el idioma de Costa Rica, Java escribe "491500,5 y PostGIS no lo entiende"
        return puntos.stream()
                .map(coordenada -> String.format(Locale.ROOT, "%.3f %.3f", coordenada.x(), coordenada.y()))
                .collect(Collectors.joining(", ", "LINESTRING(", ")"));
    }

    /**
     * Devuelve el trazado orientado en el mismo sentido que las paradas ordenadas.
     * Si la mayoría de paradas retroceden a lo largo de la línea, invierte los vértices.
     */
    public static List<Coordenada> orientarSegunParadas(List<Coordenada> trazado,
                                                        List<Coordenada> paradasOrdenadas) {
        if (trazado == null || trazado.size() < 2
                || paradasOrdenadas == null || paradasOrdenadas.size() < 2) {
            return trazado;
        }

        if (!estaInvertido(trazado, paradasOrdenadas)) {
            return trazado;
        }

        List<Coordenada> invertido = new ArrayList<>(trazado);
        Collections.reverse(invertido);
        return List.copyOf(invertido);
    }

    static boolean estaInvertido(List<Coordenada> trazado, List<Coordenada> paradasOrdenadas) {
        int crecientes = 0;
        int decrecientes = 0;
        double anterior = distanciaSobreLinea(trazado, paradasOrdenadas.get(0));

        for (int i = 1; i < paradasOrdenadas.size(); i++) {
            double actual = distanciaSobreLinea(trazado, paradasOrdenadas.get(i));
            if (actual > anterior) {
                crecientes++;
            } else if (actual < anterior) {
                decrecientes++;
            }
            anterior = actual;
        }
        return decrecientes > crecientes;
    }

    // Proyecta un punto sobre el segmento más cercano del LineString (CRTM05 en metros)
    // y devuelve la distancia acumulada desde el inicio de la línea hasta esa proyección.
    private static double distanciaSobreLinea(List<Coordenada> linea, Coordenada punto) {
        double mejorDistSq = Double.POSITIVE_INFINITY;
        double mejorAcumulada = 0.0;
        double acumulada = 0.0;

        for (int i = 0; i < linea.size() - 1; i++) {
            Coordenada a = linea.get(i);
            Coordenada b = linea.get(i + 1);

            double dx = b.x() - a.x();
            double dy = b.y() - a.y();
            double lenSq = dx * dx + dy * dy;

            double t = 0.0;
            if (lenSq > 0.0) {
                t = ((punto.x() - a.x()) * dx + (punto.y() - a.y()) * dy) / lenSq;
                t = Math.max(0.0, Math.min(1.0, t));
            }

            double projX = a.x() + t * dx;
            double projY = a.y() + t * dy;
            double distSq = Math.pow(punto.x() - projX, 2) + Math.pow(punto.y() - projY, 2);

            double segLen = Math.sqrt(lenSq);
            if (distSq < mejorDistSq) {
                mejorDistSq = distSq;
                mejorAcumulada = acumulada + t * segLen;
            }
            acumulada += segLen;
        }
        return mejorAcumulada;
    }
}
