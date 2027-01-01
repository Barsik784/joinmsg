package org.barsik784.joinmsg;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

public class JoinMsg implements ModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("joinmsg");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("joinmsg.json");

    static class Config {
        // Сообщения только вошедшему игроку, каждая строка отдельно
        List<String> toPlayer = List.of(
                "&aПривет, {player}!",
                "&7Сейчас на сервере: &f{online}/{max}",
                "&7Сервер работает: &f{uptime}");
        // Сообщение остальным игрокам; "" = выключено
        String toOthers = "";
        // Интервал объявлений в секундах; 0 = выключено
        int intervalSeconds = 0;
        // Объявления всем, по одному по очереди
        List<String> announcements = List.of(
                "&eНе забывайте сохранять координаты дома!",
                "&bПриятной игры!");
    }

    private static final long STARTED = System.currentTimeMillis();

    private static Config cached = new Config();
    private static FileTime cachedTime;

    private int ticks;
    private int next;
    private long lastSent = System.nanoTime();

    @Override
    public void onInitialize() {
        load(); // создаёт конфиг при первом запуске
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> greet(handler.player, server));
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    // Перечитывается только после изменения файла, перезапуск не нужен
    private static Config load() {
        try {
            if (Files.notExists(FILE)) {
                Files.createDirectories(FILE.getParent());
                Files.writeString(FILE, GSON.toJson(new Config()), StandardCharsets.UTF_8);
            }
            FileTime time = Files.getLastModifiedTime(FILE);
            if (!time.equals(cachedTime)) {
                cachedTime = time;
                cached = new Config(); // на случай ошибки в файле
                Config config = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Config.class);
                if (config != null) cached = config;
            }
        } catch (IOException | RuntimeException e) {
            LOG.error("Ошибка в {}, использую настройки по умолчанию", FILE, e);
        }
        return cached;
    }

    private void tick(MinecraftServer server) {
        if (++ticks % 20 != 0) return; // проверяем примерно раз в секунду
        Config config = load();
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        long now = System.nanoTime();
        // пока сервер пуст или объявления выключены, отсчёт начинается заново
        if (config.intervalSeconds <= 0 || config.announcements == null
                || config.announcements.isEmpty() || players.isEmpty()) {
            lastSent = now;
            return;
        }
        if (now - lastSent < config.intervalSeconds * 1_000_000_000L) return;
        lastSent = now;

        int index = Math.floorMod(next++, config.announcements.size());
        String line = config.announcements.get(index);
        if (line == null) return;
        int max = server.getPlayerList().getMaxPlayers();
        for (ServerPlayer player : players) {
            player.sendSystemMessage(format(line, player.getName().getString(), players.size(), max));
        }
    }

    private static void greet(ServerPlayer player, MinecraftServer server) {
        Config config = load();
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        // в момент входа игрок может ещё не быть в списке
        int online = players.size() + (players.contains(player) ? 0 : 1);
        String name = player.getName().getString();
        int max = server.getPlayerList().getMaxPlayers();

        if (config.toPlayer != null) {
            for (String line : config.toPlayer) {
                if (line != null) player.sendSystemMessage(format(line, name, online, max));
            }
        }
        if (config.toOthers != null && !config.toOthers.isEmpty()) {
            Component message = format(config.toOthers, name, online, max);
            for (ServerPlayer other : players) {
                if (other != player) other.sendSystemMessage(message);
            }
        }
    }

    // Время с запуска сервера, например "1 д 2 ч 5 мин"
    private static String uptime() {
        long minutes = (System.currentTimeMillis() - STARTED) / 60_000;
        long days = minutes / 1440;
        long hours = minutes / 60 % 24;
        String result = (minutes % 60) + " мин";
        if (days > 0 || hours > 0) result = hours + " ч " + result;
        if (days > 0) result = days + " д " + result;
        return result;
    }

    private static Component format(String text, String name, int online, int max) {
        return Component.literal(text
                .replaceAll("&([0-9a-fk-or])", "§$1")
                .replace("{player}", name)
                .replace("{uptime}", uptime())
                .replace("{online}", String.valueOf(online))
                .replace("{max}", String.valueOf(max)));
    }
}
