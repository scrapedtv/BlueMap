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

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PlayerTrailTrackerTest {

    @Test
    public void testMinDistanceFiltering() {
        AtomicLong time = new AtomicLong(1000L);
        PlayerTrailTracker tracker = new PlayerTrailTracker(10, 4.0, 100.0, 60_000L, true, time::get);
        UUID uuid = UUID.randomUUID();

        tracker.recordPoint("world", uuid, "Steve", 0, 64, 0);
        time.addAndGet(1000L);
        tracker.recordPoint("world", uuid, "Steve", 2, 64, 0);
        time.addAndGet(1000L);
        tracker.recordPoint("world", uuid, "Steve", 5, 64, 0);

        List<PlayerTrailTracker.PlayerTrailSnapshot> trails = tracker.getWorldTrails("world");
        assertEquals(1, trails.size());
        assertEquals(1, trails.get(0).segments().size());
        assertEquals(2, trails.get(0).segments().get(0).size());
        assertEquals(0.0, trails.get(0).segments().get(0).get(0).x());
        assertEquals(5.0, trails.get(0).segments().get(0).get(1).x());
    }

    @Test
    public void testMaxGapSplitsSegments() {
        AtomicLong time = new AtomicLong(1000L);
        PlayerTrailTracker tracker = new PlayerTrailTracker(10, 2.0, 50.0, 60_000L, true, time::get);
        UUID uuid = UUID.randomUUID();

        tracker.recordPoint("world", uuid, "Alex", 0, 64, 0);
        tracker.recordPoint("world", uuid, "Alex", 10, 64, 0);
        tracker.recordPoint("world", uuid, "Alex", 200, 64, 0);
        tracker.recordPoint("world", uuid, "Alex", 210, 64, 0);

        List<PlayerTrailTracker.PlayerTrailSnapshot> trails = tracker.getWorldTrails("world");
        assertEquals(1, trails.size());
        assertEquals(2, trails.get(0).segments().size());
        assertEquals(2, trails.get(0).segments().get(0).size());
        assertEquals(2, trails.get(0).segments().get(1).size());
    }

    @Test
    public void testMaxPointsEviction() {
        AtomicLong time = new AtomicLong(1000L);
        PlayerTrailTracker tracker = new PlayerTrailTracker(3, 1.0, 100.0, 60_000L, true, time::get);
        UUID uuid = UUID.randomUUID();

        tracker.recordPoint("world", uuid, "Steve", 0, 64, 0);
        tracker.recordPoint("world", uuid, "Steve", 5, 64, 0);
        tracker.recordPoint("world", uuid, "Steve", 10, 64, 0);
        tracker.recordPoint("world", uuid, "Steve", 15, 64, 0);

        List<PlayerTrailTracker.PlayerTrailSnapshot> trails = tracker.getWorldTrails("world");
        assertEquals(1, trails.size());
        List<PlayerTrailPoint> points = trails.get(0).segments().get(0);
        assertEquals(3, points.size());
        assertEquals(5.0, points.get(0).x());
        assertEquals(10.0, points.get(1).x());
        assertEquals(15.0, points.get(2).x());
    }

    @Test
    public void testMaxAgeExpiration() {
        AtomicLong time = new AtomicLong(1000L);
        PlayerTrailTracker tracker = new PlayerTrailTracker(10, 1.0, 100.0, 5000L, true, time::get);
        UUID uuid = UUID.randomUUID();

        tracker.recordPoint("world", uuid, "Steve", 0, 64, 0);
        time.set(4000L);
        tracker.recordPoint("world", uuid, "Steve", 10, 64, 0);
        time.set(5000L);
        tracker.recordPoint("world", uuid, "Steve", 20, 64, 0);

        time.set(7000L);
        List<PlayerTrailTracker.PlayerTrailSnapshot> trails = tracker.getWorldTrails("world");
        assertEquals(1, trails.size());
        List<PlayerTrailPoint> points = trails.get(0).segments().get(0);
        assertEquals(2, points.size());
        assertEquals(10.0, points.get(0).x());
        assertEquals(20.0, points.get(1).x());

        time.set(15000L);
        assertTrue(tracker.getWorldTrails("world").isEmpty());
    }

    @Test
    public void testClearOnLeave() {
        AtomicLong time = new AtomicLong(1000L);
        UUID uuid = UUID.randomUUID();

        PlayerTrailTracker clearingTracker = new PlayerTrailTracker(10, 1.0, 100.0, 60_000L, true, time::get);
        clearingTracker.recordPoint("world", uuid, "Steve", 0, 64, 0);
        clearingTracker.recordPoint("world", uuid, "Steve", 10, 64, 0);
        clearingTracker.onPlayerLeave(uuid);
        assertTrue(clearingTracker.getWorldTrails("world").isEmpty());

        PlayerTrailTracker persistentTracker = new PlayerTrailTracker(10, 1.0, 100.0, 60_000L, false, time::get);
        persistentTracker.recordPoint("world", uuid, "Steve", 0, 64, 0);
        persistentTracker.recordPoint("world", uuid, "Steve", 10, 64, 0);
        persistentTracker.onPlayerLeave(uuid);
        assertEquals(1, persistentTracker.getWorldTrails("world").size());
    }

}
