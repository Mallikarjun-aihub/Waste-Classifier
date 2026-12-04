package com.wasteclassifier;

import ai.djl.modality.Classifications;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

public class WebApp {

    private static final int DEFAULT_PORT = 8080;
    private static final int MAX_UPLOAD_BYTES = 20 * 1024 * 1024;
    private static final String[] SAMPLE_CLASSES = {
        "cardboard", "glass", "metal", "paper", "plastic", "trash"
    };

    private static final Map<String, String> BIN_TIPS = new HashMap<String, String>();
    static {
        BIN_TIPS.put("cardboard", "Flatten it and put it in the paper/cardboard recycling bin.");
        BIN_TIPS.put("glass", "Rinse it and put it in the glass recycling bin.");
        BIN_TIPS.put("metal", "Rinse it and put it in the metal/dry recyclable bin.");
        BIN_TIPS.put("paper", "Keep it dry and put it in the paper recycling bin.");
        BIN_TIPS.put("plastic", "Rinse it and put it in the plastic recycling bin.");
        BIN_TIPS.put("trash", "Not recyclable. Put it in the general waste bin.");
    }

    private static class SampleItem {
        final String id;
        final String label;
        final Path path;

        SampleItem(String id, String label, Path path) {
            this.id = id;
            this.label = label;
            this.path = path;
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("Loading Smart Waste Classifier model...");
        final WasteClassifier classifier = new WasteClassifier(Paths.get("models"));
        final Object predictLock = new Object();
        final Map<String, SampleItem> samples = discoverSamples();

        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            @Override
            public void run() {
                classifier.close();
            }
        }));

        int preferredPort = resolvePort(DEFAULT_PORT);
        HttpServer server = startServer(preferredPort);
        int port = server.getAddress().getPort();
        String url = "http://localhost:" + port;

        server.createContext("/", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                    sendText(exchange, 405, "Method Not Allowed");
                    return;
                }
                byte[] html = loadResource("/web/index.html");
                if (html == null) {
                    sendText(exchange, 404, "index.html not found");
                    return;
                }
                sendBytes(exchange, 200, "text/html; charset=UTF-8", html);
            }
        });

        server.createContext("/api/samples", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                    sendText(exchange, 405, "Method Not Allowed");
                    return;
                }
                StringBuilder json = new StringBuilder("[");
                boolean first = true;
                for (SampleItem item : samples.values()) {
                    if (!first) json.append(',');
                    first = false;
                    json.append("{\"id\":\"").append(escapeJson(item.id)).append('"')
                        .append(",\"label\":\"").append(escapeJson(item.label)).append('"')
                        .append(",\"filename\":\"").append(escapeJson(item.path.getFileName().toString())).append('"')
                        .append('}');
                }
                json.append(']');
                sendBytes(exchange, 200, "application/json; charset=UTF-8",
                        json.toString().getBytes(StandardCharsets.UTF_8));
            }
        });

        server.createContext("/api/sample-image", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                    sendText(exchange, 405, "Method Not Allowed");
                    return;
                }
                String id = queryParam(exchange.getRequestURI().getRawQuery(), "id");
                SampleItem item = id == null ? null : samples.get(id);
                if (item == null || !Files.isRegularFile(item.path)) {
                    sendText(exchange, 404, "Sample not found");
                    return;
                }
                byte[] bytes = Files.readAllBytes(item.path);
                String name = item.path.getFileName().toString().toLowerCase(Locale.ROOT);
                String mime = name.endsWith(".png") ? "image/png" : "image/jpeg";
                sendBytes(exchange, 200, mime, bytes);
            }
        });

        server.createContext("/api/predict", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                    sendText(exchange, 405, "Method Not Allowed");
                    return;
                }
                byte[] body = readBody(exchange.getRequestBody(), MAX_UPLOAD_BYTES);
                if (body == null) {
                    sendText(exchange, 413, "Image too large (max 20 MB)");
                    return;
                }
                if (body.length == 0) {
                    sendText(exchange, 400, "Empty image payload");
                    return;
                }

                Path tempFile = Files.createTempFile("waste-upload-", ".img");
                try {
                    Files.write(tempFile, body);
                    Classifications result;
                    synchronized (predictLock) {
                        result = classifier.classify(tempFile);
                    }
                    String json = toPredictionJson(result);
                    sendBytes(exchange, 200, "application/json; charset=UTF-8",
                            json.getBytes(StandardCharsets.UTF_8));
                } catch (Exception e) {
                    e.printStackTrace();
                    sendText(exchange, 500, "Classification failed: " + e.getMessage());
                } finally {
                    Files.deleteIfExists(tempFile);
                }
            }
        });

        server.setExecutor(Executors.newFixedThreadPool(4));
        server.start();

        System.out.println("====================================================");
        System.out.println("Smart Waste Classifier Web UI is running!");
        System.out.println("Open in your browser: " + url);
        System.out.println("Press Ctrl+C in this window to stop the server.");
        System.out.println("====================================================");

        tryOpenBrowser(url);
    }

    private static int resolvePort(int fallbackPort) {
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.trim().isEmpty()) {
            try {
                return Integer.parseInt(envPort.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallbackPort;
    }

    private static HttpServer startServer(int preferredPort) throws IOException {
        try {
            return HttpServer.create(new InetSocketAddress("0.0.0.0", preferredPort), 0);
        } catch (BindException e) {
            return HttpServer.create(new InetSocketAddress("0.0.0.0", 0), 0);
        }
    }

    private static Map<String, SampleItem> discoverSamples() {
        Map<String, SampleItem> map = new LinkedHashMap<String, SampleItem>();
        Path testImg = Paths.get("test.jpg");
        if (Files.isRegularFile(testImg)) {
            map.put("test", new SampleItem("test", "test.jpg", testImg));
        }

        Path datasetDir = Paths.get("dataset", "dataset-resized");
        for (String cls : SAMPLE_CLASSES) {
            Path classDir = datasetDir.resolve(cls);
            if (!Files.isDirectory(classDir)) {
                continue;
            }
            try (Stream<Path> files = Files.list(classDir)) {
                Path first = files
                        .filter(Files::isRegularFile)
                        .filter(p -> {
                            String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                            return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png");
                        })
                        .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                        .findFirst()
                        .orElse(null);
                if (first != null) {
                    map.put(cls, new SampleItem(cls, cls, first));
                }
            } catch (IOException ignored) {
            }
        }
        return map;
    }

    private static String toPredictionJson(Classifications result) {
        Classifications.Classification best = result.best();
        List<Classifications.Classification> all = new ArrayList<Classifications.Classification>(result.items());
        all.sort(new Comparator<Classifications.Classification>() {
            @Override
            public int compare(Classifications.Classification a, Classifications.Classification b) {
                return Double.compare(b.getProbability(), a.getProbability());
            }
        });

        String bestClass = best.getClassName();
        String tip = BIN_TIPS.getOrDefault(bestClass, "Follow your local recycling guidelines.");

        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"bestClass\":\"").append(escapeJson(bestClass)).append("\",");
        sb.append("\"confidence\":").append(String.format(Locale.US, "%.6f", best.getProbability())).append(',');
        sb.append("\"binTip\":\"").append(escapeJson(tip)).append("\",");
        sb.append("\"allPredictions\":[");
        for (int i = 0; i < all.size(); i++) {
            Classifications.Classification c = all.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"className\":\"").append(escapeJson(c.getClassName())).append("\",")
              .append("\"probability\":").append(String.format(Locale.US, "%.6f", c.getProbability())).append('}');
        }
        sb.append("]}");
        return sb.toString();
    }

    private static byte[] loadResource(String resourcePath) throws IOException {
        try (InputStream is = WebApp.class.getResourceAsStream(resourcePath)) {
            if (is == null) return null;
            return is.readAllBytes();
        }
    }

    private static byte[] readBody(InputStream is, int maxBytes) throws IOException {
        byte[] buffer = new byte[8192];
        int total = 0;
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int read;
        while ((read = is.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                return null;
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static String queryParam(String rawQuery, String key) {
        if (rawQuery == null || rawQuery.isEmpty()) return null;
        for (String pair : rawQuery.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                String k = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                if (key.equals(k)) {
                    return URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                }
            }
        }
        return null;
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    private static void sendText(HttpExchange exchange, int status, String text) throws IOException {
        sendBytes(exchange, status, "text/plain; charset=UTF-8", text.getBytes(StandardCharsets.UTF_8));
    }

    private static void sendBytes(HttpExchange exchange, int status, String contentType, byte[] bytes)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void tryOpenBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            }
        } catch (Exception ignored) {
        }
    }
}
