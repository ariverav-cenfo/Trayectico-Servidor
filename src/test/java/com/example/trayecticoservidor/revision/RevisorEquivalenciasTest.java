package com.example.trayecticoservidor.revision;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Suite de pruebas unitarias y de integración para {@link RevisorEquivalencias}.
 * Diseñada para ejecución con JUnit 5 + Maven (Surefire / Failsafe) y cobertura de código con JaCoCo.
 */
@DisplayName("RevisorEquivalencias - Pruebas Unitarias y de Integración")
class RevisorEquivalenciasTest {

    private static final String CSV_HEADER =
            "codigo_ruta_ctp,id_ramal_ctp,codigo_ramal_ctp,descripcion_ctp,"
                    + "codigo_ruta_aresep,codigo_ramal_aresep,nombre_ramal_aresep,"
                    + "tipo_coincidencia,puntaje";

    @TempDir
    Path tempDir;

    // =========================================================================
    // 1. PRUEBAS UNITARIAS (Reglas de negocio, normalización, parsers y bordes)
    // =========================================================================

    @Nested
    @Tag("unit")
    @DisplayName("Pruebas Unitarias - Validaciones, Parsers y Reglas de Equivalencia")
    class PruebasUnitarias {

        @Test
        @DisplayName("Debe lanzar IOException si el CSV original no existe")
        void debeFallarSiCsvNoExiste() {
            Path csvInexistente = tempDir.resolve("no-existe.csv");
            Path jsonDummy = tempDir.resolve("aresep.json");
            Path salida = tempDir.resolve("data/equivalencias-confirmadas.csv");

            IOException ex = assertThrows(
                    IOException.class,
                    () -> RevisorEquivalencias.ejecutarBatch(csvInexistente, jsonDummy, salida));
            assertTrue(ex.getMessage().contains("No existe el CSV original"));
        }

        @Test
        @DisplayName("Debe lanzar IOException si el JSON ARESEP no existe")
        void debeFallarSiJsonNoExiste() throws IOException {
            Path csv = escribirCsv("equivalencias.csv", CSV_HEADER + "\n");
            Path jsonInexistente = tempDir.resolve("no-existe.json");
            Path salida = tempDir.resolve("data/equivalencias-confirmadas.csv");

            IOException ex = assertThrows(
                    IOException.class,
                    () -> RevisorEquivalencias.ejecutarBatch(csv, jsonInexistente, salida));
            assertTrue(ex.getMessage().contains("No existe el JSON ARESEP"));
        }

        @Test
        @DisplayName("Debe impedir que el CSV de salida sobrescriba el CSV original")
        void debeImpedirSobrescribirCsvOriginal() throws IOException {
            Path csv = escribirCsv("equivalencias.csv", CSV_HEADER + "\n");
            Path json = escribirJsonAresep("aresep.json", "");

            IOException ex = assertThrows(
                    IOException.class,
                    () -> RevisorEquivalencias.ejecutarBatch(csv, json, csv));
            assertTrue(ex.getMessage().contains("no puede apuntar al CSV original"));
        }

        @Test
        @DisplayName("Debe fallar si el CSV está vacío o le falta una columna obligatoria")
        void debeValidarEstructuraCsv() throws IOException {
            Path csvVacio = escribirCsv("vacio.csv", "   \n");
            Path json = escribirJsonAresep("aresep.json", "");
            Path salida = tempDir.resolve("salida.csv");

            assertThrows(
                    IOException.class,
                    () -> RevisorEquivalencias.ejecutarBatch(csvVacio, json, salida));

            Path csvSinColumna = escribirCsv("incompleto.csv", "codigo_ruta_ctp,id_ramal_ctp\n0001,1\n");
            IOException exCol = assertThrows(
                    IOException.class,
                    () -> RevisorEquivalencias.ejecutarBatch(csvSinColumna, json, salida));
            assertTrue(exCol.getMessage().contains("Columna requerida faltante"));
        }

        @Test
        @DisplayName("Debe fallar si el JSON no tiene objeto raíz válido o carece de arreglo 'value'")
        void debeValidarEstructuraJson() throws IOException {
            Path csv = escribirCsv(
                    "equivalencias.csv",
                    CSV_HEADER + "\n0002,10,0002-A,SAN JOSE - SABANA,02,R0012,SAN JOSE-SABANA,NOMBRE_EXACTO,1.00\n");
            Path salida = tempDir.resolve("salida.csv");

            Path jsonArrayRaiz = escribirCsv("array-raiz.json", "[1, 2, 3]");
            assertThrows(
                    IOException.class,
                    () -> RevisorEquivalencias.ejecutarBatch(csv, jsonArrayRaiz, salida));

            Path jsonSinValue = escribirCsv("sin-value.json", "{\"otro\": 123}");
            IOException exVal = assertThrows(
                    IOException.class,
                    () -> RevisorEquivalencias.ejecutarBatch(csv, jsonSinValue, salida));
            assertTrue(exVal.getMessage().contains("value"));
        }

        @Test
        @DisplayName("Debe marcar DESCARTADO cuando la fila no tiene ruta o ramal ARESEP asignado")
        void debeDescartarFilaSinRutaAresep() throws IOException {
            Path csv = escribirCsv(
                    "equivalencias.csv",
                    CSV_HEADER + "\n0101,941,0101-A,SAN MARCOS - SAN PABLO,,,,SIN_RUTA_ARESEP,0.00\n");
            Path json = escribirJsonAresep("aresep.json", "");
            Path salida = tempDir.resolve("equivalencias-confirmadas.csv");

            RevisorEquivalencias.ejecutarBatch(csv, json, salida);

            List<String> lineas = Files.readAllLines(salida, StandardCharsets.UTF_8);
            assertEquals(2, lineas.size());
            assertTrue(lineas.get(1).contains(",DESCARTADO,NO,0.00,0.00,"));
        }

        @Test
        @DisplayName("Debe marcar DESCARTADO cuando el codigo_ramal_aresep no existe en el JSON")
        void debeDescartarRamalInexistenteEnJson() throws IOException {
            Path csv = escribirCsv(
                    "equivalencias.csv",
                    CSV_HEADER + "\n0002,10,0002-A,SAN JOSE - SABANA,02,R9999,SAN JOSE-SABANA,REVISAR,0.80\n");
            Path json = escribirJsonAresep(
                    "aresep.json",
                    itemJson("02", "RUTA 2", "R0012", "SAN JOSE-SABANA", "500", "RES-01", "2026-01-10T00:00:00", "OP1"));
            Path salida = tempDir.resolve("equivalencias-confirmadas.csv");

            RevisorEquivalencias.ejecutarBatch(csv, json, salida);

            String fila = Files.readAllLines(salida, StandardCharsets.UTF_8).get(1);
            assertTrue(fila.contains(",DESCARTADO,NO,0.00,0.00,"));
            assertTrue(fila.contains("no encontrado en aresep-tarifas.json"));
        }

        @Test
        @DisplayName("Debe marcar DESCARTADO cuando el código de ruta es incompatible")
        void debeDescartarCodigoRutaIncompatible() throws IOException {
            Path csv = escribirCsv(
                    "equivalencias.csv",
                    CSV_HEADER + "\n0100,20,0100-A,SAN JOSE - CARTAGO,200,R0500,SAN JOSE-CARTAGO,REVISAR,0.85\n");
            Path json = escribirJsonAresep(
                    "aresep.json",
                    itemJson("200", "RUTA 200", "R0500", "SAN JOSE-CARTAGO", "900", "RES-02", "2026-02-01", "OP2"));
            Path salida = tempDir.resolve("equivalencias-confirmadas.csv");

            RevisorEquivalencias.ejecutarBatch(csv, json, salida);

            String fila = Files.readAllLines(salida, StandardCharsets.UTF_8).get(1);
            assertTrue(fila.contains(",DESCARTADO,NO,0.00,0.00,"));
            assertTrue(fila.contains("Código de ruta incompatible"));
        }

        @Test
        @DisplayName("Debe marcar DESCARTADO si el ramal ARESEP es un RAMAL TEMPORAL")
        void debeDescartarRamalTemporal() throws IOException {
            Path csv = escribirCsv(
                    "equivalencias.csv",
                    CSV_HEADER + "\n0423,30,0423-C,HEREDIA - GETSEMANI,423,R1111,HEREDIA - GETSEMANI,NOMBRE_EXACTO,1.00\n");
            Path json = escribirJsonAresep(
                    "aresep.json",
                    itemJson("423", "RUTA 423", "R1111", "RAMAL TEMPORAL RECORRIDOS QUE NO OPERAN", "400", "RES-03", "2026-03-01", "OP3"));
            Path salida = tempDir.resolve("equivalencias-confirmadas.csv");

            RevisorEquivalencias.ejecutarBatch(csv, json, salida);

            String fila = Files.readAllLines(salida, StandardCharsets.UTF_8).get(1);
            assertTrue(fila.contains(",DESCARTADO,SI,0.00,0.00,"));
            assertTrue(fila.contains("temporal sin operación"));
        }

        @Test
        @DisplayName("Debe CONFIRMAR equivalencias con abreviaturas, rutas compuestas y recorrido inverso")
        void debeConfirmarEquivalenciasNormalizadasYBidireccionales() throws IOException {
            String filasCsv = String.join(
                    "\n",
                    CSV_HEADER,
                    // Caso 1: abreviatura B° -> BARRIO y ruta con ceros a la izquierda
                    "0002,1,0002-B,SAN JOSÉ - B° LA PITAHAYA,02,R0013,SAN JOSE-BARRIO LA PITAHAYA,NOMBRE_EXACTO,1.00",
                    // Caso 2: ruta compuesta 0204 vs 204-600 y recorrido invertido Y VICEVERSA
                    "0204,2,0204-D,MIRAMAR - SAN JOSÉ Y VICEVERSA,204-600,R2582,SAN JOSE-MIRAMAR,NOMBRE_PARECIDO,0.90",
                    // Caso 3: línea circular L1
                    "0008,3,0008-A,L1,08,R0022,L1, ANILLO SENTIDO ANTIHORARIO HATILLO - GUADALUPE,REVISAR,0.50");

            String itemsJson = String.join(
                    ",\n",
                    itemJson("02", "RUTA 2", "R0013", "SAN JOSE-BARRIO LA PITAHAYA", "350", "RES-10", "2026-01-15T00:00:00", "OP-A"),
                    itemJson("204-600", "RUTA 204", "R2582", "SAN JOSE-MIRAMAR", "2100", "RES-11", "2026-01-20T00:00:00", "OP-B"),
                    itemJson("08", "RUTA 8", "R0022", "L1, ANILLO SENTIDO ANTIHORARIO HATILLO - GUADALUPE", "410", "RES-12", "2026-01-25", "OP-C"));

            Path csv = escribirCsv("equivalencias.csv", filasCsv + "\n");
            Path json = escribirJsonAresep("aresep.json", itemsJson);
            Path salida = tempDir.resolve("equivalencias-confirmadas.csv");

            RevisorEquivalencias.ejecutarBatch(csv, json, salida);

            List<String> lineas = Files.readAllLines(salida, StandardCharsets.UTF_8);
            assertEquals(4, lineas.size());
            assertTrue(lineas.get(1).contains(",CONFIRMADO,SI,1.00,1.00,"));
            assertTrue(lineas.get(2).contains(",CONFIRMADO,SI,1.00,1.00,"));
            assertTrue(lineas.get(3).contains(",CONFIRMADO,SI,1.00,"));
        }

        @Test
        @DisplayName("Debe DESCARTAR cuando los extremos no coinciden, hay conflicto direccional o existe mejor ramal en la ruta")
        void debeDescartarPorExtremosConflictoOMejorAlternativa() throws IOException {
            String filasCsv = String.join(
                    "\n",
                    CSV_HEADER,
                    // Caso 1: extremos distintos (destino HOYON vs PACUAR)
                    "0140,101,0140-H,SAN ISIDRO - HOYON,140,R0402,SAN ISIDRO DE EL GENERAL-PACUAR,NOMBRE_AMBIGUO,0.80",
                    // Caso 2: conflicto direccional NORTE vs SUR (simNombre = 0.53 < 0.62)
                    "0632,102,0632-A,CIUDAD CORTÉS - PALMAR NORTE,632,R1598,CIUDAD CORTES-PALMAR SUR,REVISAR,0.82",
                    // Caso 3: existe mejor coincidencia en misma ruta (R0031 es mucho mejor que R0030)
                    "0009,103,0009-C,SAN JOSÉ - ESCAZÚ - GUACHIPELÍN POR ANONOS,09,R0030,SAN JOSE-ESCAZU CENTRO,REVISAR,0.70");

            String itemsJson = String.join(
                    ",\n",
                    itemJson("140", "RUTA 140", "R0402", "SAN ISIDRO DE EL GENERAL-PACUAR", "600", "RES-20", "2026-02-01", "OP-X"),
                    itemJson("632", "RUTA 632", "R1598", "CIUDAD CORTES-PALMAR SUR", "750", "RES-21", "2026-02-02", "OP-Y"),
                    itemJson("09", "RUTA 9", "R0030", "SAN JOSE-ESCAZU CENTRO", "500", "RES-22", "2026-02-02", "OP-Z"),
                    itemJson("09", "RUTA 9", "R0031", "SAN JOSE-ESCAZU-GUACHIPELIN POR ANONOS", "680", "RES-22", "2026-02-02", "OP-Z"));

            Path csv = escribirCsv("equivalencias.csv", filasCsv + "\n");
            Path json = escribirJsonAresep("aresep.json", itemsJson);
            Path salida = tempDir.resolve("equivalencias-confirmadas.csv");

            RevisorEquivalencias.ejecutarBatch(csv, json, salida);

            List<String> lineas = Files.readAllLines(salida, StandardCharsets.UTF_8);
            assertEquals(4, lineas.size());
            assertTrue(lineas.get(1).contains(",DESCARTADO,SI,"));
            assertTrue(lineas.get(2).contains(",DESCARTADO,SI,"));
            assertTrue(lineas.get(3).contains(",DESCARTADO,SI,"));
            assertTrue(lineas.get(3).contains("Mejor coincidencia en ruta 09: R0031"));
        }

        @Test
        @DisplayName("Debe ejercitar parsers internos (BOM, escapes JSON, comillas CSV) y cálculos de similitud")
        void debeEjercitarMetodosInternosYParsers() throws Exception {
            // Verificación de similitud de extremos y nombres mediante reflexión
            double simExt = (double) invocarPrivado(
                    "calcularSimilitudExtremos",
                    new Class<?>[] {String.class, String.class},
                    "MEGA SÚPER - STO. DOMINGO - SAN JOSÉ Y VIC.",
                    "MEGASUPER-SANTO DOMINGO-SAN JOSE");
            assertEquals(1.00, simExt, 0.001);

            double simNomConflicto = (double) invocarPrivado(
                    "calcularSimilitudNombre",
                    new Class<?>[] {String.class, String.class},
                    "SAN JOSÉ - ALAJUELA POR RUTA 27",
                    "SAN JOSE-ALAJUELA (DIRECTO)");
            assertTrue(simNomConflicto < 0.85);

            // Verificación de CsvUtil con BOM, comillas dobles y saltos de línea
            Path csvComplejo = escribirCsv(
                    "complejo.csv",
                    "\uFEFFcol1,col2\r\n\"valor, con coma\",\"comilla \"\"interna\"\"\"\n\n");
            Class<?> csvUtilClass = Class.forName(RevisorEquivalencias.class.getName() + "$CsvUtil");
            Method leerArchivo = csvUtilClass.getDeclaredMethod("leerArchivo", Path.class);
            leerArchivo.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<List<String>> filas = (List<List<String>>) leerArchivo.invoke(null, csvComplejo);
            assertEquals(2, filas.size());
            assertEquals("valor, con coma", filas.get(1).get(0));
            assertEquals("comilla \"interna\"", filas.get(1).get(1));

            // Verificación de JsonParser con escapes unicode, números científicos, booleanos y null
            Class<?> jsonParserClass = Class.forName(RevisorEquivalencias.class.getName() + "$JsonParser");
            Constructor<?> ctor = jsonParserClass.getDeclaredConstructor(String.class);
            ctor.setAccessible(true);
            Method parse = jsonParserClass.getDeclaredMethod("parse");
            parse.setAccessible(true);

            String jsonTest =
                    "\uFEFF{\"txt\":\"Jos\\u00E9\\n\\t\\r\\b\\f\\/\\\\\",\"num\":-12.5e2,\"ok\":true,\"no\":false,\"nulo\":null,\"arr\":[],\"obj\":{}}";
            Object parser = ctor.newInstance(jsonTest);
            @SuppressWarnings("unchecked")
            Map<String, Object> parsed = (Map<String, Object>) parse.invoke(parser);
            assertEquals(-1250.0, (Double) parsed.get("num"), 0.001);
            assertEquals(Boolean.TRUE, parsed.get("ok"));
            assertEquals(Boolean.FALSE, parsed.get("no"));
            assertNull(parsed.get("nulo"));
        }
    }

    // =========================================================================
    // 2. PRUEBAS DE INTEGRACIÓN (Flujo completo, fraccionamientos e idempotencia)
    // =========================================================================

    @Nested
    @Tag("integration")
    @DisplayName("Pruebas de Integración - Flujo Batch Completo e Idempotencia de Archivo")
    class PruebasIntegracion {

        @Test
        @DisplayName("Debe recorrer todo el CSV y JSON, consolidar fraccionamientos y generar data/equivalencias-confirmadas.csv")
        void debeEjecutarFlujoCompletoEndToEnd() throws IOException {
            Path subDirData = tempDir.resolve("data");
            Path csvEntrada = subDirData.resolve("equivalencias-ramales.csv");
            Path jsonAresep = subDirData.resolve("aresep-tarifas.json");
            Path csvSalida = subDirData.resolve("equivalencias-confirmadas.csv");

            Files.createDirectories(subDirData);

            String contenidoCsv = String.join(
                    "\n",
                    CSV_HEADER,
                    "0002,10,0002-A,SAN JOSÉ - SABANA CEMENTERIO,02,R0012,SAN JOSE-SABANA-CEMENTERIO,NOMBRE_EXACTO,1.00",
                    "0002,11,0002-C,SAN JOSÉ - SABANA ESTADIO,02,R0012,SAN JOSE-SABANA-CEMENTERIO,NOMBRE_AMBIGUO,0.88",
                    "0016,12,0016-A,SAN JOSÉ - BARRIO ESCALANTE - LA U Y VICEVERSA,16,R0015,SAN JOSE-BARRIO ESCALANTE-UCR,NOMBRE_PARECIDO,0.87",
                    "0122,13,0122-A,SAN JOSÉ - LOS GUIDO POR CEMENTERIO,,,,SIN_RUTA_ARESEP,0.00");

            // JSON con múltiples fraccionamientos para R0012 y R0015
            String contenidoJson = String.join(
                    ",\n",
                    itemJson("02", "SAN JOSE - SABANA", "R0012", "SAN JOSE-SABANA-CEMENTERIO", "350", "RES-001-2026", "2026-02-15T00:00:00", "AUTOTRANSPORTES SABANA"),
                    itemJson("02", "SAN JOSE - SABANA", "R0012", "SAN JOSE-SABANA-CEMENTERIO", "410", "RES-001-2026", "2026-02-15T00:00:00", "AUTOTRANSPORTES SABANA"),
                    itemJson("16", "SAN JOSE - UCR", "R0015", "SAN JOSE-BARRIO ESCALANTE-UCR", "465", "RES-002-2026", "2026-03-01T00:00:00", "CONSORCIO DEL ESTE"));

            Files.writeString(csvEntrada, contenidoCsv + "\n", StandardCharsets.UTF_8);
            Files.writeString(jsonAresep, "{\"value\": [\n" + contenidoJson + "\n]}", StandardCharsets.UTF_8);

            RevisorEquivalencias.ejecutarBatch(csvEntrada, jsonAresep, csvSalida);

            assertTrue(Files.exists(csvSalida), "Debe crearse el archivo equivalencias-confirmadas.csv");

            List<String> lineasSalida = Files.readAllLines(csvSalida, StandardCharsets.UTF_8);
            // 1 encabezado + 4 filas evaluadas (100% del CSV recorrido)
            assertEquals(5, lineasSalida.size());

            // Verificar encabezado de 20 columnas
            String[] columnas = lineasSalida.get(0).split(",");
            assertEquals(20, columnas.length);
            assertEquals("estado_revision", columnas[9]);
            assertEquals("ruta_compatible", columnas[10]);
            assertEquals("similitud_extremos", columnas[11]);
            assertEquals("similitud_nombre", columnas[12]);

            // Fila 1 (0002-A): CONFIRMADO con 2 fraccionamientos en JSON y fecha formateada sin hora
            assertTrue(lineasSalida.get(1).contains(",CONFIRMADO,SI,1.00,1.00,"));
            assertTrue(lineasSalida.get(1).contains(",RES-001-2026,2026-02-15,2,"));

            // Fila 2 (0002-C): DESCARTADO porque destino ESTADIO != CEMENTERIO
            assertTrue(lineasSalida.get(2).contains(",DESCARTADO,SI,"));

            // Fila 3 (0016-A): CONFIRMADO (LA U -> UCR + Y VICEVERSA)
            assertTrue(lineasSalida.get(3).contains(",CONFIRMADO,SI,1.00,1.00,"));

            // Fila 4 (0122-A): DESCARTADO por no tener ruta ARESEP
            assertTrue(lineasSalida.get(4).contains(",DESCARTADO,NO,0.00,0.00,"));
        }

        @Test
        @DisplayName("Al volver a ejecutar, debe actualizar/sobrescribir equivalencias-confirmadas.csv sin duplicar archivos ni filas")
        void debeActualizarYSobrescribirArchivoEnReejecucion() throws IOException {
            Path subDirData = tempDir.resolve("data");
            Path csvEntrada = subDirData.resolve("equivalencias-ramales.csv");
            Path jsonAresep = subDirData.resolve("aresep-tarifas.json");
            Path csvSalida = subDirData.resolve("equivalencias-confirmadas.csv");

            Files.createDirectories(subDirData);

            // Primera corrida: 1 confirmado y 1 descartado (por destino distinto)
            String csvCorrida1 = String.join(
                    "\n",
                    CSV_HEADER,
                    "0002,10,0002-A,SAN JOSÉ - SABANA CEMENTERIO,02,R0012,SAN JOSE-SABANA-CEMENTERIO,NOMBRE_EXACTO,1.00",
                    "0002,20,0002-B,SAN JOSÉ - DESTINO ERRONEO,02,R0013,SAN JOSE-BARRIO LA PITAHAYA,REVISAR,0.60");

            String json = String.join(
                    ",\n",
                    itemJson("02", "RUTA 2", "R0012", "SAN JOSE-SABANA-CEMENTERIO", "350", "RES-01", "2026-01-10", "OP1"),
                    itemJson("02", "RUTA 2", "R0013", "SAN JOSE-BARRIO LA PITAHAYA", "350", "RES-01", "2026-01-10", "OP1"));

            Files.writeString(csvEntrada, csvCorrida1 + "\n", StandardCharsets.UTF_8);
            Files.writeString(jsonAresep, "{\"value\": [\n" + json + "\n]}", StandardCharsets.UTF_8);

            RevisorEquivalencias.ejecutarBatch(csvEntrada, jsonAresep, csvSalida);

            List<String> salida1 = Files.readAllLines(csvSalida, StandardCharsets.UTF_8);
            assertEquals(3, salida1.size());
            assertTrue(salida1.get(1).contains(",CONFIRMADO,"));
            assertTrue(salida1.get(2).contains(",DESCARTADO,"));

            // Segunda corrida: se corrige la descripción de id=20 y se vuelve a ejecutar sobre el mismo csvSalida
            String csvCorrida2 = String.join(
                    "\n",
                    CSV_HEADER,
                    "0002,10,0002-A,SAN JOSÉ - SABANA CEMENTERIO,02,R0012,SAN JOSE-SABANA-CEMENTERIO,NOMBRE_EXACTO,1.00",
                    "0002,20,0002-B,SAN JOSÉ - BARRIO LA PITAHAYA,02,R0013,SAN JOSE-BARRIO LA PITAHAYA,REVISAR,1.00");
            Files.writeString(csvEntrada, csvCorrida2 + "\n", StandardCharsets.UTF_8);

            RevisorEquivalencias.ejecutarBatch(csvEntrada, jsonAresep, csvSalida);

            // Verificar que NO se crearon archivos adicionales ni quedó ningún .tmp
            try (Stream<Path> archivos = Files.list(subDirData)) {
                List<String> nombres = archivos
                        .map(p -> p.getFileName().toString())
                        .sorted()
                        .collect(Collectors.toList());
                assertEquals(
                        List.of("aresep-tarifas.json", "equivalencias-confirmadas.csv", "equivalencias-ramales.csv"),
                        nombres);
            }

            // Verificar que el archivo existente fue sobrescrito y actualizado con 2 CONFIRMADO
            List<String> salida2 = Files.readAllLines(csvSalida, StandardCharsets.UTF_8);
            assertEquals(3, salida2.size(), "No debe duplicar filas al re-ejecutar");
            assertTrue(salida2.get(1).contains(",CONFIRMADO,"));
            assertTrue(salida2.get(2).contains(",CONFIRMADO,"));
        }

        @Test
        @DisplayName("Integración con datasets reales del proyecto (si están presentes en data/ o raíz)")
        void debeProcesarDatasetsRealesSiExisten() throws IOException {
            Path csvReal = Files.exists(Path.of("data/equivalencias-ramales.csv"))
                    ? Path.of("data/equivalencias-ramales.csv")
                    : Path.of("equivalencias-ramales.csv");
            Path jsonReal = Files.exists(Path.of("data/aresep-tarifas.json"))
                    ? Path.of("data/aresep-tarifas.json")
                    : Path.of("aresep-tarifas.json");

            Assumptions.assumeTrue(
                    Files.exists(csvReal) && Files.exists(jsonReal),
                    "Se omite prueba con datasets reales porque no están presentes en el entorno.");

            Path salidaTemp = tempDir.resolve("data/equivalencias-confirmadas.csv");
            RevisorEquivalencias.ejecutarBatch(csvReal, jsonReal, salidaTemp);

            List<String> lineasEntrada = Files.readAllLines(csvReal, StandardCharsets.UTF_8);
            List<String> lineasSalida = Files.readAllLines(salidaTemp, StandardCharsets.UTF_8);

            long filasNoVaciasEntrada = lineasEntrada.stream().filter(l -> !l.trim().isEmpty()).count();
            assertEquals(filasNoVaciasEntrada, lineasSalida.size(), "Debe evaluar todas las filas del CSV real");

            long confirmados = lineasSalida.stream().skip(1).filter(l -> l.contains(",CONFIRMADO,")).count();
            long descartados = lineasSalida.stream().skip(1).filter(l -> l.contains(",DESCARTADO,")).count();
            assertTrue(confirmados > 0, "Debe haber equivalencias confirmadas");
            assertTrue(descartados > 0, "Debe haber equivalencias descartadas");
        }
    }

    // =========================================================================
    // Helpers de soporte para pruebas
    // =========================================================================

    private Path escribirCsv(String nombreArchivo, String contenido) throws IOException {
        Path path = tempDir.resolve(nombreArchivo);
        Files.writeString(path, contenido, StandardCharsets.UTF_8);
        return path;
    }

    private Path escribirJsonAresep(String nombreArchivo, String itemsSeparadosPorComa) throws IOException {
        Path path = tempDir.resolve(nombreArchivo);
        String json = itemsSeparadosPorComa == null || itemsSeparadosPorComa.isBlank()
                ? "{\"value\": []}"
                : "{\"value\": [\n" + itemsSeparadosPorComa + "\n]}";
        Files.writeString(path, json, StandardCharsets.UTF_8);
        return path;
    }

    private static String itemJson(
            String codigoRuta,
            String nombreRuta,
            String codigoRamal,
            String nombreRamal,
            String tarifaRegular,
            String resolucion,
            String fechaVigencia,
            String operadores) {
        return String.format(
                "  {\"codigoRuta\":\"%s\",\"nombreRuta\":\"%s\",\"codigoRamal\":\"%s\","
                        + "\"nombreRamal\":\"%s\",\"codigoFraccionamiento\":\"F01\","
                        + "\"nombreFraccionamiento\":\"TRAMO 1\",\"promedioKmViaje\":\"10.5\","
                        + "\"tarifaRegular\":\"%s\",\"tarifaAdultoMayor\":\"0\","
                        + "\"resolucion\":\"%s\",\"fechaVigencia\":\"%s\",\"operadores\":\"%s\"}",
                codigoRuta, nombreRuta, codigoRamal, nombreRamal, tarifaRegular, resolucion, fechaVigencia, operadores);
    }

    private static Object invocarPrivado(String nombreMetodo, Class<?>[] tipos, Object... args) throws Exception {
        Method m = RevisorEquivalencias.class.getDeclaredMethod(nombreMetodo, tipos);
        m.setAccessible(true);
        try {
            return m.invoke(null, args);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof Exception) {
                throw (Exception) e.getCause();
            }
            throw e;
        }
    }
}