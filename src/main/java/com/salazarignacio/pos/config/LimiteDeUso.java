package com.salazarignacio.pos.config;

import jakarta.servlet.http.HttpServletRequest;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Límite de pedidos por minuto (ventana fija), guardado en memoria.
 * Alcanza para una sola instancia del servidor, que es como corre esta API.
 */
public class LimiteDeUso {

    private record Ventana(long minuto, int cantidad) {}

    private final int maximoPorMinuto;
    private final ConcurrentHashMap<String, Ventana> ventanas = new ConcurrentHashMap<>();

    public LimiteDeUso(int maximoPorMinuto) {
        this.maximoPorMinuto = maximoPorMinuto;
    }

    /** Suma un pedido para la clave y devuelve false si ya se pasó del límite de este minuto. */
    public boolean permitir(String clave) {
        long minuto = System.currentTimeMillis() / 60_000;
        if (ventanas.size() > 10_000) {
            ventanas.values().removeIf(v -> v.minuto() != minuto);
        }
        Ventana v = ventanas.compute(clave, (k, actual) ->
                actual == null || actual.minuto() != minuto
                        ? new Ventana(minuto, 1)
                        : new Ventana(minuto, actual.cantidad() + 1));
        return v.cantidad() <= maximoPorMinuto;
    }

    /** IP del cliente. En Fly.io la IP real viene en el header Fly-Client-IP, que pone el proxy de Fly. */
    public static String ipDe(HttpServletRequest request) {
        String fly = request.getHeader("Fly-Client-IP");
        return fly != null && !fly.isBlank() ? fly.trim() : request.getRemoteAddr();
    }
}
