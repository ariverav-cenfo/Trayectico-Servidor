package com.example.trayecticoservidor.util;

import ctpcliente.model.Coordenada;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class GeometriaWktTest {

    @Test
    void usaPuntoDecimalAunqueElIdiomaUseComa() {
        Locale anterior = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("es-CR"));
        try {
            String wkt = GeometriaWkt.linea(List.of(
                    new Coordenada(491500.5, 1098200.0),
                    new Coordenada(491600.0, 1098300.25)));
            assertEquals("LINESTRING(491500.500 1098200.000, 491600.000 1098300.250)", wkt);
        } finally {
            Locale.setDefault(anterior);
        }
    }

    @Test
    void menosDeDosPuntosNoEsLinea() {
        assertNull(GeometriaWkt.linea(List.of(new Coordenada(491500.0, 1098200.0))));
        assertNull(GeometriaWkt.linea(List.of()));
        assertNull(GeometriaWkt.linea(null));
    }

    @Test
    void trazadoNormal_noSeInvierte() {
        List<Coordenada> trazado = List.of(
                new Coordenada(490000, 1100000),
                new Coordenada(490100, 1100000),
                new Coordenada(490200, 1100000)
        );
        // Paradas ligeramente desplazadas de la calle (caso real del CTP)
        List<Coordenada> paradas = List.of(
                new Coordenada(490010, 1100004),
                new Coordenada(490105, 1099996),
                new Coordenada(490190, 1100003)
        );

        List<Coordenada> resultado = GeometriaWkt.orientarSegunParadas(trazado, paradas);

        assertSame(trazado, resultado);
    }

    @Test
    void trazadoInvertido_seInvierteParaCoincidirConParadas() {
        Coordenada p1 = new Coordenada(490000, 1100000);
        Coordenada p2 = new Coordenada(490100, 1100000);
        Coordenada p3 = new Coordenada(490200, 1100000);

        List<Coordenada> trazadoInvertido = List.of(p3, p2, p1);
        List<Coordenada> paradas = List.of(
                new Coordenada(490010, 1100004),
                new Coordenada(490105, 1099996),
                new Coordenada(490190, 1100003)
        );

        List<Coordenada> resultado = GeometriaWkt.orientarSegunParadas(trazadoInvertido, paradas);

        assertEquals(List.of(p1, p2, p3), resultado);
    }

    @Test
    void rutaCircularNormal_noSeInvierte() {
        // Circuito cerrado en sentido antihorario: (0,0) -> (100,0) -> (100,100) -> (0,100) -> (0,0)
        List<Coordenada> trazado = List.of(
                new Coordenada(0, 0),
                new Coordenada(100, 0),
                new Coordenada(100, 100),
                new Coordenada(0, 100),
                new Coordenada(0, 0)
        );
        List<Coordenada> paradas = List.of(
                new Coordenada(50, 2),
                new Coordenada(98, 50),
                new Coordenada(50, 98),
                new Coordenada(2, 50)
        );

        List<Coordenada> resultado = GeometriaWkt.orientarSegunParadas(trazado, paradas);

        assertSame(trazado, resultado);
    }

    @Test
    void rutaCircularInvertida_seInvierte() {
        // Mismo circuito cerrado pero digitalizado en sentido horario
        Coordenada a = new Coordenada(0, 0);
        Coordenada b = new Coordenada(100, 0);
        Coordenada c = new Coordenada(100, 100);
        Coordenada d = new Coordenada(0, 100);

        List<Coordenada> trazadoInvertido = List.of(a, d, c, b, a);
        List<Coordenada> paradas = List.of(
                new Coordenada(50, 2),
                new Coordenada(98, 50),
                new Coordenada(50, 98),
                new Coordenada(2, 50)
        );

        List<Coordenada> resultado = GeometriaWkt.orientarSegunParadas(trazadoInvertido, paradas);

        assertEquals(List.of(a, b, c, d, a), resultado);
    }

    @Test
    void trazadoOParadasInsuficientes_devuelveTrazadoSinCambios() {
        List<Coordenada> trazado = List.of(
                new Coordenada(0, 0),
                new Coordenada(100, 0)
        );
        List<Coordenada> unaParada = List.of(new Coordenada(50, 0));

        assertSame(trazado, GeometriaWkt.orientarSegunParadas(trazado, unaParada));
        assertSame(trazado, GeometriaWkt.orientarSegunParadas(trazado, List.of()));
        assertNull(GeometriaWkt.orientarSegunParadas(null, unaParada));
    }
}
