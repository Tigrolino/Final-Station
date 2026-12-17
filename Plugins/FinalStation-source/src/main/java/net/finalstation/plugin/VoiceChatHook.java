package net.finalstation.plugin;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import org.bukkit.entity.Player;

import java.util.function.Consumer;

/**
 * Simple Voice Chat: counts time spent in a voice chat group and time spent
 * actually talking. Only loaded when the voicechat plugin is installed, so
 * the rest of the plugin works without it.
 */
final class VoiceChatHook implements VoicechatPlugin {
    // Each microphone packet is 20 ms of audio.
    private static final long PACKET_MILLIS = 20;

    private final FinalStationPlugin plugin;
    private volatile VoicechatServerApi server;

    private VoiceChatHook(FinalStationPlugin plugin) {
        this.plugin = plugin;
    }

    static VoiceChatHook register(FinalStationPlugin plugin) {
        BukkitVoicechatService service = plugin.getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) return null;
        VoiceChatHook hook = new VoiceChatHook(plugin);
        service.registerPlugin(hook);
        return hook;
    }

    @Override
    public String getPluginId() {
        return "finalstation";
    }

    @Override
    public void initialize(VoicechatApi api) {
        if (api instanceof VoicechatServerApi s) server = s;
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, e -> server = e.getVoicechat());
        Consumer<MicrophonePacketEvent> onTalk = e -> {
            VoicechatConnection sender = e.getSenderConnection();
            if (sender == null || !(sender.getPlayer().getPlayer() instanceof Player p)) return;
            plugin.counters().of(p.getUniqueId(), p.getName(), plugin.isBedrock(p.getUniqueId()))
                .talkMillis.add(PACKET_MILLIS);
        };
        registration.registerEvent(MicrophonePacketEvent.class, onTalk);
    }

    /** True while the player is connected to voice chat and in a group. */
    boolean inGroup(Player player) {
        VoicechatServerApi api = server;
        if (api == null) return false;
        VoicechatConnection connection = api.getConnectionOf(player.getUniqueId());
        return connection != null && connection.isConnected() && connection.getGroup() != null;
    }
}
