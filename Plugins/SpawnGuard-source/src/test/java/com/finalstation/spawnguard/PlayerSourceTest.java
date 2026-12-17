package com.finalstation.spawnguard;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.entity.*;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Map;

class PlayerSourceTest {
    @SuppressWarnings("unchecked")
    private <T> T fake(Class<T> type, Map<String, Object> methods) {
        return (T)
                Proxy.newProxyInstance(
                        type.getClassLoader(),
                        new Class<?>[] {type},
                        (proxy, method, args) -> methods.get(method.getName()));
    }

    @Test
    void resolvesPlayerAndMobSources() {
        var player = fake(Player.class, Map.of());
        var skeleton = fake(Skeleton.class, Map.of());
        assertTrue(LeashProtection.playerCaused(player));
        assertTrue(LeashProtection.playerCaused(fake(Arrow.class, Map.of("getShooter", player))));
        assertFalse(
                LeashProtection.playerCaused(fake(Arrow.class, Map.of("getShooter", skeleton))));
        assertTrue(
                LeashProtection.playerCaused(fake(TNTPrimed.class, Map.of("getSource", player))));
        assertFalse(
                LeashProtection.playerCaused(fake(TNTPrimed.class, Map.of("getSource", skeleton))));
        assertFalse(LeashProtection.playerCaused(fake(Arrow.class, Map.of())));
        assertFalse(LeashProtection.playerCaused(null));
    }
}
