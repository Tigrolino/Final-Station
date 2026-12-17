package com.finalstation.spawnguard;

import org.bukkit.Bukkit;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LeashHitch;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityUnleashEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class LeashProtection implements Listener {
    private final Map<UUID, Integer> brokenSupports = new HashMap<>();
    private final SpawnGuard plugin;

    LeashProtection(SpawnGuard plugin) {
        this.plugin = plugin;
    }

    private boolean enabled(Entity entity) {
        var worlds = plugin.getConfig().getStringList("leads.worlds");
        return plugin.getConfig().getBoolean("leads.protect-from-mobs", true)
                && (worlds.isEmpty() || worlds.contains(entity.getWorld().getName()));
    }

    static boolean playerCaused(Entity entity) {
        for (int depth = 0; entity != null && depth < 16; depth++) {
            if (entity instanceof Player) return true;
            if (entity instanceof Projectile projectile) {
                entity = projectile.getShooter() instanceof Entity shooter ? shooter : null;
            } else if (entity instanceof TNTPrimed tnt) {
                entity = tnt.getSource();
            } else return false;
        }
        return false;
    }

    private boolean fenceHelper(Entity entity) {
        return entity.getScoreboardTags().contains("leash_fences.leash_entity")
                || entity.getScoreboardTags().contains("leash_fences.dummy_leash_entity");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent event) {
        if (!(event.getEntity() instanceof LeashHitch knot)) {
            return;
        }
        if (!enabled(knot)) return;
        if (event instanceof HangingBreakByEntityEvent byEntity
                && playerCaused(byEntity.getRemover())) {
            permitRemoval(knot);
            return;
        }
        Integer expiry = brokenSupports.get(knot.getUniqueId());
        if (event.getCause() == HangingBreakEvent.RemoveCause.PHYSICS
                && expiry != null
                && expiry >= Bukkit.getCurrentTick()) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFenceBreak(BlockBreakEvent event) {
        if (!Tag.FENCES.isTagged(event.getBlock().getType())) {
            return;
        }
        int tick = Bukkit.getCurrentTick();
        brokenSupports.values().removeIf(expiry -> expiry < tick);
        for (Entity entity :
                event.getBlock()
                        .getWorld()
                        .getNearbyEntities(
                                event.getBlock().getLocation().add(0.5, 0.5, 0.5), 0.6, 0.6, 0.6)) {
            if (entity instanceof LeashHitch
                    && entity.getLocation().getBlock().equals(event.getBlock())) {
                // Hanging entities check their support periodically, after BlockBreakEvent returns.
                brokenSupports.put(entity.getUniqueId(), tick + 200);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        Entity entity = event.getEntity();
        if (!enabled(entity)
                || (!(entity instanceof LeashHitch)
                        && !fenceHelper(entity)
                        && !(entity instanceof LivingEntity living && living.isLeashed()))) {
            return;
        }
        // The datapack removes its helper entities with /kill during normal lead removal.
        if (event.getCause() == EntityDamageEvent.DamageCause.KILL && fenceHelper(entity)) {
            permitRemoval(entity);
            return;
        }
        if (playerCaused(event.getDamageSource().getCausingEntity())
                || event instanceof EntityDamageByEntityEvent byEntity
                        && playerCaused(byEntity.getDamager())) {
            return;
        } else {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onUnleash(EntityUnleashEvent event) {
        Entity entity = event.getEntity();
        if (!enabled(entity)) return;
        // Paper emits these as notifications and removes the native connection regardless of
        // cancellation. Suppressing their drop flag would lose the player's lead.
        if (event.getReason() == EntityUnleashEvent.UnleashReason.HOLDER_GONE
                || event.getReason() == EntityUnleashEvent.UnleashReason.LEASHED_GONE) return;
        var allowed =
                plugin.getConfig().contains("leads.allowed-unleash-reasons")
                        ? plugin.getConfig().getStringList("leads.allowed-unleash-reasons")
                        : java.util.List.of("PLAYER_UNLEASH");
        if (allowed.contains(event.getReason().name()) || removalAllowed(entity)) return;
        if (entity instanceof LivingEntity living
                && living.isLeashed()
                && removalAllowed(living.getLeashHolder())) return;
        event.setCancelled(true);
        event.setDropLeash(false);
    }

    private void permitRemoval(Entity entity) {
        int now = Bukkit.getCurrentTick();
        brokenSupports.values().removeIf(expiry -> expiry < now);
        brokenSupports.put(entity.getUniqueId(), now + 200);
    }

    private boolean removalAllowed(Entity entity) {
        return brokenSupports.getOrDefault(entity.getUniqueId(), -1) >= Bukkit.getCurrentTick();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onModernBreak(io.papermc.paper.event.entity.EntityBreakEvent event) {
        if (!(event.getEntity() instanceof LeashHitch) || !enabled(event.getEntity())) return;
        if (event instanceof io.papermc.paper.event.entity.EntityBreakByEntityEvent by
                && (playerCaused(by.getRemover())
                        || by.getDamageSource() != null
                                && playerCaused(by.getDamageSource().getCausingEntity()))) {
            permitRemoval(event.getEntity());
        } else if (!removalAllowed(event.getEntity())) event.setCancelled(true);
    }

    private boolean protectedSupport(Block block) {
        if (!plugin.getConfig().getBoolean("leads.protect-support-blocks", true)
                || !Tag.FENCES.isTagged(block.getType())) return false;
        return block
                .getWorld()
                .getNearbyEntities(block.getLocation().add(.5, .5, .5), .7, .7, .7)
                .stream()
                .anyMatch(
                        e ->
                                e instanceof LeashHitch
                                        && enabled(e)
                                        && e.getLocation().getBlock().equals(block));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSupportChange(EntityChangeBlockEvent event) {
        if (!playerCaused(event.getEntity()) && protectedSupport(event.getBlock()))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExplosion(EntityExplodeEvent event) {
        if (!playerCaused(event.getEntity())) event.blockList().removeIf(this::protectedSupport);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent event) {
        event.blockList().removeIf(this::protectedSupport);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (protectedSupport(event.getBlock())) event.setCancelled(true);
    }
}
