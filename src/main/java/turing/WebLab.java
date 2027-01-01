package turing;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static turing.Engine.*;

/** Loopback only. Stateless requests keep tabs and rewinds independent. */
final class WebLab {
    private WebLab() {}
    private static volatile long lastUse;
    static void launch() throws IOException {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 8);
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        String root = "/" + UUID.randomUUID() + "/";
        server.createContext(root, x -> {
            lastUse = System.nanoTime();
            try (x) {
                if (!origin.equals("http://" + x.getRequestHeaders().getFirst("Host"))) {
                    x.sendResponseHeaders(403, -1); return;
                }
                String name = x.getRequestURI().getPath().substring(root.length());
                if ("POST".equals(x.getRequestMethod()) && Set.of("trace","search","cpu","ping").contains(name)
                        && origin.equals(x.getRequestHeaders().getFirst("Origin"))
                        && "1".equals(x.getRequestHeaders().getFirst("X-Lab"))) {
                    try {
                        byte[] data = x.getRequestBody().readNBytes(1048577);
                        if (data.length > 1048576) throw new IllegalArgumentException("1 MiB");
                        String result = name.equals("ping") ? "{}" : compute(name, new String(data, UTF_8));
                        send(x, 200, "application/json", result.getBytes(UTF_8));
                    } catch (RuntimeException ex) {
                        send(x, 400, "text/plain", String.valueOf(ex.getMessage()).getBytes(UTF_8));
                    }
                    return;
                }
                if (name.isEmpty()) name = "index.html";
                if (!name.matches("index[.]html|lab[.]css|[a-z0-9-]+[.]woff2")) {
                    x.sendResponseHeaders(404, -1); return;
                }
                try (var stream = WebLab.class.getResourceAsStream("/lab/" + name)) {
                    if (stream == null) { x.sendResponseHeaders(404,-1); return; }
                    send(x,200,name.endsWith("html") ? "text/html" : name.endsWith("css") ? "text/css" : "font/woff2",
                            stream.readAllBytes());
                }
            }
        });
        lastUse = System.nanoTime();
        server.start();
        var idle = Executors.newSingleThreadScheduledExecutor();
        idle.scheduleAtFixedRate(() -> {
            if (System.nanoTime() - lastUse > TimeUnit.MINUTES.toNanos(5)) {
                server.stop(0); idle.shutdown();
            }
        }, 1, 1, TimeUnit.MINUTES);
        URI page = URI.create(origin + root);
        System.out.println("Turing Engine | " + page + "\nCtrl+C para encerrar / Ctrl+C to stop");
        if (Boolean.getBoolean("java.awt.headless")) return;
        try {
            if (System.getProperty("os.name").startsWith("Windows"))
                new ProcessBuilder("rundll32.exe", "url.dll,FileProtocolHandler", page.toString()).start();
            else if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(page);
        } catch (IOException | UnsupportedOperationException ignored) {
            System.out.println("Open the local URL above in your browser.");
        }
    }

    private static void send(HttpExchange x,int code,String type,byte[] bytes) throws IOException {
        var h = x.getResponseHeaders();
        h.set("Content-Type", type + "; charset=utf-8");
        h.set("Cache-Control","no-store");
        h.set("Referrer-Policy","no-referrer");
        h.set("Content-Security-Policy","default-src 'self'; script-src 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src data:; frame-ancestors 'none'; base-uri 'none'");
        x.sendResponseHeaders(code,bytes.length);
        x.getResponseBody().write(bytes);
    }

    static String compute(String action, String body) {
        String[] fields = body.split("\n", 4);
        if (fields.length != 4) throw new IllegalArgumentException("Invalid request");
        int limit = Integer.parseInt(fields[0]);
        String input = fields[1];
        if (limit < 1 || limit > 100000 || input.length() > 256) throw new IllegalArgumentException("Input / limit");
        var lines = fields[3].lines().toList();
        if (lines.size() > 262) throw new IllegalArgumentException("256 rules");
        var def = ProgramParser.parse(lines);
        if (def.tapes() > 8) throw new IllegalArgumentException("Maximum 8 tapes");
        if (action.equals("search")) {
            var r = Engine.search(def,input,new SearchOptions(Math.min(limit,6000), 6000, 20000));
            return """
                {"status":"%s","reason":"%s","expanded":%d,"discovered":%d,"peak":%d,"path":%s}
                """.formatted(r.status(),r.reason(),r.expanded(),r.discovered(),r.peakFrontier(),r.path());
        }
        if (action.equals("cpu")) {
            var r = ModelComparison.increment(def,input,limit);
            if (!r.turingOutput().matches("[01]*")) throw new IllegalArgumentException("Binary increment only");
            return """
                {"steps":%d,"instructions":%d,"tm":"%s","cpu":"%s","a":"%s","b":"%d","verdict":"%s"}
                """.formatted(r.turingSteps(),r.instructions(),r.turingStatus(),r.storedStatus(),
                    r.turingOutput(),r.storedOutput(),r.verdict());
        }
        var machine = new Machine(def,input,0);
        String[] choices = fields[2].split(",");
        var trace = new StringJoiner(",", "[", "]");
        while (machine.steps() < limit && machine.status() == Status.RUNNING) {
            int i = (int) machine.steps();
            int choice = i < choices.length && !choices[i].isEmpty() ? Integer.parseInt(choices[i]) : 0;
            machine.step(choice);
            machine.lastTransition().ifPresent(t -> trace.add("[" + t.choice() + "," + String.join(",", t.headsAfter().stream().map(String::valueOf).toList()) + "]"));
        }
        return "{\"trace\":" + trace + ",\"status\":\"" +
                (machine.status() == Status.RUNNING ? Status.LIMIT : machine.status()) + "\"}";
    }
}
