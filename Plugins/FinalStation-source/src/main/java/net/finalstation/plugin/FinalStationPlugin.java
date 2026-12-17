package net.finalstation.plugin;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Final Station: sends activity (playtime, chat messages, deaths, mob kills,
 * blocks, Simple Voice Chat group and talk time) to the Discord bot once a
 * minute, and keeps the whitelist in sync with the SMP members on Discord.
 */
public final class FinalStationPlugin extends JavaPlugin implements Listener {
    private static final int MAX_PENDING = 120; // keep up to two hours of reports while the bot is down

    private final Counters counters = new Counters();
    private final Map<UUID, Long> lastCredit = new ConcurrentHashMap<>();
    private final Map<UUID, long[]> remainders = new ConcurrentHashMap<>(); // play s, group s, talk ms
    private final Deque<JsonObject> pending = new ArrayDeque<>();
    private final ExecutorService sender = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "FinalStation-sender");
        t.setDaemon(true);
        return t;
    });
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private Whitelist whitelist;
    private VoiceChatHook voice;
    private String botUrl;
    private String key;
    private String bedrockPrefix;
    private int intervalSeconds;
    private volatile Instant lastSuccess;
    private volatile String lastError = "not sent yet";

    @Override
    public void onEnable() {
        saveDefaultConfig();
        readConfig();
        whitelist = new Whitelist(getDataFolder().toPath().resolve("whitelist-cache.json"));
        whitelist.load();
        getServer().getPluginManager().registerEvents(this, this);
        if (getServer().getPluginManager().getPlugin("voicechat") != null) {
            try {
                voice = VoiceChatHook.register(this);
            } catch (Throwable t) {
                getLogger().warning("Simple Voice Chat found but couldn't hook into it: " + t.getMessage());
            }
        }
        getLogger().info(voice != null ? "Simple Voice Chat found: counting group and talk time." : "Simple Voice Chat not found: voice time won't be counted.");
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) lastCredit.put(p.getUniqueId(), now);
        long ticks = intervalSeconds * 20L;
        Bukkit.getScheduler().runTaskTimer(this, this::collect, ticks, ticks);
        // Ask for the whitelist right away instead of waiting a minute.
        sender.submit(this::fetchWhitelist);
    }

    @Override
    public void onDisable() {
        // Count the last stretch for everyone online, then send it.
        for (Player p : Bukkit.getOnlinePlayers()) credit(p);
        queueSnapshot(List.of());
        sender.submit(this::flush);
        sender.shutdown();
        try {
            sender.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private void readConfig() {
        reloadConfig();
        botUrl = getConfig().getString("bot-url", "").replaceAll("/+$", "");
        key = getConfig().getString("key", "").trim();
        bedrockPrefix = getConfig().getString("bedrock-prefix", ".");
        intervalSeconds = Math.max(30, Math.min(300, getConfig().getInt("report-every-seconds", 60)));
        if (key.isEmpty()) getLogger().warning("No key in config.yml yet. Make one on the panel: Settings -> Minecraft.");
    }

    Counters counters() {
        return counters;
    }

    /** Floodgate gives Bedrock players UUIDs that start with zeros. */
    boolean isBedrock(UUID uuid) {
        return uuid.getMostSignificantBits() == 0;
    }

    private Counters.Player stats(Player p) {
        return counters.of(p.getUniqueId(), p.getName(), isBedrock(p.getUniqueId()));
    }

    // ---------- whitelist ----------
    @EventHandler(priority = EventPriority.HIGH)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        UUID uuid = event.getUniqueId();
        if (whitelist.allows(uuid, event.getName(), isBedrock(uuid), bedrockPrefix)) return;
        if (Bukkit.getOfflinePlayer(uuid).isOp()) return;
        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_WHITELIST, Component.text(whitelist.kickMessage()));
    }

    private void recheckOnlinePlayers() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isOp() || whitelist.allows(p.getUniqueId(), p.getName(), isBedrock(p.getUniqueId()), bedrockPrefix)) continue;
            p.kick(Component.text(whitelist.kickMessage()));
        }
    }

    // ---------- activity ----------
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        lastCredit.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        credit(e.getPlayer());
        lastCredit.remove(e.getPlayer().getUniqueId());
    }

    // Only counted, never read or stored.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        stats(e.getPlayer()).messages.increment();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        stats(e.getEntity()).deaths.increment();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(EntityDeathEvent e) {
        if (e.getEntity() instanceof Player) return;
        Player killer = e.getEntity().getKiller();
        if (killer != null) stats(killer).mobKills.increment();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        stats(e.getPlayer()).blocksPlaced.increment();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        stats(e.getPlayer()).blocksBroken.increment();
    }

    /** Adds the time since the last credit to the player's playtime (and group time). */
    private void credit(Player p) {
        long now = System.currentTimeMillis();
        Long since = lastCredit.put(p.getUniqueId(), now);
        if (since == null) return;
        long seconds = Math.max(0, (now - since) / 1000);
        Counters.Player s = stats(p);
        s.playSeconds.add(seconds);
        if (voice != null && voice.inGroup(p)) s.voiceGroupSeconds.add(seconds);
    }

    /** Runs on the main thread every interval: count time, then send in the background. */
    private void collect() {
        List<Player> online = List.copyOf(Bukkit.getOnlinePlayers());
        for (Player p : online) credit(p);
        queueSnapshot(online);
        sender.submit(this::flush);
    }

    private void queueSnapshot(List<Player> online) {
        JsonObject report = new JsonObject();
        report.addProperty("batchId", UUID.randomUUID().toString());
        report.addProperty("intervalSeconds", intervalSeconds);
        JsonObject server = new JsonObject();
        server.addProperty("version", Bukkit.getMinecraftVersion());
        server.addProperty("maxPlayers", Bukkit.getMaxPlayers());
        server.addProperty("tps", Math.round(Bukkit.getTPS()[0] * 10) / 10.0);
        server.addProperty("voiceChat", voice != null);
        report.add("server", server);

        JsonArray onlineJson = new JsonArray();
        for (Player p : online) {
            JsonObject o = new JsonObject();
            o.addProperty("uuid", p.getUniqueId().toString());
            o.addProperty("name", p.getName());
            o.addProperty("bedrock", isBedrock(p.getUniqueId()));
            onlineJson.add(o);
        }
        report.add("online", onlineJson);

        JsonArray stats = new JsonArray();
        for (Map.Entry<UUID, Counters.Player> e : counters.takeAll().entrySet()) {
            Counters.Player c = e.getValue();
            // Whole minutes are sent; the leftover seconds wait for the next report.
            long[] rest = remainders.computeIfAbsent(e.getKey(), u -> new long[3]);
            long play = c.playSeconds.sum() + rest[0];
            long group = c.voiceGroupSeconds.sum() + rest[1];
            long talk = c.talkMillis.sum() + rest[2];
            rest[0] = play % 60;
            rest[1] = group % 60;
            rest[2] = talk % 1000;
            JsonObject s = new JsonObject();
            s.addProperty("uuid", e.getKey().toString());
            s.addProperty("name", c.name);
            s.addProperty("bedrock", c.bedrock);
            s.addProperty("playMinutes", play / 60);
            s.addProperty("messages", c.messages.sum());
            s.addProperty("voiceGroupMinutes", group / 60);
            s.addProperty("talkSeconds", talk / 1000);
            s.addProperty("deaths", c.deaths.sum());
            s.addProperty("mobKills", c.mobKills.sum());
            s.addProperty("blocksPlaced", c.blocksPlaced.sum());
            s.addProperty("blocksBroken", c.blocksBroken.sum());
            stats.add(s);
        }
        report.add("stats", stats);
        synchronized (pending) {
            pending.addLast(report);
            while (pending.size() > MAX_PENDING) pending.removeFirst();
        }
    }

    // ---------- talking to the bot (background thread) ----------
    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(botUrl + path))
            .timeout(Duration.ofSeconds(15))
            .header("Authorization", "Bearer " + key)
            .header("Content-Type", "application/json")
            .header("User-Agent", "FinalStation-plugin/" + getPluginMeta().getVersion());
    }

    /** Sends waiting reports oldest first; stops at the first failure and retries next time. */
    private void flush() {
        if (key.isEmpty() || botUrl.isEmpty()) return;
        while (true) {
            JsonObject next;
            synchronized (pending) {
                next = pending.peekFirst();
            }
            if (next == null) return;
            try {
                HttpResponse<String> res = http.send(
                    request("/api/plugin/report").POST(HttpRequest.BodyPublishers.ofString(next.toString())).build(),
                    HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() == 401) {
                    lastError = "the bot rejected the key";
                    return;
                }
                int status = res.statusCode();
                if (status / 100 == 4 && status != 408 && status != 429) {
                    // The bot will never accept this report; drop it so newer reports can still go through.
                    synchronized (pending) {
                        pending.pollFirst();
                    }
                    lastError = "the bot rejected a report (" + status + ")";
                    getLogger().warning("Dropped a report the bot rejected with " + status + ".");
                    continue;
                }
                if (status / 100 != 2) {
                    lastError = "the bot answered " + status;
                    return;
                }
                synchronized (pending) {
                    pending.pollFirst();
                }
                lastSuccess = Instant.now();
                lastError = null;
                JsonObject body = JsonParser.parseString(res.body()).getAsJsonObject();
                if (body.has("whitelist")) applyWhitelist(body.getAsJsonObject("whitelist"));
            } catch (Exception e) {
                lastError = e.getClass().getSimpleName() + (e.getMessage() != null ? ": " + e.getMessage() : "");
                return;
            }
        }
    }

    private void fetchWhitelist() {
        if (key.isEmpty() || botUrl.isEmpty()) return;
        try {
            HttpResponse<String> res = http.send(request("/api/plugin/whitelist").GET().build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 == 2) applyWhitelist(JsonParser.parseString(res.body()).getAsJsonObject());
            else lastError = res.statusCode() == 401 ? "the bot rejected the key" : "the bot answered " + res.statusCode();
        } catch (Exception e) {
            lastError = e.getClass().getSimpleName() + (e.getMessage() != null ? ": " + e.getMessage() : "");
        }
    }

    private void applyWhitelist(JsonObject json) {
        if (!whitelist.update(json)) {
            getLogger().warning("The bot sent an empty whitelist while enforcing it; keeping the previous list.");
            return;
        }
        if (isEnabled() && whitelist.enforcing()) Bukkit.getScheduler().runTask(this, this::recheckOnlinePlayers);
    }

    // ---------- /fstation ----------
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            readConfig();
            this.sender.submit(this::fetchWhitelist);
            sender.sendMessage(Component.text("Final Station: config reloaded.", NamedTextColor.GREEN));
            return true;
        }
        int waiting;
        synchronized (pending) {
            waiting = pending.size();
        }
        sender.sendMessage(Component.text("Final Station", NamedTextColor.GOLD));
        sender.sendMessage(Component.text(" Bot: " + (lastSuccess != null && lastError == null
            ? "connected, last report " + Duration.between(lastSuccess, Instant.now()).toSeconds() + "s ago"
            : "not connected (" + lastError + ")"), lastError == null ? NamedTextColor.GREEN : NamedTextColor.RED));
        sender.sendMessage(Component.text(" Waiting to send: " + waiting + " report(s)"));
        sender.sendMessage(Component.text(" Whitelist: " + (whitelist.enforcing() ? "on, " + whitelist.size() + " players" : "off")));
        sender.sendMessage(Component.text(" Simple Voice Chat: " + (voice != null ? "counting group and talk time" : "not installed")));
        return true;
    }
}
