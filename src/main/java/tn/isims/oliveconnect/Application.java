package tn.isims.oliveconnect;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class Application {
    private static final String XML_TYPE = "application/xml; charset=utf-8";
    private static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final Map<String, String> TYPES_STATIQUES = Map.of(
            "/", "text/html; charset=utf-8", "/app.js", "text/javascript; charset=utf-8",
            "/style.css", "text/css; charset=utf-8", "/oliveraie.jpg", "image/jpeg");
    private static final String[] FLUX_EXTERNES = {"referentiels.xml", "donnees-dynamiques.xml"};

    private final OliveConnect app;
    private final int port;

    private Application(OliveConnect app, int port) {
        this.app = app;
        this.port = port;
    }

    public static void main(String[] args) throws Exception {
        Path dossier = Files.isDirectory(Path.of("application")) ? Path.of("application") : Path.of(".");
        Path home = args.length == 1 && args[0].equals("--demo")
                ? dossier.resolve(".local-demo")
                : Path.of(System.getenv().getOrDefault("OLIVECONNECT_DATA", dossier.resolve(".local").toString()));
        home = home.toAbsolutePath();
        Path flux = Files.createDirectories(home.resolve("flux"));
        int port = Integer.parseInt(System.getenv().getOrDefault("OLIVECONNECT_PORT", "5000"));
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        OliveConnect app;
        try {
            app = new OliveConnect(home);
        } catch (Exception error) {
            server.stop(0);
            throw error;
        }
        var application = new Application(app, server.getAddress().getPort());
        var imports = Executors.newSingleThreadScheduledExecutor();
        server.createContext("/", application::requete);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(1);
            imports.shutdownNow();
            app.close();
        }));
        application.importerFlux(flux);
        imports.scheduleWithFixedDelay(() -> application.importerFlux(flux), 60, 60, TimeUnit.SECONDS);
        server.start();
        System.out.println("OliveConnect est disponible sur http://127.0.0.1:" + application.port);
    }

    private void importerFlux(Path flux) {
        for (String filename : FLUX_EXTERNES) {
            try (var input = Files.newInputStream(flux.resolve(filename))) {
                app.importer(input.readNBytes(OliveConnect.MAX_XML_BYTES + 1), filename, true);
            } catch (NoSuchFileException absent) {
                // Un fichier de dépôt est facultatif.
            } catch (IOException | IllegalArgumentException error) {
                System.err.println("Import automatique de " + filename + " refusé : " + error.getMessage());
            }
        }
    }

    private void requete(HttpExchange exchange) throws IOException {
        try (exchange) {
            String host = exchange.getRequestHeaders().getFirst("Host");
            String origin = exchange.getRequestHeaders().getFirst("Origin");
            boolean post = exchange.getRequestMethod().equals("POST");
            boolean local = ("localhost:" + port).equals(host) || ("127.0.0.1:" + port).equals(host);
            if (!local || (post && origin != null && !origin.equals("http://" + host))) {
                erreur(exchange, 403, "Requête locale requise.");
                return;
            }
            try {
                switch (exchange.getRequestMethod()) {
                    case "GET" -> get(exchange);
                    case "POST" -> post(exchange);
                    default -> {
                        exchange.getResponseHeaders().set("Allow", "GET, POST");
                        erreur(exchange, 405, "Méthode non prise en charge.");
                    }
                }
            } catch (JsonProcessingException error) {
                erreur(exchange, 422, "Le formulaire JSON est invalide.");
            } catch (IllegalArgumentException error) {
                erreur(exchange, 422, error.getMessage());
            } catch (IOException error) {
                if (exchange.getResponseCode() < 0) {
                    System.err.println(error.getMessage());
                    erreur(exchange, 500, "La requête n’a pas pu être traitée.");
                }
            }
        }
    }

    private void get(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getRawPath();
        if (TYPES_STATIQUES.containsKey(path)) {
            String fichier = path.equals("/") ? "/index.html" : path;
            envoyer(exchange, 200, TYPES_STATIQUES.get(path), Xml.resource("/web" + fichier), null);
            return;
        }
        var params = parametres(exchange.getRequestURI().getRawQuery());
        switch (path) {
            case "/api/etat" -> json(exchange, 200, app.etat());
            case "/api/export" -> xml(exchange, app.exporterBase(), "oliveconnect.xml");
            case "/api/schema" -> xml(exchange, Xml.resource("/xml/oliveconnect.xsd"), "oliveconnect.xsd");
            case "/api/alerte" -> xml(exchange, app.exporterObjet("alerte", params.getOrDefault("id", "")), "alerte.xml");
            case "/api/pesee" -> xml(exchange, app.exporterObjet("pesee", params.getOrDefault("id", "")), "pesee.xml");
            case "/api/tracabilite" -> xml(exchange, app.exporterTracabilite(params.getOrDefault("id", "")), "fiche-tracabilite.xml");
            case "/api/rapport" -> xml(exchange,
                    app.rapport(Formulaire.parseDay(params.getOrDefault("du", "")),
                            Formulaire.parseDay(params.getOrDefault("au", ""))), "rendements.xml");
            default -> erreur(exchange, 404, "Page introuvable.");
        }
    }

    private void post(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getRawPath();
        if (!path.startsWith("/api/")) {
            erreur(exchange, 404, "Action introuvable.");
            return;
        }
        String action = path.substring("/api/".length());
        boolean importer = action.equals("import");
        if (!importer && !OliveConnect.ACTIONS.contains(action)) {
            erreur(exchange, 404, "Action introuvable.");
            return;
        }
        String length = exchange.getRequestHeaders().getFirst("Content-Length");
        long size = length == null ? 0 : Long.parseLong(length);
        if (size <= 0 || size > OliveConnect.MAX_XML_BYTES) {
            erreur(exchange, 413, "La requête doit contenir au maximum 2 Mo.");
            return;
        }
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        type = type == null ? "" : type.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
        Set<String> acceptes = importer ? Set.of("application/xml", "text/xml") : Set.of("application/json");
        if (!acceptes.contains(type)) {
            erreur(exchange, 415, importer ? "Sélectionnez un document XML." : "Format JSON requis.");
            return;
        }
        byte[] content = exchange.getRequestBody().readNBytes((int) size);
        if (importer) {
            String filename = exchange.getRequestHeaders().getFirst("X-Filename");
            app.importer(content, filename == null ? "import.xml" : decoder(filename), false);
        } else {
            app.modifier(action, new Formulaire(JSON.readTree(content)));
        }
        json(exchange, 200, Map.of("ok", true));
    }

    private static Map<String, String> parametres(String query) {
        Map<String, String> resultat = new HashMap<>();
        if (query != null) {
            for (String paire : query.split("&")) {
                String[] champ = paire.split("=", 2);
                if (champ.length == 2 && !champ[1].isEmpty()) {
                    resultat.putIfAbsent(decoder(champ[0]), decoder(champ[1]));
                }
            }
        }
        return resultat;
    }

    private static String decoder(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static void erreur(HttpExchange exchange, int code, String message) throws IOException {
        json(exchange, code, Map.of("error", message == null ? "Requête invalide." : message));
    }

    private static void json(HttpExchange exchange, int code, Object value) throws IOException {
        envoyer(exchange, code, "application/json; charset=utf-8", JSON.writeValueAsBytes(value), null);
    }

    private static void xml(HttpExchange exchange, byte[] body, String fichier) throws IOException {
        envoyer(exchange, 200, XML_TYPE, body, fichier);
    }

    private static void envoyer(HttpExchange exchange, int code, String type, byte[] body, String fichier) throws IOException {
        var headers = exchange.getResponseHeaders();
        headers.set("Content-Type", type);
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Cache-Control", "no-store");
        if (fichier != null) {
            headers.set("Content-Disposition", "attachment; filename=\"" + fichier + "\"");
        }
        exchange.sendResponseHeaders(code, body.length);
        exchange.getResponseBody().write(body);
    }
}
