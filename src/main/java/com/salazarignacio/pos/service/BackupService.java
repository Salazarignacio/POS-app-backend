package com.salazarignacio.pos.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Estado de las copias de seguridad de la base, para avisarle al administrador si dejaron de hacerse.
 *
 * Las copias no las hace la API: las hace una tarea programada de Windows (scripts/backup/backup.ps1) en la
 * computadora del negocio, que al terminar escribe estado.json en la carpeta de backups. La API solo lo lee.
 * Sin BACKUP_DIR (por ejemplo, la demo en la nube) no hay nada que controlar y no se avisa.
 */
@Service
public class BackupService {

    /** Una copia por día, con margen por si la computadora se prendió tarde. */
    static final Duration VIGENCIA = Duration.ofHours(26);

    public record EstadoBackup(
            boolean configurado,
            /** Fecha de la última copia que salió bien, o null si nunca hubo una. */
            String ultima,
            String archivo,
            Long bytes,
            /** null si no hay copia fuera de la computadora configurada. */
            Boolean copiaExterna,
            /** Error del último intento, si falló. */
            String error,
            boolean alDia) {

        static EstadoBackup sinConfigurar() {
            return new EstadoBackup(false, null, null, null, null, null, true);
        }
    }

    private final ObjectMapper json = new ObjectMapper();
    private final Path carpeta;
    private final Clock reloj;

    @Autowired
    public BackupService(@Value("${app.backup.dir:}") String carpeta) {
        this(carpeta, Clock.systemDefaultZone());
    }

    BackupService(String carpeta, Clock reloj) {
        this.carpeta = carpeta == null || carpeta.isBlank() ? null : Path.of(carpeta.trim());
        this.reloj = reloj;
    }

    public EstadoBackup estado() {
        if (carpeta == null) {
            return EstadoBackup.sinConfigurar();
        }
        Path archivo = carpeta.resolve("estado.json");
        if (!Files.isRegularFile(archivo)) {
            return new EstadoBackup(true, null, null, null, null,
                    "Todavía no se hizo ninguna copia de seguridad (no está " + archivo + ").", false);
        }
        try {
            JsonNode e = json.readTree(Files.readString(archivo));
            String ultima = texto(e, "ultimaOk");
            String error = texto(e, "error");
            boolean reciente = ultima != null
                    && Duration.between(OffsetDateTime.parse(ultima), OffsetDateTime.now(reloj)).compareTo(VIGENCIA) <= 0;
            if (!reciente && error == null) {
                error = ultima == null
                        ? "Todavía no se hizo ninguna copia de seguridad."
                        : "La última copia tiene más de un día: revisá que la tarea programada siga activa.";
            }
            Boolean externa = e.hasNonNull("copiaExterna") ? e.get("copiaExterna").asBoolean() : null;
            if (Boolean.FALSE.equals(externa) && error == null) {
                String detalle = texto(e, "errorExterna");
                error = "La copia se hizo, pero no se pudo guardar fuera de la computadora"
                        + (detalle == null ? "." : ": " + detalle);
            }
            Long bytes = e.hasNonNull("bytes") ? e.get("bytes").asLong() : null;
            return new EstadoBackup(true, ultima, texto(e, "archivo"), bytes, externa, error,
                    reciente && texto(e, "error") == null && !Boolean.FALSE.equals(externa));
        } catch (Exception ex) {
            return new EstadoBackup(true, null, null, null, null,
                    "No se pudo leer el estado de las copias: " + ex.getMessage(), false);
        }
    }

    private static String texto(JsonNode nodo, String campo) {
        JsonNode v = nodo.get(campo);
        return v == null || v.isNull() || v.asText().isBlank() ? null : v.asText();
    }
}
