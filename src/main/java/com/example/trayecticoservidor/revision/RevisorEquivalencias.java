package com.example.trayecticoservidor.revision;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class RevisorEquivalencias {

    public static final String CSV_ORIGINAL_DEFAULT = "data/equivalencias-ramales.csv";
    public static final String JSON_ARESEP_DEFAULT = "data/aresep-tarifas.json";
    public static final String CSV_SALIDA_DEFAULT = "data/equivalencias-confirmadas.csv";

    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String[] ENCABEZADO_SALIDA = {
            "codigo_ruta_ctp", "id_ramal_ctp", "codigo_ramal_ctp", "descripcion_ctp",
            "codigo_ruta_aresep", "codigo_ramal_aresep", "nombre_ramal_aresep",
            "tipo_coincidencia", "puntaje",
            "estado_revision", "ruta_compatible", "similitud_extremos", "similitud_nombre",
            "observaciones", "nombre_ruta_aresep_json", "operadores_aresep",
            "resolucion_aresep", "fecha_vigencia_aresep", "total_fraccionamientos_json",
            "fecha_revision"
    };

    private static final Set<String> STOPWORDS = new HashSet<>(Arrays.asList(
            "EL", "LA", "LOS", "LAS", "DE", "DEL", "A", "Y", "AL"
    ));

    private static final Pattern PATRON_DIACRITICOS = Pattern.compile("\\p{M}+");
    private static final Pattern PATRON_NO_ALFANUM = Pattern.compile("[^A-Z0-9]+");
    private static final Pattern PATRON_ESPACIOS = Pattern.compile("\\s+");
    private static final Pattern PATRON_GUION = Pattern.compile("\\s*-\\s*");
    private static final Pattern PATRON_DIGITOS = Pattern.compile("\\d+");
    private static final Pattern PATRON_CALIFICADOR_EXTREMO = Pattern.compile(
            "\\b(POR|CON|SIN|ENTRA|INGRESANDO|HASTA|VIA|VÍA)\\b.*$"
    );

    public static void ejecutarBatch(Path csvOriginal, Path jsonAresep, Path csvSalida) throws IOException {
        validarRutas(csvOriginal, jsonAresep, csvSalida);

        Path salidaNormalizada = csvSalida.toAbsolutePath().normalize();
        boolean existiaPreviamente = Files.exists(salidaNormalizada);
        Map<String, String> estadosPrevios = existiaPreviamente
                ? cargarEstadosPrevios(salidaNormalizada)
                : Collections.emptyMap();

        log("Inicio de evaluación integral de equivalencias CTP <-> ARESEP");
        log("CSV original : " + csvOriginal.toAbsolutePath().normalize());
        log("JSON ARESEP  : " + jsonAresep.toAbsolutePath().normalize());
        log("CSV salida   : " + salidaNormalizada
                + (existiaPreviamente ? " (actualizando archivo existente)" : " (nuevo archivo)"));

        // 1. Cargar todo el CSV y todo el JSON
        List<RegistroEquivalencia> todosCsv = cargarCsvCompleto(csvOriginal);
        DatosAresep datosAresep = cargarDatosAresep(jsonAresep);

        Map<String, List<RegistroEquivalencia>> ctpPorRamalAresep = indexarCtpPorRamalAresep(todosCsv);
        Map<String, Set<String>> ramalesOcupadosPorRuta = indexarRamalesOcupadosAltaConfianza(todosCsv);

        List<ResultadoFila> resultados = new ArrayList<>(todosCsv.size());
        int confirmados = 0;
        int descartados = 0;
        int actualizados = 0;

        // 2. Recorrer todas las filas del CSV y comparar contra ARESEP
        for (int i = 0; i < todosCsv.size(); i++) {
            RegistroEquivalencia reg = todosCsv.get(i);
            EvaluacionFila eval = evaluarFilaCompleta(
                    reg, datosAresep, ctpPorRamalAresep, ramalesOcupadosPorRuta);

            resultados.add(new ResultadoFila(reg, eval));

            if ("CONFIRMADO".equals(eval.estado)) {
                confirmados++;
            } else {
                descartados++;
            }

            String estadoAnterior = estadosPrevios.get(reg.idRamalCtp);
            if (estadoAnterior != null && !estadoAnterior.equals(eval.estado)) {
                actualizados++;
            }
        }

        // 3. Sobrescribir / actualizar el único archivo data/equivalencias-confirmadas.csv
        guardarResultadosSobrescribiendo(salidaNormalizada, resultados);

        imprimirResumenFinal(
                todosCsv.size(),
                datosAresep.totalRegistrosJson,
                confirmados,
                descartados,
                existiaPreviamente,
                actualizados,
                salidaNormalizada
        );
    }

    private static EvaluacionFila evaluarFilaCompleta(
            RegistroEquivalencia reg,
            DatosAresep datosAresep,
            Map<String, List<RegistroEquivalencia>> ctpPorRamalAresep,
            Map<String, Set<String>> ramalesOcupadosPorRuta) {

        String fecha = LocalDateTime.now().format(FORMATO_FECHA);

        // Caso 1: Sin código de ramal o ruta ARESEP asignado en CSV
        if (reg.codigoRamalAresep.isEmpty() || reg.codigoRutaAresep.isEmpty()) {
            return new EvaluacionFila(
                    "DESCARTADO", "NO", "0.00", "0.00",
                    "Sin ruta o ramal ARESEP asignado en CSV (" + reg.tipoCoincidencia + ")",
                    "", "", "", "", "0", fecha
            );
        }

        // Caso 2: Buscar el ramal en todo el JSON de ARESEP
        List<TarifaAresep> tarifas = datosAresep.porCodigoRamal.get(reg.codigoRamalAresep);
        if (tarifas == null || tarifas.isEmpty()) {
            return new EvaluacionFila(
                    "DESCARTADO", "NO", "0.00", "0.00",
                    "codigo_ramal_aresep '" + reg.codigoRamalAresep + "' no encontrado en aresep-tarifas.json",
                    "", "", "", "", "0", fecha
            );
        }

        TarifaAresep ref = tarifas.get(0);
        String totalFracc = String.valueOf(tarifas.size());
        String nombreRutaJson = ref.nombreRuta;
        String operadores = ref.operadores;
        String resolucion = ref.resolucion;
        String vigencia = formatearFecha(ref.fechaVigencia);
        String nombreJson = ref.nombreRamal;

        // Factor A: Comparación de código de ruta (CTP vs CSV ARESEP vs JSON ARESEP)
        boolean rutaCsvVsJsonOk = rutasCompatibles(reg.codigoRutaAresep, ref.codigoRuta);
        boolean rutaCtpVsAresepOk = rutasCompatibles(reg.codigoRutaCtp, ref.codigoRuta);
        boolean rutaCompatible = rutaCsvVsJsonOk && rutaCtpVsAresepOk;
        String rutaCompatibleTxt = rutaCompatible ? "SI" : "NO";

        if (!rutaCompatible) {
            return new EvaluacionFila(
                    "DESCARTADO", "NO", "0.00", "0.00",
                    String.format(Locale.ROOT,
                            "Código de ruta incompatible: CTP=%s, CSV_ARESEP=%s, JSON_ARESEP=%s",
                            reg.codigoRutaCtp, reg.codigoRutaAresep, ref.codigoRuta),
                    nombreRutaJson, operadores, resolucion, vigencia, totalFracc, fecha
            );
        }

        if (nombreJson.toUpperCase(Locale.ROOT).contains("RAMAL TEMPORAL")) {
            return new EvaluacionFila(
                    "DESCARTADO", rutaCompatibleTxt, "0.00", "0.00",
                    "Ramal ARESEP marcado como temporal sin operación: '" + nombreJson + "'",
                    nombreRutaJson, operadores, resolucion, vigencia, totalFracc, fecha
            );
        }

        // Factor B: Comparación de extremos del recorrido (origen y destino, directo o invertido)
        double simExtremos = calcularSimilitudExtremos(reg.descripcionCtp, nombreJson);

        // Factor C: Comparación de nombre completo normalizado
        double simNombre = calcularSimilitudNombre(reg.descripcionCtp, nombreJson);

        String simExtTxt = String.format(Locale.ROOT, "%.2f", simExtremos);
        String simNomTxt = String.format(Locale.ROOT, "%.2f", simNombre);

        // Evaluar si existe otro ramal en la misma ruta ARESEP del JSON que coincida mejor
        Map<String, String> candidatosRuta = datosAresep.ramalesPorRuta
                .getOrDefault(ref.codigoRuta, Collections.emptyMap());

        double scoreActual = 0.45 * simExtremos + 0.55 * simNombre;
        String mejorAltCodigo = null;
        String mejorAltNombre = null;
        double mejorAltScore = -1.0;

        for (Map.Entry<String, String> entry : candidatosRuta.entrySet()) {
            String cod = entry.getKey();
            String nom = entry.getValue();
            if (cod.equals(reg.codigoRamalAresep) || nom.toUpperCase(Locale.ROOT).contains("RAMAL TEMPORAL")) {
                continue;
            }
            double altExt = calcularSimilitudExtremos(reg.descripcionCtp, nom);
            double altNom = calcularSimilitudNombre(reg.descripcionCtp, nom);
            double altScore = 0.45 * altExt + 0.55 * altNom;
            if (altScore > mejorAltScore) {
                mejorAltScore = altScore;
                mejorAltCodigo = cod;
                mejorAltNombre = nom;
            }
        }

        // Detectar variantes libres que compiten en ambigüedad
        Set<String> ocupadosEnRuta = ramalesOcupadosPorRuta.getOrDefault(reg.codigoRutaAresep, Collections.emptySet());
        List<String> variantesLibres = new ArrayList<>();
        for (Map.Entry<String, String> entry : candidatosRuta.entrySet()) {
            String cod = entry.getKey();
            String nom = entry.getValue();
            if (cod.equals(reg.codigoRamalAresep) || ocupadosEnRuta.contains(cod)) {
                continue;
            }
            if (nom.toUpperCase(Locale.ROOT).contains("RAMAL TEMPORAL")) {
                continue;
            }
            double altExt = calcularSimilitudExtremos(reg.descripcionCtp, nom);
            double altNom = calcularSimilitudNombre(reg.descripcionCtp, nom);
            double altScore = 0.45 * altExt + 0.55 * altNom;
            if (Math.abs(altScore - scoreActual) <= 0.04 && altScore >= 0.65) {
                variantesLibres.add(cod + " (" + nom + ")");
            }
        }

        // Verificar si otro ramal CTP comparte el mismo ramal ARESEP
        List<String> otrosCtp = new ArrayList<>();
        for (RegistroEquivalencia otro : ctpPorRamalAresep.getOrDefault(reg.codigoRamalAresep, Collections.emptyList())) {
            if (!otro.idRamalCtp.equals(reg.idRamalCtp)) {
                otrosCtp.add(otro.codigoRamalCtp);
            }
        }

        // Decisión final combinando código de ruta, extremos y nombre
        boolean igualdadCanonicaDirecta = sonNombresCanonicosEquivalentes(reg.descripcionCtp, nombreJson);
        String estado;
        String observaciones;

        if (!igualdadCanonicaDirecta
                && mejorAltCodigo != null
                && mejorAltScore >= 0.68
                && mejorAltScore > scoreActual + 0.05) {
            estado = "DESCARTADO";
            observaciones = String.format(Locale.ROOT,
                    "Mejor coincidencia en ruta %s: %s (%s, score=%.2f vs asignado %.2f)",
                    ref.codigoRuta, mejorAltCodigo, mejorAltNombre, mejorAltScore, scoreActual);
        } else if (!igualdadCanonicaDirecta && simExtremos < 0.65) {
            estado = "DESCARTADO";
            observaciones = String.format(Locale.ROOT,
                    "Extremos del recorrido no coinciden (ext=%.2f, nom=%.2f) entre '%s' y '%s'",
                    simExtremos, simNombre, reg.descripcionCtp, nombreJson);
        } else if (!igualdadCanonicaDirecta && simNombre < 0.62) {
            estado = "DESCARTADO";
            observaciones = String.format(Locale.ROOT,
                    "Nombre de ramal insuficiente (nom=%.2f, ext=%.2f) entre '%s' y '%s'",
                    simNombre, simExtremos, reg.descripcionCtp, nombreJson);
        } else if (!igualdadCanonicaDirecta && !variantesLibres.isEmpty() && scoreActual < 0.90) {
            estado = "DESCARTADO";
            observaciones = String.format(Locale.ROOT,
                    "Ambigüedad en ruta %s con ramal libre %s (ext=%.2f, nom=%.2f)",
                    ref.codigoRuta, String.join("; ", variantesLibres), simExtremos, simNombre);
        } else {
            estado = "CONFIRMADO";
            String notaCompartido = otrosCtp.isEmpty()
                    ? ""
                    : "; compartido en CSV con " + String.join(", ", otrosCtp);
            observaciones = String.format(Locale.ROOT,
                    "Mismo ramal verificado [ruta=%s, ext=%.2f, nom=%.2f, %d fracc. JSON]%s",
                    ref.codigoRuta, simExtremos, simNombre, tarifas.size(), notaCompartido);
        }

        return new EvaluacionFila(
                estado, rutaCompatibleTxt, simExtTxt, simNomTxt, observaciones,
                nombreRutaJson, operadores, resolucion, vigencia, totalFracc, fecha
        );
    }

    // ==================== COMPARACIÓN DE RUTA, EXTREMOS Y NOMBRE ====================

    private static boolean rutasCompatibles(String rutaA, String rutaB) {
        Set<String> ta = extraerTokensRuta(rutaA);
        Set<String> tb = extraerTokensRuta(rutaB);
        if (ta.isEmpty() || tb.isEmpty()) {
            return false;
        }
        for (String tok : ta) {
            if (tb.contains(tok)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> extraerTokensRuta(String ruta) {
        if (ruta == null) {
            return Collections.emptySet();
        }
        String r = quitarAcentos(ruta.toUpperCase(Locale.ROOT)).trim();
        Set<String> tokens = new HashSet<>();
        Matcher m = PATRON_DIGITOS.matcher(r);
        while (m.find()) {
            String num = m.group().replaceFirst("^0+(?!$)", "");
            tokens.add(num);
        }
        if (tokens.isEmpty()) {
            String limpio = PATRON_NO_ALFANUM.matcher(r).replaceAll("");
            if (!limpio.isEmpty()) {
                tokens.add(limpio);
            }
        }
        return tokens;
    }

    private static boolean sonNombresCanonicosEquivalentes(String ctpRaw, String aresepRaw) {
        String c1 = normalizarBasico(ctpRaw);
        String a1 = normalizarBasico(aresepRaw);
        String cc = cadenaCanonica(c1);
        String ac = cadenaCanonica(a1);
        if (!cc.isEmpty() && cc.equals(ac)) {
            return true;
        }
        List<String> cSegs = segmentosCanonicos(c1);
        List<String> aSegs = segmentosCanonicos(a1);
        return cSegs.size() >= 2 && esInverso(cSegs, aSegs);
    }

    private static double calcularSimilitudExtremos(String ctpRaw, String aresepRaw) {
        if (sonNombresCanonicosEquivalentes(ctpRaw, aresepRaw)) {
            return 1.00;
        }

        String cNorm = quitarNotasRecorrido(normalizarBasico(ctpRaw));
        String aNorm = quitarNotasRecorrido(normalizarBasico(aresepRaw));

        List<List<String>> extCtp = extraerExtremos(cNorm);
        List<List<String>> extAre = extraerExtremos(aNorm);

        List<String> origCtp = extCtp.get(0);
        List<String> destCtp = extCtp.get(1);
        List<String> origAre = extAre.get(0);
        List<String> destAre = extAre.get(1);

        if (origCtp.isEmpty() || origAre.isEmpty()) {
            return 0.0;
        }

        // Caso especial: líneas circulares cortas tipo "L1" vs "L1, ANILLO..."
        if (origCtp.size() == 1 && origCtp.get(0).matches("L\\d+")
                && !origAre.isEmpty() && origAre.get(0).equals(origCtp.get(0))) {
            return 1.00;
        }

        // Si uno de los textos no tiene guion separador, evaluar cobertura de ambos extremos en el texto completo
        if (extCtp.get(2).isEmpty() || extAre.get(2).isEmpty()) {
            List<String> allC = tokensCanonicos(cNorm);
            List<String> allA = tokensCanonicos(aNorm);
            double cov1 = calcularCoberturaTokens(origCtp, allA);
            double cov2 = calcularCoberturaTokens(destCtp, allA);
            double rev1 = calcularCoberturaTokens(origAre, allC);
            double rev2 = calcularCoberturaTokens(destAre, allC);
            return Math.max(0.5 * (cov1 + cov2), 0.5 * (rev1 + rev2));
        }

        // Dirección directa: origen->origen y destino->destino
        double dirOrig = Math.max(
                similitudTokensDifusa(origCtp, origAre),
                0.90 * calcularCoberturaTokens(origCtp, origAre));
        double dirDest = Math.max(
                similitudTokensDifusa(destCtp, destAre),
                0.90 * calcularCoberturaTokens(destCtp, destAre));
        double directa = 0.5 * (dirOrig + dirDest);

        // Dirección inversa (recorridos bidireccionales / Y VICEVERSA): origen->destino y destino->origen
        double invOrig = Math.max(
                similitudTokensDifusa(origCtp, destAre),
                0.90 * calcularCoberturaTokens(origCtp, destAre));
        double invDest = Math.max(
                similitudTokensDifusa(destCtp, origAre),
                0.90 * calcularCoberturaTokens(destCtp, origAre));
        double inversa = 0.5 * (invOrig + invDest);

        double mejor = Math.max(directa, inversa);

        // Si uno de los extremos falla por completo (< 0.45), penalizar para evitar falsos positivos
        double minParDirecto = Math.min(dirOrig, dirDest);
        double minParInverso = Math.min(invOrig, invDest);
        double mejorMinPar = Math.max(minParDirecto, minParInverso);
        if (mejorMinPar < 0.45) {
            mejor = Math.min(mejor, 0.55);
        }

        return Math.round(mejor * 10000.0) / 10000.0;
    }

    private static List<List<String>> extraerExtremos(String textoNormalizado) {
        String[] partes = PATRON_GUION.split(textoNormalizado);
        List<String> tramos = new ArrayList<>();
        for (String p : partes) {
            String limpio = PATRON_CALIFICADOR_EXTREMO.matcher(p.trim()).replaceAll("").trim();
            if (!limpio.isEmpty()) {
                tramos.add(limpio);
            } else if (!p.trim().isEmpty()) {
                tramos.add(p.trim());
            }
        }
        if (tramos.isEmpty()) {
            return Arrays.asList(Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        }
        List<String> origen = tokensCanonicos(tramos.get(0));
        List<String> destino = tokensCanonicos(tramos.get(tramos.size() - 1));
        List<String> tuvoSeparador = tramos.size() >= 2 ? Collections.singletonList("SI") : Collections.emptyList();
        return Arrays.asList(origen, destino, tuvoSeparador);
    }

    private static double calcularSimilitudNombre(String ctpRaw, String aresepRaw) {
        if (aresepRaw.toUpperCase(Locale.ROOT).contains("RAMAL TEMPORAL")) {
            return 0.0;
        }
        if (sonNombresCanonicosEquivalentes(ctpRaw, aresepRaw)) {
            return 1.00;
        }

        String c1 = normalizarBasico(ctpRaw);
        String a1 = normalizarBasico(aresepRaw);

        String cc = cadenaCanonica(c1);
        String ac = cadenaCanonica(a1);

        List<String> cSegs = segmentosCanonicos(c1);
        double csim = similitudCaracteres(cc, ac);
        double revCsim = cSegs.size() >= 2 ? similitudCaracteres(unirInverso(cSegs), ac) : 0.0;
        double bestCsim = Math.max(csim, revCsim);

        List<String> tCtp = tokensCanonicos(quitarNotasRecorrido(c1));
        List<String> tAre = tokensCanonicos(quitarNotasRecorrido(a1));
        double tsim = similitudTokensDifusa(tCtp, tAre);

        double ctpEnAre = calcularCoberturaTokens(tCtp, tAre);
        double areEnCtp = calcularCoberturaTokens(tAre, tCtp);

        double penalizacion = 0.0;
        if ((a1.contains("DIRECTO") || a1.contains("EXPRESO"))
                && !(c1.contains("DIRECTO") || c1.contains("EXPRESO"))) {
            penalizacion += 0.12;
        }
        if ((c1.contains("RUTA 27") && !a1.contains("RUTA 27"))
                || (a1.contains("RUTA 27") && !c1.contains("RUTA 27"))) {
            penalizacion += 0.12;
        }
        if (tieneConflictoDireccional(c1, a1)) {
            penalizacion += 0.25;
        }

        double combinado = 0.35 * bestCsim + 0.35 * tsim + 0.20 * ctpEnAre + 0.10 * areEnCtp - penalizacion;
        return Math.max(0.0, Math.round(combinado * 10000.0) / 10000.0);
    }

    // ==================== NORMALIZACIÓN DE TEXTO ====================

    private static String normalizarBasico(String texto) {
        String s = quitarAcentos(texto.toUpperCase(Locale.ROOT));
        s = s.replace('–', '-').replace('—', '-');
        s = s.replaceAll("\\bY\\s+VICEVERSA\\b", " ");
        s = s.replaceAll("\\bY\\s+VIC\\.?\\b", " ");
        s = s.replaceAll("\\bVICEVERSA\\b", " ");
        s = s.replaceAll("\\bB[°º\\.]\\s*", "BARRIO ");
        s = s.replaceAll("\\bURB\\.?\\s+", "URBANIZACION ");
        s = s.replaceAll("\\bSTO\\.?\\s+", "SANTO ");
        s = s.replaceAll("\\bSTA\\.?\\s+", "SANTA ");
        s = s.replaceAll("\\bX\\b", "POR");
        s = s.replaceAll("\\bN[°º]\\.?\\s*", "");
        s = s.replaceAll("\\bA\\s+Y\\s+A\\b", "AYA");
        s = s.replaceAll("\\bMEGA\\s+SUPER\\b", "MEGASUPER");
        s = s.replaceAll("\\bINTER\\s+BARRIOS\\b", "INTERBARRIOS");
        s = s.replaceAll("\\bVARA\\s+BLANCA\\b", "VARABLANCA");
        s = s.replaceAll("\\bARCO\\s+IRIS\\b", "ARCOIRIS");
        s = s.replaceAll("\\bRUTA\\s+ANILLO\\b", "ANILLO");
        s = s.replaceAll("\\bDE\\s+EL\\s+GENERAL\\b", "DEL GENERAL");
        s = s.replaceAll("\\bSAN\\s+ISIDRO\\s+DEL\\s+GENERAL\\b", "SAN ISIDRO");
        s = s.replaceAll("\\bPERIFERICA\\s+DOS\\b", "PERIFERICA 2");
        s = s.replaceAll("\\bPERIFERICA\\s+TRES\\b", "PERIFERICA 3");
        s = s.replaceAll("\\bII\\b", "2");
        s = s.replaceAll("\\bIII\\b", "3");
        s = s.replaceAll("\\bLA\\s+U\\b", "UCR");
        return PATRON_ESPACIOS.matcher(s).replaceAll(" ").trim();
    }

    private static String quitarNotasRecorrido(String s) {
        String sin = s.replaceAll("\\([^)]*\\)", " ");
        sin = sin.replaceAll(",\\s*ANILLO.*$", " ");
        return PATRON_ESPACIOS.matcher(sin).replaceAll(" ").trim();
    }

    private static String cadenaCanonica(String sNormalizado) {
        List<String> toks = tokensCanonicos(quitarNotasRecorrido(sNormalizado));
        return String.join(" ", toks);
    }

    private static List<String> tokensCanonicos(String s) {
        String limpio = PATRON_NO_ALFANUM.matcher(s).replaceAll(" ").trim();
        if (limpio.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> res = new ArrayList<>();
        for (String tok : limpio.split(" ")) {
            if (!tok.isEmpty() && !STOPWORDS.contains(tok)) {
                res.add(tok);
            }
        }
        return res;
    }

    private static List<String> segmentosCanonicos(String normalizado) {
        String sinNotas = quitarNotasRecorrido(normalizado);
        String[] partes = PATRON_GUION.split(sinNotas);
        List<String> res = new ArrayList<>();
        for (String p : partes) {
            String can = cadenaCanonica(p);
            if (!can.isEmpty()) {
                res.add(can);
            }
        }
        return res;
    }

    private static boolean esInverso(List<String> a, List<String> b) {
        if (a.size() != b.size()) {
            return false;
        }
        int n = a.size();
        for (int i = 0; i < n; i++) {
            if (!a.get(i).equals(b.get(n - 1 - i))) {
                return false;
            }
        }
        return true;
    }

    private static String unirInverso(List<String> lista) {
        StringBuilder sb = new StringBuilder();
        for (int i = lista.size() - 1; i >= 0; i--) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(lista.get(i));
        }
        return sb.toString();
    }

    private static boolean tieneConflictoDireccional(String c1, String a1) {
        String[][] pares = {
                {"ARRIBA", "ABAJO"},
                {"NORTE", "SUR"},
                {"DENTRO", "FUERA"},
                {"VIEJA", "NUEVA"}
        };
        Set<String> tc = new HashSet<>(tokensCanonicos(c1));
        Set<String> ta = new HashSet<>(tokensCanonicos(a1));
        for (String[] par : pares) {
            String w1 = par[0];
            String w2 = par[1];
            if ((tc.contains(w1) && ta.contains(w2) && !ta.contains(w1))
                    || (tc.contains(w2) && ta.contains(w1) && !ta.contains(w2))) {
                return true;
            }
        }
        return false;
    }

    private static double calcularCoberturaTokens(List<String> origen, List<String> destino) {
        if (origen.isEmpty()) {
            return 1.0;
        }
        if (destino.isEmpty()) {
            return 0.0;
        }
        int cubiertos = 0;
        for (String t : origen) {
            double mejor = 0.0;
            for (String u : destino) {
                double s = similitudCaracteres(t, u);
                if (s > mejor) {
                    mejor = s;
                }
            }
            if (mejor >= 0.75) {
                cubiertos++;
            }
        }
        return (double) cubiertos / origen.size();
    }

    private static double similitudTokensDifusa(List<String> a, List<String> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        return 0.5 * (similitudDireccional(a, b) + similitudDireccional(b, a));
    }

    private static double similitudDireccional(List<String> src, List<String> dst) {
        double suma = 0.0;
        for (String ta : src) {
            double mejor = 0.0;
            for (String tb : dst) {
                double s = similitudCaracteres(ta, tb);
                if (s > mejor) {
                    mejor = s;
                }
            }
            if (mejor >= 0.72) {
                suma += mejor;
            }
        }
        return suma / src.size();
    }

    private static double similitudCaracteres(String a, String b) {
        if (a.isEmpty() && b.isEmpty()) {
            return 1.0;
        }
        int max = Math.max(a.length(), b.length());
        return 1.0 - ((double) damerauLevenshtein(a, b) / max);
    }

    private static int damerauLevenshtein(String a, String b) {
        int la = a.length();
        int lb = b.length();
        if (a.equals(b)) {
            return 0;
        }
        if (la == 0) {
            return lb;
        }
        if (lb == 0) {
            return la;
        }
        int[][] d = new int[la + 1][lb + 1];
        for (int i = 0; i <= la; i++) {
            d[i][0] = i;
        }
        for (int j = 0; j <= lb; j++) {
            d[0][j] = j;
        }
        for (int i = 1; i <= la; i++) {
            for (int j = 1; j <= lb; j++) {
                int costo = (a.charAt(i - 1) == b.charAt(j - 1)) ? 0 : 1;
                int min = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + costo);
                if (i > 1 && j > 1
                        && a.charAt(i - 1) == b.charAt(j - 2)
                        && a.charAt(i - 2) == b.charAt(j - 1)) {
                    min = Math.min(min, d[i - 2][j - 2] + 1);
                }
                d[i][j] = min;
            }
        }
        return d[la][lb];
    }

    private static String quitarAcentos(String s) {
        String nfd = Normalizer.normalize(s, Normalizer.Form.NFD);
        return PATRON_DIACRITICOS.matcher(nfd).replaceAll("");
    }

    // ==================== CARGA, INDEXACIÓN Y SOBRESCRITURA ====================

    private static void validarRutas(Path csvOriginal, Path jsonAresep, Path csvSalida) throws IOException {
        if (!Files.exists(csvOriginal)) {
            throw new IOException("No existe el CSV original: " + csvOriginal.toAbsolutePath());
        }
        if (!Files.exists(jsonAresep)) {
            throw new IOException("No existe el JSON ARESEP: " + jsonAresep.toAbsolutePath());
        }
        if (csvOriginal.toAbsolutePath().normalize().equals(csvSalida.toAbsolutePath().normalize())) {
            throw new IOException("El CSV de salida no puede apuntar al CSV original.");
        }
    }

    private static List<RegistroEquivalencia> cargarCsvCompleto(Path csvPath) throws IOException {
        List<List<String>> filas = CsvUtil.leerArchivo(csvPath);
        if (filas.isEmpty()) {
            throw new IOException("El archivo CSV está vacío: " + csvPath);
        }
        Map<String, Integer> idx = mapearEncabezado(filas.get(0));
        String[] requeridas = {
                "codigo_ruta_ctp", "id_ramal_ctp", "codigo_ramal_ctp", "descripcion_ctp",
                "codigo_ruta_aresep", "codigo_ramal_aresep", "nombre_ramal_aresep",
                "tipo_coincidencia", "puntaje"
        };
        for (String col : requeridas) {
            if (!idx.containsKey(col)) {
                throw new IOException("Columna requerida faltante en CSV: " + col);
            }
        }

        List<RegistroEquivalencia> lista = new ArrayList<>();
        for (int i = 1; i < filas.size(); i++) {
            List<String> f = filas.get(i);
            lista.add(new RegistroEquivalencia(
                    valor(f, idx.get("codigo_ruta_ctp")),
                    valor(f, idx.get("id_ramal_ctp")),
                    valor(f, idx.get("codigo_ramal_ctp")),
                    valor(f, idx.get("descripcion_ctp")),
                    valor(f, idx.get("codigo_ruta_aresep")),
                    valor(f, idx.get("codigo_ramal_aresep")),
                    valor(f, idx.get("nombre_ramal_aresep")),
                    valor(f, idx.get("tipo_coincidencia")),
                    valor(f, idx.get("puntaje"))
            ));
        }
        return lista;
    }

    private static Map<String, String> cargarEstadosPrevios(Path csvSalida) {
        Map<String, String> mapa = new HashMap<>();
        try {
            List<List<String>> filas = CsvUtil.leerArchivo(csvSalida);
            if (filas.size() <= 1) {
                return mapa;
            }
            Map<String, Integer> idx = mapearEncabezado(filas.get(0));
            Integer idxId = idx.get("id_ramal_ctp");
            Integer idxEstado = idx.get("estado_revision");
            if (idxId == null || idxEstado == null) {
                return mapa;
            }
            for (int i = 1; i < filas.size(); i++) {
                List<String> f = filas.get(i);
                String id = valor(f, idxId);
                String est = valor(f, idxEstado);
                if (!id.isEmpty() && !est.isEmpty()) {
                    mapa.put(id, est);
                }
            }
        } catch (IOException ignored) {
            // Si el archivo previo estaba dañado o ilegible, se regenerará limpio
        }
        return mapa;
    }

    private static Map<String, List<RegistroEquivalencia>> indexarCtpPorRamalAresep(List<RegistroEquivalencia> todos) {
        Map<String, List<RegistroEquivalencia>> mapa = new HashMap<>();
        for (RegistroEquivalencia r : todos) {
            if (!r.codigoRamalAresep.isEmpty()) {
                mapa.computeIfAbsent(r.codigoRamalAresep, k -> new ArrayList<>()).add(r);
            }
        }
        return mapa;
    }

    private static Map<String, Set<String>> indexarRamalesOcupadosAltaConfianza(List<RegistroEquivalencia> todos) {
        Map<String, Set<String>> mapa = new HashMap<>();
        for (RegistroEquivalencia r : todos) {
            boolean altaConfianza = "NOMBRE_EXACTO".equals(r.tipoCoincidencia)
                    || ("NOMBRE_PARECIDO".equals(r.tipoCoincidencia) && parseDoubleSeguro(r.puntaje) >= 0.95);
            if (altaConfianza && !r.codigoRutaAresep.isEmpty() && !r.codigoRamalAresep.isEmpty()) {
                mapa.computeIfAbsent(r.codigoRutaAresep, k -> new HashSet<>()).add(r.codigoRamalAresep);
            }
        }
        return mapa;
    }

    private static void guardarResultadosSobrescribiendo(
            Path rutaSalidaAbsoluta,
            List<ResultadoFila> resultados) throws IOException {

        if (rutaSalidaAbsoluta.getParent() != null) {
            Files.createDirectories(rutaSalidaAbsoluta.getParent());
        }

        StringBuilder sb = new StringBuilder();
        sb.append(CsvUtil.unirFila(ENCABEZADO_SALIDA)).append("\r\n");

        for (ResultadoFila item : resultados) {
            RegistroEquivalencia reg = item.registro;
            EvaluacionFila ev = item.evaluacion;
            sb.append(CsvUtil.unirFila(new String[]{
                    reg.codigoRutaCtp,
                    reg.idRamalCtp,
                    reg.codigoRamalCtp,
                    reg.descripcionCtp,
                    reg.codigoRutaAresep,
                    reg.codigoRamalAresep,
                    reg.nombreRamalAresep,
                    reg.tipoCoincidencia,
                    reg.puntaje,
                    ev.estado,
                    ev.rutaCompatible,
                    ev.similitudExtremos,
                    ev.similitudNombre,
                    ev.observaciones,
                    ev.nombreRutaJson,
                    ev.operadores,
                    ev.resolucion,
                    ev.fechaVigencia,
                    ev.totalFraccionamientos,
                    ev.fechaRevision
            })).append("\r\n");
        }

        // Escritura atómica sobre el mismo archivo destino (actualiza/sobrescribe sin duplicar)
        Path temporal = rutaSalidaAbsoluta.resolveSibling(rutaSalidaAbsoluta.getFileName().toString() + ".tmp");
        Files.writeString(temporal, sb.toString(), StandardCharsets.UTF_8);
        Files.move(temporal, rutaSalidaAbsoluta, StandardCopyOption.REPLACE_EXISTING);
    }

    @SuppressWarnings("unchecked")
    private static DatosAresep cargarDatosAresep(Path jsonPath) throws IOException {
        String contenido = Files.readString(jsonPath, StandardCharsets.UTF_8);
        Object raiz = new JsonParser(contenido).parse();
        if (!(raiz instanceof Map)) {
            throw new IOException("El JSON no tiene un objeto raíz válido.");
        }
        Object valorObj = ((Map<String, Object>) raiz).get("value");
        if (!(valorObj instanceof List)) {
            throw new IOException("El JSON no contiene el arreglo 'value'.");
        }

        DatosAresep datos = new DatosAresep();
        List<Object> lista = (List<Object>) valorObj;
        datos.totalRegistrosJson = lista.size();

        for (Object itemObj : lista) {
            if (!(itemObj instanceof Map)) {
                continue;
            }
            Map<String, Object> m = (Map<String, Object>) itemObj;
            TarifaAresep t = new TarifaAresep(
                    textoJson(m.get("codigoRuta")),
                    textoJson(m.get("nombreRuta")),
                    textoJson(m.get("codigoRamal")),
                    textoJson(m.get("nombreRamal")),
                    textoJson(m.get("codigoFraccionamiento")),
                    textoJson(m.get("nombreFraccionamiento")),
                    textoJson(m.get("promedioKmViaje")),
                    textoJson(m.get("tarifaRegular")),
                    textoJson(m.get("tarifaAdultoMayor")),
                    textoJson(m.get("resolucion")),
                    textoJson(m.get("fechaVigencia")),
                    textoJson(m.get("operadores"))
            );
            datos.porCodigoRamal.computeIfAbsent(t.codigoRamal, k -> new ArrayList<>()).add(t);
            datos.ramalesPorRuta
                    .computeIfAbsent(t.codigoRuta, k -> new LinkedHashMap<>())
                    .putIfAbsent(t.codigoRamal, t.nombreRamal);
        }
        return datos;
    }

    private static void imprimirResumenFinal(
            int totalCsv,
            int totalJson,
            int confirmados,
            int descartados,
            boolean existiaPreviamente,
            int actualizados,
            Path rutaSalida) {

        System.out.println("================================================================================");
        log("Evaluación completa finalizada");
        System.out.printf("  Filas evaluadas en CSV      : %d%n", totalCsv);
        System.out.printf("  Registros leídos en JSON    : %d%n", totalJson);
        System.out.printf("  Total CONFIRMADO            : %d%n", confirmados);
        System.out.printf("  Total DESCARTADO            : %d%n", descartados);
        if (existiaPreviamente) {
            System.out.printf("  Cambios de estado aplicados : %d (archivo sobrescrito)%n", actualizados);
        }
        System.out.printf("  Archivo actualizado         : %s%n", rutaSalida);
        System.out.println("================================================================================");
    }

    private static void log(String mensaje) {
        System.out.println("[" + LocalDateTime.now().format(FORMATO_FECHA) + "] " + mensaje);
    }

    // ==================== HELPERS ====================

    private static Map<String, Integer> mapearEncabezado(List<String> encabezado) {
        Map<String, Integer> mapa = new HashMap<>();
        for (int i = 0; i < encabezado.size(); i++) {
            mapa.put(encabezado.get(i).trim(), i);
        }
        return mapa;
    }

    private static String valor(List<String> fila, int indice) {
        return indice < fila.size() ? fila.get(indice).trim() : "";
    }

    private static double parseDoubleSeguro(String texto) {
        try {
            return Double.parseDouble(texto.trim());
        } catch (Exception e) {
            return -1.0;
        }
    }

    private static String textoJson(Object obj) {
        return obj == null ? "" : obj.toString().replace('\r', ' ').replace('\n', ' ').trim();
    }

    private static String formatearFecha(String iso) {
        if (iso == null || iso.isEmpty()) {
            return "";
        }
        int t = iso.indexOf('T');
        return t > 0 ? iso.substring(0, t) : iso;
    }

    // ==================== MODELOS ====================

    private static final class RegistroEquivalencia {
        final String codigoRutaCtp;
        final String idRamalCtp;
        final String codigoRamalCtp;
        final String descripcionCtp;
        final String codigoRutaAresep;
        final String codigoRamalAresep;
        final String nombreRamalAresep;
        final String tipoCoincidencia;
        final String puntaje;

        RegistroEquivalencia(String codigoRutaCtp, String idRamalCtp, String codigoRamalCtp,
                             String descripcionCtp, String codigoRutaAresep, String codigoRamalAresep,
                             String nombreRamalAresep, String tipoCoincidencia, String puntaje) {
            this.codigoRutaCtp = codigoRutaCtp;
            this.idRamalCtp = idRamalCtp;
            this.codigoRamalCtp = codigoRamalCtp;
            this.descripcionCtp = descripcionCtp;
            this.codigoRutaAresep = codigoRutaAresep;
            this.codigoRamalAresep = codigoRamalAresep;
            this.nombreRamalAresep = nombreRamalAresep;
            this.tipoCoincidencia = tipoCoincidencia;
            this.puntaje = puntaje;
        }
    }

    private static final class EvaluacionFila {
        final String estado;
        final String rutaCompatible;
        final String similitudExtremos;
        final String similitudNombre;
        final String observaciones;
        final String nombreRutaJson;
        final String operadores;
        final String resolucion;
        final String fechaVigencia;
        final String totalFraccionamientos;
        final String fechaRevision;

        EvaluacionFila(String estado, String rutaCompatible, String similitudExtremos,
                       String similitudNombre, String observaciones, String nombreRutaJson,
                       String operadores, String resolucion, String fechaVigencia,
                       String totalFraccionamientos, String fechaRevision) {
            this.estado = estado;
            this.rutaCompatible = rutaCompatible;
            this.similitudExtremos = similitudExtremos;
            this.similitudNombre = similitudNombre;
            this.observaciones = observaciones;
            this.nombreRutaJson = nombreRutaJson;
            this.operadores = operadores;
            this.resolucion = resolucion;
            this.fechaVigencia = fechaVigencia;
            this.totalFraccionamientos = totalFraccionamientos;
            this.fechaRevision = fechaRevision;
        }
    }

    private static final class ResultadoFila {
        final RegistroEquivalencia registro;
        final EvaluacionFila evaluacion;

        ResultadoFila(RegistroEquivalencia registro, EvaluacionFila evaluacion) {
            this.registro = registro;
            this.evaluacion = evaluacion;
        }
    }

    private static final class DatosAresep {
        int totalRegistrosJson = 0;
        final Map<String, List<TarifaAresep>> porCodigoRamal = new HashMap<>();
        final Map<String, Map<String, String>> ramalesPorRuta = new HashMap<>();
    }

    private static final class TarifaAresep {
        final String codigoRuta;
        final String nombreRuta;
        final String codigoRamal;
        final String nombreRamal;
        final String codigoFraccionamiento;
        final String nombreFraccionamiento;
        final String promedioKmViaje;
        final String tarifaRegular;
        final String tarifaAdultoMayor;
        final String resolucion;
        final String fechaVigencia;
        final String operadores;

        TarifaAresep(String codigoRuta, String nombreRuta, String codigoRamal, String nombreRamal,
                     String codigoFraccionamiento, String nombreFraccionamiento, String promedioKmViaje,
                     String tarifaRegular, String tarifaAdultoMayor, String resolucion,
                     String fechaVigencia, String operadores) {
            this.codigoRuta = codigoRuta;
            this.nombreRuta = nombreRuta;
            this.codigoRamal = codigoRamal;
            this.nombreRamal = nombreRamal;
            this.codigoFraccionamiento = codigoFraccionamiento;
            this.nombreFraccionamiento = nombreFraccionamiento;
            this.promedioKmViaje = promedioKmViaje;
            this.tarifaRegular = tarifaRegular;
            this.tarifaAdultoMayor = tarifaAdultoMayor;
            this.resolucion = resolucion;
            this.fechaVigencia = fechaVigencia;
            this.operadores = operadores;
        }
    }

    // ==================== UTILIDAD CSV (RFC 4180) ====================

    private static final class CsvUtil {
        static List<List<String>> leerArchivo(Path path) throws IOException {
            String contenido = Files.readString(path, StandardCharsets.UTF_8);
            if (contenido.startsWith("\uFEFF")) {
                contenido = contenido.substring(1);
            }
            List<List<String>> filas = new ArrayList<>();
            List<String> filaActual = new ArrayList<>();
            StringBuilder campo = new StringBuilder();
            boolean enComillas = false;

            for (int i = 0; i < contenido.length(); i++) {
                char c = contenido.charAt(i);
                if (enComillas) {
                    if (c == '"') {
                        if (i + 1 < contenido.length() && contenido.charAt(i + 1) == '"') {
                            campo.append('"');
                            i++;
                        } else {
                            enComillas = false;
                        }
                    } else {
                        campo.append(c);
                    }
                } else {
                    if (c == '"') {
                        enComillas = true;
                    } else if (c == ',') {
                        filaActual.add(campo.toString());
                        campo.setLength(0);
                    } else if (c == '\r') {
                        if (i + 1 < contenido.length() && contenido.charAt(i + 1) == '\n') {
                            i++;
                        }
                        filaActual.add(campo.toString());
                        campo.setLength(0);
                        if (!esFilaVacia(filaActual)) {
                            filas.add(filaActual);
                        }
                        filaActual = new ArrayList<>();
                    } else if (c == '\n') {
                        filaActual.add(campo.toString());
                        campo.setLength(0);
                        if (!esFilaVacia(filaActual)) {
                            filas.add(filaActual);
                        }
                        filaActual = new ArrayList<>();
                    } else {
                        campo.append(c);
                    }
                }
            }
            if (campo.length() > 0 || !filaActual.isEmpty()) {
                filaActual.add(campo.toString());
                if (!esFilaVacia(filaActual)) {
                    filas.add(filaActual);
                }
            }
            return filas;
        }

        private static boolean esFilaVacia(List<String> fila) {
            return fila.size() == 1 && fila.get(0).trim().isEmpty();
        }

        static String unirFila(String[] campos) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < campos.length; i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append(escapar(campos[i]));
            }
            return sb.toString();
        }

        private static String escapar(String valor) {
            if (valor == null) {
                return "";
            }
            boolean necesitaComillas = valor.indexOf(',') >= 0
                    || valor.indexOf('"') >= 0
                    || valor.indexOf('\n') >= 0
                    || valor.indexOf('\r') >= 0;
            if (!necesitaComillas) {
                return valor;
            }
            return "\"" + valor.replace("\"", "\"\"") + "\"";
        }
    }

    // ==================== PARSER JSON SIN DEPENDENCIAS ====================

    private static final class JsonParser {
        private final String s;
        private int pos = 0;

        JsonParser(String s) {
            this.s = s.startsWith("\uFEFF") ? s.substring(1) : s;
        }

        Object parse() {
            saltarEspacios();
            Object valor = leerValor();
            saltarEspacios();
            return valor;
        }

        private Object leerValor() {
            saltarEspacios();
            if (pos >= s.length()) {
                throw new IllegalArgumentException("Fin inesperado del JSON en posición " + pos);
            }
            char c = s.charAt(pos);
            switch (c) {
                case '{': return leerObjeto();
                case '[': return leerArreglo();
                case '"': return leerCadena();
                case 't': return leerLiteral("true", Boolean.TRUE);
                case 'f': return leerLiteral("false", Boolean.FALSE);
                case 'n': return leerLiteral("null", null);
                default:
                    if (c == '-' || (c >= '0' && c <= '9')) {
                        return leerNumero();
                    }
                    throw new IllegalArgumentException("Carácter inesperado '" + c + "' en posición " + pos);
            }
        }

        private Map<String, Object> leerObjeto() {
            pos++;
            Map<String, Object> mapa = new LinkedHashMap<>();
            saltarEspacios();
            if (pos < s.length() && s.charAt(pos) == '}') {
                pos++;
                return mapa;
            }
            while (true) {
                saltarEspacios();
                String clave = leerCadena();
                saltarEspacios();
                esperar(':');
                mapa.put(clave, leerValor());
                saltarEspacios();
                if (pos < s.length() && s.charAt(pos) == ',') {
                    pos++;
                } else {
                    esperar('}');
                    return mapa;
                }
            }
        }

        private List<Object> leerArreglo() {
            pos++;
            List<Object> lista = new ArrayList<>();
            saltarEspacios();
            if (pos < s.length() && s.charAt(pos) == ']') {
                pos++;
                return lista;
            }
            while (true) {
                lista.add(leerValor());
                saltarEspacios();
                if (pos < s.length() && s.charAt(pos) == ',') {
                    pos++;
                } else {
                    esperar(']');
                    return lista;
                }
            }
        }

        private String leerCadena() {
            esperar('"');
            StringBuilder sb = new StringBuilder();
            while (pos < s.length()) {
                char c = s.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (pos >= s.length()) {
                        throw new IllegalArgumentException("Escape incompleto en JSON");
                    }
                    char esc = s.charAt(pos++);
                    switch (esc) {
                        case '"':  sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        case '/':  sb.append('/'); break;
                        case 'b':  sb.append('\b'); break;
                        case 'f':  sb.append('\f'); break;
                        case 'n':  sb.append('\n'); break;
                        case 'r':  sb.append('\r'); break;
                        case 't':  sb.append('\t'); break;
                        case 'u':
                            if (pos + 4 > s.length()) {
                                throw new IllegalArgumentException("Escape unicode incompleto en posición " + pos);
                            }
                            sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                            pos += 4;
                            break;
                        default:
                            throw new IllegalArgumentException("Escape inválido '\\" + esc + "'");
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Cadena sin cerrar en JSON");
        }

        private Number leerNumero() {
            int inicio = pos;
            if (s.charAt(pos) == '-') {
                pos++;
            }
            while (pos < s.length() && Character.isDigit(s.charAt(pos))) {
                pos++;
            }
            boolean decimal = false;
            if (pos < s.length() && s.charAt(pos) == '.') {
                decimal = true;
                pos++;
                while (pos < s.length() && Character.isDigit(s.charAt(pos))) {
                    pos++;
                }
            }
            if (pos < s.length() && (s.charAt(pos) == 'e' || s.charAt(pos) == 'E')) {
                decimal = true;
                pos++;
                if (pos < s.length() && (s.charAt(pos) == '+' || s.charAt(pos) == '-')) {
                    pos++;
                }
                while (pos < s.length() && Character.isDigit(s.charAt(pos))) {
                    pos++;
                }
            }
            String num = s.substring(inicio, pos);
            return decimal ? Double.parseDouble(num) : Long.parseLong(num);
        }

        private Object leerLiteral(String literal, Object valor) {
            if (s.startsWith(literal, pos)) {
                pos += literal.length();
                return valor;
            }
            throw new IllegalArgumentException("Se esperaba '" + literal + "' en posición " + pos);
        }

        private void esperar(char esperado) {
            if (pos >= s.length() || s.charAt(pos) != esperado) {
                throw new IllegalArgumentException("Se esperaba '" + esperado + "' en posición " + pos);
            }
            pos++;
        }

        private void saltarEspacios() {
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                    pos++;
                } else {
                    break;
                }
            }
        }
    }
}