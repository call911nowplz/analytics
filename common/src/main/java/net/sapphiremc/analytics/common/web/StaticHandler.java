package net.sapphiremc.analytics.common.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Serves the embedded HTML/CSS/JS bundle from {@code /web} on the classpath.
 * Paths outside {@code /web} are rejected to prevent traversal.
 */
final class StaticHandler implements HttpHandler {

    private static final String ROOT = "/web";

    private static final Map<String, String> MIME = Map.of(
            ".html", "text/html; charset=utf-8",
            ".css",  "text/css; charset=utf-8",
            ".js",   "application/javascript; charset=utf-8",
            ".svg",  "image/svg+xml",
            ".png",  "image/png",
            ".ico",  "image/x-icon",
            ".json", "application/json; charset=utf-8",
            ".txt",  "text/plain; charset=utf-8"
    );

    private final Logger logger;

    StaticHandler(Logger logger) {
        this.logger = logger;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        try {
            String path = ex.getRequestURI().getPath();
            if (path == null || path.contains("..")) {
                send(ex, 400, "text/plain; charset=utf-8", "bad path".getBytes(StandardCharsets.UTF_8));
                return;
            }
            if (path.equals("/")) path = "/index.html";
            if (path.equals("/admin")) path = "/admin.html";

            String resource = ROOT + path;
            try (InputStream in = StaticHandler.class.getResourceAsStream(resource)) {
                if (in == null) {
                    send(ex, 404, "text/plain; charset=utf-8", "not found".getBytes(StandardCharsets.UTF_8));
                    return;
                }
                byte[] bytes = in.readAllBytes();
                send(ex, 200, mimeFor(path), bytes);
            }
        } catch (Exception e) {
            logger.log(Level.WARNING, "Static handler error", e);
            try {
                send(ex, 500, "text/plain; charset=utf-8", "error".getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) { }
        }
    }

    private static String mimeFor(String path) {
        int dot = path.lastIndexOf('.');
        if (dot < 0) return "application/octet-stream";
        return MIME.getOrDefault(path.substring(dot).toLowerCase(java.util.Locale.ROOT),
                "application/octet-stream");
    }

    private static void send(HttpExchange ex, int status, String contentType, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.getResponseHeaders().set("Cache-Control", "public, max-age=300");
        ex.sendResponseHeaders(status, body.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(body); }
    }
}
