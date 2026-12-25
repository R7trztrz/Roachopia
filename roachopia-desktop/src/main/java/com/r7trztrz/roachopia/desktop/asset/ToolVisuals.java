package com.r7trztrz.roachopia.desktop.asset;

import com.r7trztrz.roachopia.core.tool.ToolId;

import java.util.EnumSet;
import java.util.Map;

/**
 * Describes the artwork placement independently of tool balance and player state.
 *
 * @author Simon Tian
 */
public record ToolVisuals(int schemaVersion, Geometry geometry, Map<ToolId, Visual> tools,
                          Map<ToolId, String> foreground, Map<Icon, String> icons) {
    /** Shared toolbar, shop and collection artwork.
     * @author Simon Tian
     */
    public enum Icon {
        TOOLBOX, SHOP, COIN, GRIP, FOLD, CANISTER
    }

    /** Finite coordinates in the units specified by the owning field.
     * @author Simon Tian
     */
    public record Point(double x, double y) {
        public Point {
            if (!Double.isFinite(x) || !Double.isFinite(y)) {
                throw new IllegalArgumentException("Non-finite tool coordinates");
            }
        }

        private boolean normalized() {
            return x >= 0 && x <= 1 && y >= 0 && y <= 1;
        }
    }

    /**
     * Hotspot and pivot use fractions of the full image. Align the hotspot to the
     * pointer plus its logical pixel offset. Rotation is clockwise in degrees.
     *
     * @author Simon Tian
     */
    public record Visual(String image, double width, double height, Point hotspot, Point rotationPivot,
                         Point pointerOffset, double defaultRotation, double iconScale) {
        public Visual {
            if (!image.matches("(combat|cleaning|collection)/[a-z0-9-]+[.]png")
                    || image.endsWith("-front.png")) {
                throw new IllegalArgumentException("Invalid tool texture: " + image);
            }
            if (!positive(width) || !positive(height) || !positive(iconScale)
                    || !Double.isFinite(defaultRotation) || !hotspot.normalized() || !rotationPivot.normalized()) {
                throw new IllegalArgumentException("Invalid placement for " + image);
            }
        }

        /** Keep the sprite and any effects emitted by its nozzle on the same side. */
        public boolean mirrored(double x, double y, double canvasWidth) {
            double left = pointerOffset.x() - width * hotspot.x();
            double top = pointerOffset.y() - height * hotspot.y();
            boolean sideMounted = left >= 0 && x + left + width > canvasWidth;
            boolean tightCorner = x + left > canvasWidth - width / 4 && y + top + height < height / 4;
            return x > canvasWidth / 2 && (sideMounted || tightCorner);
        }

        private static boolean positive(double value) {
            return Double.isFinite(value) && value > 0;
        }
    }

    /**
     * Texture landmarks are normalized. Tray offsets use the unrotated SVG coordinate system.
     *
     * @author Simon Tian
     */
    public record Geometry(Point nozzle, Point wheelCenter, double wheelRadius, Point hinge, double jawOverlap,
                           double tongAngle, double scoopAngle, double trayUnits, double rowSpacing,
                           double backRow, double singleRow, double frontRow, Point canisterOrigin) {
        public Geometry {
            if (!nozzle.normalized() || !wheelCenter.normalized() || !hinge.normalized()
                    || !canisterOrigin.normalized() || !Visual.positive(wheelRadius)
                    || wheelCenter.x() < wheelRadius || wheelCenter.x() + wheelRadius > 1
                    || wheelCenter.y() < wheelRadius || wheelCenter.y() + wheelRadius > 1
                    || !(jawOverlap >= 0 && jawOverlap <= 1) || !Double.isFinite(tongAngle)
                    || !Double.isFinite(scoopAngle) || !Visual.positive(trayUnits) || !Visual.positive(rowSpacing)
                    || !(0 <= backRow && backRow <= singleRow && singleRow <= frontRow && frontRow < trayUnits)) {
                throw new IllegalArgumentException("Invalid tool geometry");
            }
        }
    }

    public ToolVisuals {
        if (geometry == null) {
            throw new IllegalArgumentException("Missing tool geometry");
        }
        tools = Map.copyOf(tools);
        icons = Map.copyOf(icons);
        foreground = Map.copyOf(foreground);
        if (schemaVersion != 1 || !tools.keySet().equals(EnumSet.allOf(ToolId.class))
                || !icons.keySet().equals(EnumSet.allOf(Icon.class))) {
            throw new IllegalArgumentException("Unsupported or incomplete tool visuals");
        }
        for (var entry : foreground.entrySet()) {
            String base = tools.get(entry.getKey()).image();
            if (!entry.getValue().equals(base.replace(".png", "-front.png"))) {
                throw new IllegalArgumentException("Mismatched foreground for " + base);
            }
        }
        for (String path : icons.values()) {
            if (!path.matches("ui/[a-z0-9-]+[.]png")) {
                throw new IllegalArgumentException("Invalid icon path: " + path);
            }
        }
    }
}
