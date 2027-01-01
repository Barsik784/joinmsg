package org.barsik784.joinmsg;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.api.ModInitializer;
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
import java.util.List;

public class JoinMsg implements ModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("joinmsg");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("joinmsg.json");

    static class Config {
        // Сообщения только вошедшему игроку, каждая строка отдельно
        List<String> toPlayer = List.of(
                "&aПривет, {player}!",
                "&7Сейчас на сервере: &f{online}/{max}");
        // Сообщение остальным игрокам; "" = выключено
        String toOthers = "";
    }

    @Override
    public void onInitialize() {
        load(); // создаёт конфиг при первом запуске
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> greet(handler.player, server));
    }

    // Читается при каждом входе, поэтому правки применяются без перезапуска
    private static Config load() {
        try {
            if (Files.notExists(FILE)) {
                Files.createDirectories(FILE.getParent());
                Files.writeString(FILE, GSON.toJson(new Config()), StandardCharsets.UTF_8);
            }
            Config config = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Config.class);
            if (config != null) return config;
        } catch (IOException | RuntimeException e) {
            LOG.error("Ошибка в {}, использую настройки по умолчанию", FILE, e);
        }
        return new Config();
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

    private static Component format(String text, String name, int online, int max) {
        return Component.literal(text
                .replaceAll("&([0-9a-fk-or])", "§$1")
                .replace("{player}", name)
                .replace("{online}", String.valueOf(online))
                .replace("{max}", String.valueOf(max)));
    }
}
