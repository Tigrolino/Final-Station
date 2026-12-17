package com.finalstation.checks;

import com.mojang.authlib.GameProfile;

import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import org.bukkit.*;
import org.bukkit.craftbukkit.*;
import org.bukkit.damage.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public final class PlanChecks extends JavaPlugin {
    void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        getLogger().info("PASS " + message);
    }

    @Override
    public void onEnable() {
        Bukkit.getScheduler()
                .runTaskLater(
                        this,
                        () -> {
                            try {
                                checks();
                                new EndChecks(this).start();
                            } catch (Throwable e) {
                                getLogger().log(java.util.logging.Level.SEVERE, "FAIL", e);
                                Bukkit.shutdown();
                            }
                        },
                        20);
    }

    void checks() throws Exception {
        var world = Bukkit.getWorlds().getFirst();
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        String texture =
                Base64.getEncoder()
                        .encodeToString(
                                ("{\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net/texture/"
                                                + "a".repeat(64)
                                                + "\"}}}")
                                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var profile =
                new GameProfile(
                        UUID.randomUUID(),
                        "HeadTest",
                        new com.mojang.authlib.properties.PropertyMap(
                                com.google.common.collect.ImmutableMultimap.of(
                                        "textures",
                                        new com.mojang.authlib.properties.Property(
                                                "textures", texture))));
        var fake =
                new ServerPlayer(
                        server,
                        ((CraftWorld) world).getHandle(),
                        profile,
                        ClientInformation.createDefault());
        fake.connection =
                new ServerGamePacketListenerImpl(
                        server,
                        new Connection(PacketFlow.SERVERBOUND),
                        fake,
                        CommonListenerCookie.createInitial(profile, false));
        var player = fake.getBukkitEntity();
        getLogger()
                .info(
                        "Worlds: "
                                + Bukkit.getWorlds().stream()
                                        .map(w -> w.getName() + "=" + w.getWorldPath())
                                        .toList());
        for (boolean keep : new boolean[] {false, true}) {
            var event =
                    new PlayerDeathEvent(
                            player,
                            DamageSource.builder(DamageType.GENERIC).build(),
                            new ArrayList<>(),
                            0,
                            net.kyori.adventure.text.Component.empty(),
                            false);
            event.setKeepInventory(keep);
            Bukkit.getPluginManager().callEvent(event);
            check(
                    event.getDrops().size() == 1,
                    "old plugin adds exactly one head with keepInventory=" + keep);
            var head = event.getDrops().getFirst();
            check(
                    head.getType() == Material.PLAYER_HEAD && head.getAmount() == 1,
                    "head material/count");
            var meta = (SkullMeta) head.getItemMeta();
            check(
                    meta.getOwningPlayer().getUniqueId().equals(player.getUniqueId()),
                    "head owner UUID preserved");
            check(meta.getPlayerProfile() != null, "head has owning profile");
            check(
                    meta.getPlayerProfile().getProperties().stream()
                            .anyMatch(
                                    p ->
                                            p.getName().equals("textures")
                                                    && p.getValue().equals(texture)),
                    "head preserves player's exact skin texture property");
            check(!meta.hasDisplayName() && !meta.hasLore(), "vanilla name and lore");
        }
        OtherChecks.run(this, player);
    }
}
