package github.scarsz.discordsrv.util;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;

public final class DiscordUtil {
    public static void sendMessage(TextChannel channel, String text) {
        DiscordSRV.sends.incrementAndGet();
        if (DiscordSRV.fail) throw new IllegalStateException("Test transport failure");
        DiscordSRV.getPlugin().getLogger().info("STUB accepted cryptic message (no network)");
    }
}
