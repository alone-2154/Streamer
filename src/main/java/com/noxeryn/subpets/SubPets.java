package com.noxeryn.subpets;

import com.sun.net.httpserver.HttpServer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;

public class SubPets implements ModInitializer {
    private static final int PORT = 8765;
    private static final ConcurrentLinkedQueue<String> QUEUE = new ConcurrentLinkedQueue<>();
    private int cooldown = 0;

    @Override
    public void onInitialize() {
        startHttp();
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    // http://127.0.0.1:8765/sub?name=Ahmed  (local machine only)
    private void startHttp() {
        try {
            HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
            http.createContext("/sub", ex -> {
                // block requests coming from web pages
                String site = ex.getRequestHeaders().getFirst("Sec-Fetch-Site");
                String query = ex.getRequestURI().getRawQuery();
                boolean ok = (site == null || site.equals("none"))
                        && query != null && query.startsWith("name=") && QUEUE.size() < 500;
                if (ok) {
                    String name = clean(query.substring(5));
                    ok = !name.isEmpty();
                    if (ok) QUEUE.add(name);
                }
                byte[] body = (ok ? "OK" : "ERROR").getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(ok ? 200 : 400, body.length);
                ex.getResponseBody().write(body);
                ex.close();
            });
            http.start();
        } catch (IOException e) {
            System.err.println("[SubPets] Port " + PORT + " unavailable: " + e.getMessage());
        }
    }

    private static String clean(String raw) {
        String s;
        try {
            s = URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            s = raw;
        }
        s = s.replaceAll("[\\p{Cntrl}§]", "").trim();
        if (s.startsWith("@")) s = s.substring(1);
        return s.length() > 32 ? s.substring(0, 32) : s;
    }

    // one pet per second, only while a player is in the world
    private void tick(MinecraftServer server) {
        if (cooldown > 0) { cooldown--; return; }
        if (server.getPlayerList().getPlayers().isEmpty()) return;
        String name = QUEUE.poll();
        if (name == null) return;
        cooldown = 20;

        UUID id = server.getPlayerList().getPlayers().get(0).getUUID();
        String owner = "[I;" + (int) (id.getMostSignificantBits() >> 32) + "," + (int) id.getMostSignificantBits()
                + "," + (int) (id.getLeastSignificantBits() >> 32) + "," + (int) id.getLeastSignificantBits() + "]";
        String type = ThreadLocalRandom.current().nextBoolean() ? "minecraft:wolf" : "minecraft:cat";
        String safe = name.replace("\\", "\\\\").replace("\"", "\\\"");

        run(server, "execute at " + id + " run summon " + type + " ~ ~ ~ {Age:-24000,AgeLocked:1b,Owner:" + owner
                + ",CustomName:\"" + safe + "\",CustomNameVisible:1b}");
        run(server, "title " + id + " actionbar {text:\"New subscriber: " + safe + "\",color:\"gold\"}");
    }

    private static void run(MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withSuppressedOutput(), command);
    }
}
