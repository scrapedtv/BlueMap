import {MarkerManager} from "../MarkerManager";
import {PlayerTrailMarkerSet} from "./PlayerTrailMarkerSet";

export const PLAYER_TRAIL_MARKER_SET_ID = "bm-player-trails";

export class PlayerTrailMarkerManager extends MarkerManager {

    constructor(root, fileUrl, visible = true, onVisibilityChange = null, events = null, paused = false) {
        super(root, fileUrl, events, paused);
        this.visible = visible;
        this.onVisibilityChange = onVisibilityChange;
    }

    setVisible(visible) {
        this.visible = !!visible;
        let markerSet = this.getPlayerTrailMarkerSet(false);
        if (markerSet) {
            markerSet.visible = this.visible;
            markerSet.data.saveState();
        }
    }

    updateFromData(trailFileData) {
        let markerSet = this.getPlayerTrailMarkerSet(Array.isArray(trailFileData?.trails));
        if (!markerSet) return false;
        return markerSet.updateFromTrailData(trailFileData);
    }

    getPlayerTrailMarkerSet(create = true) {
        let markerSet = this.root.markerSets.get(PLAYER_TRAIL_MARKER_SET_ID);

        if (!markerSet && create) {
            markerSet = new PlayerTrailMarkerSet(PLAYER_TRAIL_MARKER_SET_ID, this.visible, this.onVisibilityChange);
            markerSet.visible = this.visible;
            this.root.add(markerSet);
        }

        return markerSet;
    }

    clear() {
        this.getPlayerTrailMarkerSet(false)?.clear();
    }

}
