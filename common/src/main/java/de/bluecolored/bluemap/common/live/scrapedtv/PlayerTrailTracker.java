/*
 * This file is part of BlueMap, licensed under the MIT License (MIT).
 *
 * Copyright (c) Blue (Lukas Rieger) <https://bluecolored.de>
 * Copyright (c) contributors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */
package de.bluecolored.bluemap.common.live.scrapedtv;

import com.flowpowered.math.vector.Vector3d;
import de.bluecolored.bluemap.common.config.scrapedtv.PlayerTrailsConfig;
import de.bluecolored.bluemap.common.live.LivePlayerInfo;
import de.bluecolored.bluemap.common.live.LivePlayerInfoTransformer;
import de.bluecolored.bluemap.common.serverinterface.Player;
import de.bluecolored.bluemap.common.serverinterface.Server;
import de.bluecolored.bluemap.common.serverinterface.ServerWorld;
import de.bluecolored.bluemap.core.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

public class PlayerTrailTracker {

    private final int maxPoints;
    private final double minDistanceSquared;
    private final double maxGapDistanceSquared;
    private final long maxAgeMillis;
    private final boolean clearOnLeave;
    private final LongSupplier clock;

    private final Map<String, Map<UUID, PlayerTrail>> trailsByWorld = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerNames = new ConcurrentHashMap<>();

    public PlayerTrailTracker(PlayerTrailsConfig config) {
        this(
                config.getMaxPoints(),
                config.getMinDistance(),
                config.getMaxGapDistance(),
                TimeUnit.SECONDS.toMillis(Math.max(0, config.getMaxAgeSeconds())),
                config.isClearOnLeave(),
                System::currentTimeMillis
        );
    }

    public PlayerTrailTracker(
            int maxPoints,
            double minDistance,
            double maxGapDistance,
            long maxAgeMillis,
            boolean clearOnLeave,
            LongSupplier clock
    ) {
        this.maxPoints = Math.max(2, maxPoints);
        double clampedMinDistance = Math.max(0.0, minDistance);
        this.minDistanceSquared = clampedMinDistance * clampedMinDistance;
        this.maxGapDistanceSquared = maxGapDistance > 0.0 ? maxGapDistance * maxGapDistance : -1.0;
        this.maxAgeMillis = Math.max(0L, maxAgeMillis);
        this.clearOnLeave = clearOnLeave;
        this.clock = clock;
    }

    public void sample(Server server, LivePlayerInfoTransformer playerInfoTransformer) {
        long now = clock.getAsLong();
        for (Player player : server.getOnlinePlayers().values()) {
            LivePlayerInfo playerInfo = playerInfoTransformer.apply(player);
            if (playerInfo == null) continue;

            ServerWorld serverWorld = player.getWorld();
            if (serverWorld == null) continue;

            String worldId = World.id(serverWorld.getWorldFolder(), serverWorld.getDimension());
            Vector3d position = playerInfo.getPosition();
            recordPoint(
                    worldId,
                    playerInfo.getUuid(),
                    playerInfo.getName(),
                    position.getX(),
                    position.getY(),
                    position.getZ(),
                    now
            );
        }
    }

    public void recordPoint(String worldId, UUID playerUuid, String playerName, double x, double y, double z) {
        recordPoint(worldId, playerUuid, playerName, x, y, z, clock.getAsLong());
    }

    private void recordPoint(String worldId, UUID playerUuid, String playerName, double x, double y, double z, long now) {
        playerNames.put(playerUuid, playerName);
        Map<UUID, PlayerTrail> worldTrails = trailsByWorld.computeIfAbsent(worldId, ignored -> new ConcurrentHashMap<>());
        PlayerTrail trail = worldTrails.computeIfAbsent(playerUuid, ignored -> new PlayerTrail());
        trail.record(x, y, z, now, maxPoints, minDistanceSquared, maxGapDistanceSquared, maxAgeMillis);
    }

    public void onPlayerLeave(UUID playerUuid) {
        if (!clearOnLeave) return;
        removePlayer(playerUuid);
    }

    public void removePlayer(UUID playerUuid) {
        playerNames.remove(playerUuid);
        for (Map<UUID, PlayerTrail> worldTrails : trailsByWorld.values()) {
            worldTrails.remove(playerUuid);
        }
    }

    public void clear() {
        trailsByWorld.clear();
        playerNames.clear();
    }

    public List<PlayerTrailSnapshot> getWorldTrails(String worldId) {
        Map<UUID, PlayerTrail> worldTrails = trailsByWorld.get(worldId);
        if (worldTrails == null || worldTrails.isEmpty()) return List.of();

        long now = clock.getAsLong();
        List<PlayerTrailSnapshot> result = new ArrayList<>();
        var iterator = worldTrails.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            UUID uuid = entry.getKey();
            PlayerTrail trail = entry.getValue();
            List<List<PlayerTrailPoint>> segments = trail.snapshot(now, maxAgeMillis);
            if (trail.isEmpty()) {
                iterator.remove();
                continue;
            }
            if (!segments.isEmpty()) {
                String name = playerNames.getOrDefault(uuid, uuid.toString());
                result.add(new PlayerTrailSnapshot(uuid, name, segments));
            }
        }
        return result;
    }

    public record PlayerTrailSnapshot(UUID uuid, String name, List<List<PlayerTrailPoint>> segments) {
    }

    private static final class PlayerTrail {

        private final Deque<Deque<PlayerTrailPoint>> segments = new ArrayDeque<>();
        private int totalPoints = 0;

        synchronized void record(
                double x,
                double y,
                double z,
                long now,
                int maxPoints,
                double minDistanceSquared,
                double maxGapDistanceSquared,
                long maxAgeMillis
        ) {
            prune(now, maxAgeMillis);

            Deque<PlayerTrailPoint> lastSegment = segments.peekLast();
            PlayerTrailPoint lastPoint = lastSegment != null ? lastSegment.peekLast() : null;
            if (lastPoint != null) {
                double dx = x - lastPoint.x();
                double dy = y - lastPoint.y();
                double dz = z - lastPoint.z();
                double distanceSquared = dx * dx + dy * dy + dz * dz;

                if (distanceSquared < minDistanceSquared) {
                    return;
                }

                if (maxGapDistanceSquared > 0.0 && distanceSquared > maxGapDistanceSquared) {
                    lastSegment = new ArrayDeque<>();
                    segments.addLast(lastSegment);
                }
            } else {
                lastSegment = new ArrayDeque<>();
                segments.addLast(lastSegment);
            }

            lastSegment.addLast(new PlayerTrailPoint(x, y, z, now));
            totalPoints++;

            while (totalPoints > maxPoints && !segments.isEmpty()) {
                Deque<PlayerTrailPoint> firstSegment = segments.peekFirst();
                if (firstSegment.pollFirst() != null) {
                    totalPoints--;
                }
                if (firstSegment.isEmpty()) {
                    segments.pollFirst();
                }
            }
        }

        synchronized List<List<PlayerTrailPoint>> snapshot(long now, long maxAgeMillis) {
            prune(now, maxAgeMillis);
            if (segments.isEmpty()) return List.of();

            List<List<PlayerTrailPoint>> result = new ArrayList<>();
            for (Deque<PlayerTrailPoint> segment : segments) {
                if (segment.size() >= 2) {
                    result.add(new ArrayList<>(segment));
                }
            }
            return result;
        }

        synchronized boolean isEmpty() {
            return totalPoints <= 0;
        }

        private void prune(long now, long maxAgeMillis) {
            if (maxAgeMillis <= 0L) return;

            long cutoff = now - maxAgeMillis;
            while (!segments.isEmpty()) {
                Deque<PlayerTrailPoint> firstSegment = segments.peekFirst();
                while (!firstSegment.isEmpty() && firstSegment.peekFirst().timestampMillis() < cutoff) {
                    firstSegment.pollFirst();
                    totalPoints--;
                }
                if (firstSegment.isEmpty()) {
                    segments.pollFirst();
                } else {
                    break;
                }
            }
        }

    }

}
