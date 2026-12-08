package com.example.trayecticoservidor;


import com.example.trayecticoservidor.revision.RevisorEquivalencias;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.nio.file.Path;
import java.nio.file.Paths;


@SpringBootApplication
public class TrayecticoServidorApplication {

    public static void main(String[] args) {
        SpringApplication.run(TrayecticoServidorApplication.class, args);

        System.out.println("Aplicación corriendo...");
    }

    @Bean
    CommandLineRunner ejecutarRevisionEquivalencias() {
        return args -> {
            Path csvOriginal = Paths.get(RevisorEquivalencias.CSV_ORIGINAL_DEFAULT);
            Path jsonAresep = Paths.get(RevisorEquivalencias.JSON_ARESEP_DEFAULT);
            Path csvSalida = Paths.get(RevisorEquivalencias.CSV_SALIDA_DEFAULT);

            RevisorEquivalencias.ejecutarBatch(csvOriginal, jsonAresep, csvSalida);
        };
    }
}
