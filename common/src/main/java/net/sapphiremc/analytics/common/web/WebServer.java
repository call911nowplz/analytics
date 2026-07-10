package net.sapphiremc.analytics.common.web;

import com.sun.net.httpserver.HttpServer;
import net.sapphiremc.analytics.common.config.AnalyticsConfig;
import net.sapphiremc.analytics.common.storage.Storage;

import java.net.InetSocketAddress;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

public final class WebServer {

    private final AnalyticsConfig config;
    private final Storage storage;
    private final Logger logger;

    private HttpServer server;

    public WebServer(AnalyticsConfig config, Storage storage, Logger logger) {
        this.config = config;
        this.storage = storage;
        this.logger = logger;
    }

    public void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress(config.webBind(), config.webPort()), 0);

        ApiHandler api = new ApiHandler(config, storage, logger);
        StaticHandler statics = new StaticHandler(logger);

        server.createContext("/api/", api);
        server.createContext("/", statics);

        server.setExecutor(Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "Analytics-Web");
            t.setDaemon(true);
            return t;
        }));
        server.start();
    }

    public void stop() {
        if (server != null) server.stop(1);
    }
}
