package com.example.trayecticoservidor.util;

import com.example.trayecticoservidor.dto.LugarGeocodificadoDTO;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Lugares conocidos de la GAM que se resuelven sin consultar a Photon.
 *
 * <p>Las coordenadas son las de una parada real de las 8 rutas importadas (tabla paradas),
 * así que un viaje entre dos de estos lugares queda dentro de la caminata máxima del cálculo.
 * Es la misma lista que {@code src/app/data/lugares-frecuentes.ts} del Consumidor, sin
 * Universidad CENFOTEC, que no tiene una parada propia y se sigue buscando en Photon.</p>
 */
public final class LugaresFrecuentes {

    /** Palabras que se ignoran en lo que escribió la persona o devolvió la IA. */
    private static final Set<String> PALABRAS_IGNORADAS = Set.of("el", "la", "los", "las", "de", "del", "al", "en");

    /**
     * Un lugar frecuente con otros nombres con los que se puede buscar.
     *
     * @param lugar nombre, detalle y coordenadas del lugar
     * @param alias otras formas de escribirlo, en minúscula y sin tildes
     */
    private record LugarFrecuente(LugarGeocodificadoDTO lugar, List<String> alias) { }

    private static final List<LugarFrecuente> LUGARES = List.of(
            // Hospitales
            lugar("Hospital México", "La Uruca, San José", 9.95398, -84.114574),
            lugar("Hospital San Juan de Dios", "Paseo Colón, San José", 9.93223, -84.085341),
            lugar("Hospital Calderón Guardia", "Carmen, San José", 9.935892, -84.069889,
                    "rafael angel calderon guardia"),
            lugar("Hospital Nacional de Niños", "Paseo Colón, San José", 9.932542, -84.088171),
            lugar("Hospital CIMA", "Escazú, San José", 9.940505, -84.143993),
            lugar("Clínica Bíblica", "San José centro", 9.92627, -84.079421),
            // Parques
            lugar("Parque Metropolitano La Sabana", "La Sabana, San José", 9.932981, -84.100864, "sabana"),
            lugar("Parque Central de San José", "San José centro", 9.93328, -84.080706),
            lugar("Parque España", "San José centro", 9.935449, -84.073601),
            lugar("Parque Nacional", "San José centro", 9.935173, -84.070328),
            lugar("Parque Central de Escazú", "Escazú, San José", 9.92005, -84.140793, "escazu centro"),
            lugar("Parque de Hatillo Centro", "Hatillo, San José", 9.915996, -84.097302),
            lugar("Parque Kennedy", "San Pedro, Montes de Oca", 9.932729, -84.052558),
            lugar("Parque de Ciudad Colón", "Ciudad Colón, Mora", 9.914419, -84.241766),
            lugar("Parque de Diversiones", "La Uruca, San José", 9.96109, -84.128382),
            // Centros comerciales y mercados
            lugar("Mercado Central de San José", "San José centro", 9.934741, -84.082011),
            lugar("Multiplaza Escazú", "Escazú, San José", 9.944061, -84.148802),
            lugar("Mall Paseo de las Flores", "Heredia", 9.985844, -84.110044),
            lugar("Centro Comercial Plaza América", "Hatillo, San José", 9.912511, -84.098396),
            // Universidades y estadios
            lugar("Universidad de Costa Rica", "San Pedro, Montes de Oca", 9.935251, -84.051108, "ucr"),
            lugar("Universidad La Salle", "La Sabana, San José", 9.931303, -84.108802),
            lugar("Estadio de Heredia", "Heredia", 9.999421, -84.123621, "eladio rosabal cordero"),
            // Terminales
            lugar("Terminal La Merced", "San José centro", 9.933742, -84.084385),
            lugar("Terminal 7-10", "San José centro", 9.938105, -84.081768, "siete diez"),
            lugar("Terminal de buses a Puntarenas", "San José centro", 9.928961, -84.086121),
            lugar("La Carpio", "La Uruca, San José", 9.963553, -84.153669)
    );

    private LugaresFrecuentes() { }

    /**
     * Busca los lugares frecuentes que coinciden con un nombre.
     * Coincide cuando cada palabra escrita es el inicio de una palabra del nombre o de un alias,
     * sin importar tildes, mayúsculas ni artículos: "el hospital san juan" encuentra
     * "Hospital San Juan de Dios" y "la sabana" encuentra "Parque Metropolitano La Sabana".
     *
     * @param texto nombre del lugar, como lo escribió la persona o lo extrajo la IA
     * @return los lugares que coinciden, o una lista vacía si no hay ninguno
     */
    public static List<LugarGeocodificadoDTO> buscar(String texto) {
        List<String> escritas = palabras(texto).stream()
                .filter(palabra -> !PALABRAS_IGNORADAS.contains(palabra))
                .toList();
        if (escritas.isEmpty()) {
            return List.of();
        }
        return LUGARES.stream()
                .filter(frecuente -> coincide(escritas, frecuente))
                .map(LugarFrecuente::lugar)
                .toList();
    }

    /**
     * Indica si todas las palabras escritas empiezan alguna palabra del nombre o de un alias.
     *
     * @param escritas palabras escritas, ya normalizadas
     * @param frecuente lugar con el que se compara
     * @return true si el lugar coincide
     */
    private static boolean coincide(List<String> escritas, LugarFrecuente frecuente) {
        List<String> nombres = new ArrayList<>();
        nombres.add(frecuente.lugar().nombre());
        nombres.addAll(frecuente.alias());
        return nombres.stream()
                .map(LugaresFrecuentes::palabras)
                .anyMatch(palabrasNombre -> escritas.stream()
                        .allMatch(escrita -> palabrasNombre.stream().anyMatch(palabra -> palabra.startsWith(escrita))));
    }

    /**
     * Pasa el texto a minúscula, le quita las tildes y lo separa en palabras (por espacios o guiones).
     *
     * @param texto texto a separar; puede ser null
     * @return las palabras del texto
     */
    private static List<String> palabras(String texto) {
        if (texto == null) {
            return List.of();
        }
        String sinTildes = Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        return Arrays.stream(sinTildes.split("[\\s-]+"))
                .filter(palabra -> !palabra.isBlank())
                .toList();
    }

    /**
     * Crea un lugar frecuente.
     *
     * @param nombre nombre para mostrar
     * @param detalle zona del lugar
     * @param lat latitud (WGS84)
     * @param lon longitud (WGS84)
     * @param alias otras formas de escribirlo, en minúscula y sin tildes
     * @return el lugar frecuente
     */
    private static LugarFrecuente lugar(String nombre, String detalle, double lat, double lon, String... alias) {
        return new LugarFrecuente(new LugarGeocodificadoDTO(nombre, detalle, lat, lon), List.of(alias));
    }
}
