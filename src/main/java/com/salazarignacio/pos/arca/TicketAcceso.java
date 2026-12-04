package com.salazarignacio.pos.arca;

import java.time.OffsetDateTime;

/** Credencial de ARCA para usar un servicio (dura unas 12 horas). */
public record TicketAcceso(String token, String sign, OffsetDateTime expiracion) {

    /** Sirve si le quedan más de 10 minutos. */
    public boolean vigente(OffsetDateTime ahora) {
        return expiracion != null && expiracion.minusMinutes(10).isAfter(ahora);
    }
}
