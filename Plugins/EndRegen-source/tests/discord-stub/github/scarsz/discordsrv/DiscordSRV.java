package github.scarsz.discordsrv;

import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;

import org.bukkit.plugin.java.JavaPlugin;

public final class DiscordSRV extends JavaPlugin {
    private static DiscordSRV instance;
    public static volatile boolean fail;
    public static final java.util.concurrent.atomic.AtomicInteger sends =
            new java.util.concurrent.atomic.AtomicInteger();

    @Override
    public void onEnable() {
        instance = this;
    }

    public static DiscordSRV getPlugin() {
        return instance;
    }

    public TextChannel getMainTextChannel() {
        return new TextChannel();
    }

    public TextChannel getDestinationTextChannelForGameChannelName(String name) {
        return getMainTextChannel();
    }
}
