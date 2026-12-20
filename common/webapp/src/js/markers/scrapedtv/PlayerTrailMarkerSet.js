import {MarkerSet} from "../MarkerSet";
import {LineMarker} from "../LineMarker";
import {alert} from "../../util/Utils";

function hslToRgb(h, s, l) {
    let c = (1 - Math.abs(2 * l - 1)) * s;
    let x = c * (1 - Math.abs(((h / 60) % 2) - 1));
    let m = l - c / 2;
    let r = 0;
    let g = 0;
    let b = 0;

    if (h < 60) {
        r = c;
        g = x;
    } else if (h < 120) {
        r = x;
        g = c;
    } else if (h < 180) {
        g = c;
        b = x;
    } else if (h < 240) {
        g = x;
        b = c;
    } else if (h < 300) {
        r = x;
        b = c;
    } else {
        r = c;
        b = x;
    }

    return {
        r: Math.round((r + m) * 255),
        g: Math.round((g + m) * 255),
        b: Math.round((b + m) * 255),
        a: 0.85
    };
}

function colorForUuid(uuid) {
    let hash = 2166136261;
    for (let i = 0; i < uuid.length; i++) {
        hash ^= uuid.charCodeAt(i);
        hash = Math.imul(hash, 16777619);
    }
    let hue = Math.abs(hash) % 360;
    return hslToRgb(hue, 0.85, 0.58);
}

export class PlayerTrailMarkerSet extends MarkerSet {

    constructor(id, defaultVisible = true, onVisibilityChange = null) {
        super(id, {
            label: "Player Trails",
            toggleable: true,
            defaultHidden: !defaultVisible,
            sorting: 5
        });

        const baseSaveState = this.data.saveState;
        this.data.saveState = () => {
            baseSaveState();
            if (onVisibilityChange) {
                onVisibilityChange(this.visible);
            }
        };
    }

    updateFromTrailData(data) {
        if (!data || !Array.isArray(data.trails)) {
            this.clear();
            return false;
        }

        let updatedMarkers = new Set();

        data.trails.forEach(trail => {
            try {
                let playerUuid = trail.uuid;
                if (!playerUuid) throw new Error("trail-data has no uuid!");
                let playerName = trail.name || playerUuid;
                let segments = Array.isArray(trail.segments) ? trail.segments : [];
                let color = colorForUuid(playerUuid);

                segments.forEach((segment, segmentIndex) => {
                    if (!Array.isArray(segment) || segment.length < 2) return;

                    let markerId = `bm-trail-${playerUuid}-${segmentIndex}`;
                    updatedMarkers.add(markerId);

                    let marker = this.markers.get(markerId);
                    if (!marker || !marker.isLineMarker) {
                        if (marker) this.remove(marker);
                        marker = new LineMarker(markerId);
                        this.add(marker);
                    }

                    let lastPoint = segment[segment.length - 1];
                    marker.updateFromData({
                        position: {
                            x: lastPoint.x || 0,
                            y: lastPoint.y || 0,
                            z: lastPoint.z || 0
                        },
                        label: playerName,
                        detail: playerName,
                        line: segment,
                        depthTest: true,
                        lineWidth: 3,
                        lineColor: color,
                        minDistance: 0,
                        maxDistance: 1000000,
                        listed: segmentIndex === 0
                    });
                });
            } catch (err) {
                alert(this.events, err, "fine");
            }
        });

        this.markers.forEach((marker, markerId) => {
            if (!updatedMarkers.has(markerId)) {
                this.remove(marker);
            }
        });

        return true;
    }

}
