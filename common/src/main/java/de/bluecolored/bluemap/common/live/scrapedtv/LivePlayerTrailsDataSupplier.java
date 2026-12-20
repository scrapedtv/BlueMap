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

import com.google.gson.stream.JsonWriter;
import de.bluecolored.bluemap.common.live.LivePlayerInfo;
import de.bluecolored.bluemap.common.live.LivePlayerInfoTransformer;
import de.bluecolored.bluemap.common.serverinterface.Player;
import de.bluecolored.bluemap.common.serverinterface.Server;
import de.bluecolored.bluemap.core.logger.Logger;
import de.bluecolored.bluemap.core.world.World;

import java.io.IOException;
import java.io.StringWriter;
import java.util.List;
import java.util.function.Supplier;

public class LivePlayerTrailsDataSupplier implements Supplier<String> {

    private final PlayerTrailTracker trailTracker;
    private final Server server;
    private final World world;
    private final LivePlayerInfoTransformer playerInfoTransformer;

    public LivePlayerTrailsDataSupplier(
            PlayerTrailTracker trailTracker,
            Server server,
            World world,
            LivePlayerInfoTransformer playerInfoTransformer
    ) {
        this.trailTracker = trailTracker;
        this.server = server;
        this.world = world;
        this.playerInfoTransformer = playerInfoTransformer;
    }

    @Override
    public String get() {
        List<PlayerTrailTracker.PlayerTrailSnapshot> trails = trailTracker.getWorldTrails(world.getId());

        try (StringWriter jsonString = new StringWriter();
             JsonWriter json = new JsonWriter(jsonString)) {

            json.beginObject();
            json.name("trails").beginArray();

            for (PlayerTrailTracker.PlayerTrailSnapshot trail : trails) {
                Player onlinePlayer = server.getOnlinePlayers().get(trail.uuid());
                String playerName = trail.name();
                if (onlinePlayer != null) {
                    LivePlayerInfo playerInfo = playerInfoTransformer.apply(onlinePlayer);
                    if (playerInfo == null) continue;
                    playerName = playerInfo.getName();
                }

                json.beginObject();
                json.name("uuid").value(trail.uuid().toString());
                json.name("name").value(playerName);
                json.name("segments").beginArray();

                for (List<PlayerTrailPoint> segment : trail.segments()) {
                    json.beginArray();
                    for (PlayerTrailPoint point : segment) {
                        json.beginObject();
                        json.name("x").value(point.x());
                        json.name("y").value(point.y());
                        json.name("z").value(point.z());
                        json.name("t").value(point.timestampMillis());
                        json.endObject();
                    }
                    json.endArray();
                }

                json.endArray();
                json.endObject();
            }

            json.endArray();
            json.endObject();

            json.flush();
            return jsonString.toString();
        } catch (IOException ex) {
            Logger.global.logError("Failed to write live/trails json!", ex);
            return "BlueMap - Exception handling this request";
        }
    }

}
