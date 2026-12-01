package com.salazarignacio.pos.config;

import java.sql.Connection;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/** Al arrancar, verifica que la base responda; si no, la aplicación no levanta. */
@Component
public class ChequeoBaseDeDatos implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(ChequeoBaseDeDatos.class);

    private final DataSource dataSource;

    public ChequeoBaseDeDatos(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(String... args) throws Exception {
        // Una sola conexión, que se devuelve al pool al terminar
        try (Connection connection = dataSource.getConnection()) {
            log.info("Conectado a la base '{}' ({})", connection.getCatalog(),
                    connection.getMetaData().getDatabaseProductName());
        } catch (Exception e) {
            log.error("No se pudo conectar a la base de datos: {}. Revisá DB_URL, DB_USERNAME y DB_PASSWORD.",
                    e.getMessage());
            throw e;
        }
    }
}
