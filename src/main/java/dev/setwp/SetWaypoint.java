package dev.setwp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

public class SetWaypoint implements ClientModInitializer {
    record Waypoint(int x, int y, int z, String dim) {}

    private static final int MAX_ON_SCREEN = 8;
    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
    private static final int[] COLORS = {0xFFFF5555, 0xFFFFAA00, 0xFFFFFF55, 0xFF55FF55,
            0xFF55FFFF, 0xFF7799FF, 0xFFFF55FF, 0xFFFFFFFF};

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Path file = FabricLoader.getInstance().getConfigDir().resolve("setwp.json");
    private Map<String, LinkedHashMap<String, Waypoint>> data = new LinkedHashMap<>();

    @Override
    public void onInitializeClient() {
        load();

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> {
            dispatcher.register(ClientCommands.literal("set")
                    .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                            .executes(c -> set(c.getSource(), StringArgumentType.getString(c, "name")))));

            dispatcher.register(ClientCommands.literal("wp")
                    .executes(c -> list(c.getSource()))
                    .then(ClientCommands.literal("list").executes(c -> list(c.getSource())))
                    .then(ClientCommands.literal("del")
                            .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                                    .suggests((c, builder) -> {
                                        current().keySet().stream()
                                                .filter(n -> n.startsWith(builder.getRemaining()))
                                                .forEach(builder::suggest);
                                        return builder.buildFuture();
                                    })
                                    .executes(c -> delete(c.getSource(), StringArgumentType.getString(c, "name"))))));
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("setwp", "list"), this::draw);
    }

    private int set(FabricClientCommandSource source, String name) {
        var player = source.getPlayer();
        var wp = new Waypoint((int) Math.floor(player.getX()), (int) Math.floor(player.getY()),
                (int) Math.floor(player.getZ()), source.getLevel().dimension().identifier().toString());
        current().put(name, wp);
        save(source);
        source.sendFeedback(Component.literal("บันทึก " + name + " ที่ " + wp.x() + " " + wp.y() + " " + wp.z()));
        return 1;
    }

    private int list(FabricClientCommandSource source) {
        var points = current();
        if (points.isEmpty()) {
            source.sendFeedback(Component.literal("ยังไม่มี waypoint ใช้ /set <ชื่อ>"));
        }
        points.forEach((name, wp) -> source.sendFeedback(Component.literal(
                name + " : " + wp.x() + " " + wp.y() + " " + wp.z() + " (" + wp.dim().replace("minecraft:", "") + ")")));
        return 1;
    }

    private int delete(FabricClientCommandSource source, String name) {
        if (current().remove(name) == null) {
            source.sendError(Component.literal("ไม่พบ waypoint ชื่อ " + name));
            return 0;
        }
        save(source);
        source.sendFeedback(Component.literal("ลบ " + name + " แล้ว"));
        return 1;
    }

    /** Waypoints are kept separately for each world or server. */
    private String worldKey() {
        Minecraft mc = Minecraft.getInstance();
        var local = mc.getSingleplayerServer();
        if (local != null) {
            return "world:" + local.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
        }
        var server = mc.getCurrentServer();
        return server != null ? "server:" + server.ip : "other";
    }

    private Map<String, Waypoint> current() {
        return data.computeIfAbsent(worldKey(), k -> new LinkedHashMap<>());
    }

    private void draw(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || mc.level == null || mc.gui.hud.isHidden()) return;
        var points = data.get(worldKey());
        if (points == null || points.isEmpty()) return;

        String dim = mc.level.dimension().identifier().toString();
        var visible = points.entrySet().stream()
                .filter(e -> e.getValue().dim().equals(dim))
                .sorted(Comparator.comparingDouble(e -> distance(e.getValue())))
                .limit(MAX_ON_SCREEN)
                .toList();

        int y = 6;
        for (var entry : visible) {
            Waypoint wp = entry.getValue();
            double dx = wp.x() + 0.5 - player.getX();
            double dz = wp.z() + 0.5 - player.getZ();
            double turn = Math.toDegrees(Math.atan2(-dx, dz)) - player.getYRot();
            int arrow = (int) Math.floor(Math.floorMod(Math.round(turn + 22.5), 360L) / 45.0);
            String line = ARROWS[arrow] + " " + entry.getKey() + "  " + Math.round(distance(wp)) + "m  ["
                    + wp.x() + ", " + wp.y() + ", " + wp.z() + "]";
            int color = COLORS[Math.floorMod(entry.getKey().hashCode(), COLORS.length)];
            graphics.text(mc.font, line, 6, y, color);
            y += 11;
        }
    }

    private double distance(Waypoint wp) {
        var p = Minecraft.getInstance().player;
        double dx = wp.x() + 0.5 - p.getX(), dy = wp.y() - p.getY(), dz = wp.z() + 0.5 - p.getZ();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            var type = new TypeToken<LinkedHashMap<String, LinkedHashMap<String, Waypoint>>>() {}.getType();
            Map<String, LinkedHashMap<String, Waypoint>> loaded =
                    gson.fromJson(Files.readString(file, StandardCharsets.UTF_8), type);
            if (loaded != null) data = loaded;
        } catch (Exception e) {
            // keep the unreadable file so it is not overwritten by the next save
            try {
                Files.move(file, file.resolveSibling("setwp.json.bak"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
            }
        }
    }

    private void save(FabricClientCommandSource source) {
        try {
            Files.writeString(file, gson.toJson(data), StandardCharsets.UTF_8);
        } catch (IOException e) {
            source.sendError(Component.literal("บันทึกไฟล์ไม่สำเร็จ: " + e.getMessage()));
        }
    }
}
