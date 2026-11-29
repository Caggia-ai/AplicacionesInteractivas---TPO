package com.uade.tpo.marketplace.controllers.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Proteccion contra exceso de solicitudes (rate limiting) por IP.
 *
 * Si una IP hace demasiadas solicitudes en poco tiempo, queda bloqueada
 * unos segundos y recibe un 429 (Too Many Requests) con el tiempo de espera.
 * El frontend detecta ese 429 y muestra la pantalla de proteccion.
 *
 * Corre ANTES que Spring Security (HIGHEST_PRECEDENCE), asi una IP
 * bloqueada no llega ni a validar el JWT ni a tocar la base de datos.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RateLimitFilter extends OncePerRequestFilter {

    // Mismo origen que esta permitido en SecurityConfig (CORS)
    private static final String ORIGEN_FRONTEND = "http://localhost:5173";

    /**
     * Regla de limite: maximo de solicitudes dentro de una ventana de tiempo,
     * y cuanto dura el bloqueo si se supera.
     */
    private record Regla(String nombre, int maxSolicitudes, long ventanaMs, long bloqueoMs) {}

    // Login y registro: mas estricto (verificar contrasenas es caro y es donde se prueban contrasenas por fuerza bruta)
    private static final Regla AUTH     = new Regla("auth",     10,  60_000, 30_000);
    // Imagenes: el catalogo carga muchas a la vez, por eso el limite es mas alto
    private static final Regla IMAGENES = new Regla("imagenes", 200, 10_000, 15_000);
    // Resto de la API
    private static final Regla GENERAL  = new Regla("general",  40,  10_000, 15_000);

    private final Map<String, Cliente> clientes = new ConcurrentHashMap<>();

    private static class Cliente {
        final Deque<Long> solicitudes = new ArrayDeque<>();
        long bloqueadoHasta = 0;
        long ultimaActividad = 0;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res,
                                    FilterChain chain) throws ServletException, IOException {

        // Las preflight de CORS (OPTIONS) no cuentan
        if ("OPTIONS".equalsIgnoreCase(req.getMethod())) {
            chain.doFilter(req, res);
            return;
        }

        Regla regla = elegirRegla(req.getRequestURI());
        String clave = req.getRemoteAddr() + ":" + regla.nombre();
        long ahora = System.currentTimeMillis();

        long esperaMs = registrarSolicitud(clave, regla, ahora);
        if (esperaMs == 0) {
            chain.doFilter(req, res);
            return;
        }

        long segundos = (esperaMs + 999) / 1000; // redondeo hacia arriba

        res.setStatus(429);
        res.setHeader("Retry-After", String.valueOf(segundos));
        // Como cortamos antes de Spring Security, su filtro de CORS no llega a correr:
        // agregamos los headers a mano para que el navegador deje leer el 429 al frontend.
        res.setHeader("Access-Control-Allow-Origin", ORIGEN_FRONTEND);
        res.setHeader("Access-Control-Allow-Credentials", "true");
        res.setHeader("Access-Control-Expose-Headers", "Retry-After");
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write(
            "{\"error\":\"demasiadas_solicitudes\","
            + "\"message\":\"Hiciste demasiadas solicitudes en poco tiempo. Espera unos segundos.\","
            + "\"segundosEspera\":" + segundos + "}"
        );
    }

    private Regla elegirRegla(String uri) {
        if (uri.startsWith("/api/v1/auth")) return AUTH;
        if (uri.startsWith("/images/view")) return IMAGENES;
        return GENERAL;
    }

    /** Devuelve 0 si la solicitud se permite, o los milisegundos que tiene que esperar. */
    private long registrarSolicitud(String clave, Regla regla, long ahora) {
        limpiarSiHaceFalta(ahora);
        Cliente c = clientes.computeIfAbsent(clave, k -> new Cliente());

        synchronized (c) {
            c.ultimaActividad = ahora;

            if (ahora < c.bloqueadoHasta) {
                return c.bloqueadoHasta - ahora;
            }

            // Descartar las solicitudes que ya salieron de la ventana de tiempo
            while (!c.solicitudes.isEmpty() && ahora - c.solicitudes.peekFirst() > regla.ventanaMs()) {
                c.solicitudes.pollFirst();
            }

            if (c.solicitudes.size() >= regla.maxSolicitudes()) {
                c.bloqueadoHasta = ahora + regla.bloqueoMs();
                c.solicitudes.clear();
                return regla.bloqueoMs();
            }

            c.solicitudes.addLast(ahora);
            return 0;
        }
    }

    /** Evita que el mapa crezca sin limite: borra las IPs que hace rato no hacen nada. */
    private void limpiarSiHaceFalta(long ahora) {
        if (clientes.size() > 10_000) {
            clientes.entrySet().removeIf(e -> ahora - e.getValue().ultimaActividad > 120_000);
        }
    }
}
