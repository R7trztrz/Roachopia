package com.r7trztrz.roachopia.desktop.asset;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Immutable version-one artwork geometry in design coordinates.
 *
 * @author Simon Tian
 */
public record RoachRig(int schemaVersion, String id, int designSize, int defaultSize,
                       Point origin, double forwardAngle, Outline outline, Legs legs,
                       Layer body, Wings wings, Head head) {
    public RoachRig {
        require(schemaVersion == 1, "Unsupported rig version: " + schemaVersion);
        require("roachopia:common".equals(id), "Expected the common rig");
        require(designSize > 0 && defaultSize > 0, "Invalid rig dimensions");
        require(Double.isFinite(forwardAngle), "Invalid forward angle");
    }

    /** Design-space point serialized as [x, y].
     * @author Simon Tian
     */
    @JsonFormat(shape = JsonFormat.Shape.ARRAY)
    public record Point(double x, double y) {
        public Point {
            require(Double.isFinite(x) && Double.isFinite(y), "Invalid coordinate");
        }
    }

    /** Shared rim style.
     * @author Simon Tian
     */
    public record Outline(String color, double extraStrokeWidth) {
        public Outline {
            checkStroke(color, extraStrokeWidth);
        }
    }

    /** One articulated leg and its alternating gait group.
     * @author Simon Tian
     */
    public record Leg(String id, Point root, Point joint, Point tip, int phaseGroup) {
        public Leg {
            require(!id.isBlank() && (phaseGroup == 0 || phaseGroup == 1), "Invalid leg: " + id);
        }
    }

    /** Six independent leg paths.
     * @author Simon Tian
     */
    public record Legs(String color, double strokeWidth, List<Leg> segments) {
        public Legs {
            checkStroke(color, strokeWidth);
            segments = List.copyOf(segments);
            require(segments.size() == 6 && segments.stream().map(Leg::id).distinct().count() == 6,
                    "Expected six unique legs");
        }
    }

    /** Quadratic or cubic antenna path.
     * @author Simon Tian
     */
    public record Curve(Point root, List<Point> controls, Point tip) {
        public Curve {
            controls = List.copyOf(controls);
            require(controls.size() == 1 || controls.size() == 2, "Invalid control point count");
        }
    }

    /** Head-relative pair of antenna paths.
     * @author Simon Tian
     */
    public record Antennae(String color, double strokeWidth, List<Curve> curves) {
        public Antennae {
            checkStroke(color, strokeWidth);
            curves = List.copyOf(curves);
            require(curves.size() == 2, "Expected two antennae");
        }
    }

    /** Texture and matching outline.
     * @author Simon Tian
     */
    public record Layer(String texture, String outline) {}

    /** Four independently animated wing components.
     * @author Simon Tian
     */
    public record Wings(Point pivot, Layer membraneFar, Layer membraneNear, Layer coverFar, Layer coverNear) {}

    /** Expression textures without outlines.
     * @author Simon Tian
     */
    public record Face(String eyes, String mouth) {}

    /** Expressions available to the renderer.
     * @author Simon Tian
     */
    public record Faces(Face normal, Face scared, Face dead) {}

    /** Head geometry and expression anchors.
     * @author Simon Tian
     */
    public record Head(Point pivot, String texture, String outline, Point eyesPivot,
                       Faces faces, Antennae antennae) {}

    /** Shared eyes and membranes should only be decoded once. */
    public Set<String> texturePaths() {
        Set<String> paths = new HashSet<>();
        paths.add(head.texture());
        paths.add(head.outline());
        for (Layer layer : List.of(body, wings.coverFar(), wings.coverNear(),
                wings.membraneFar(), wings.membraneNear())) {
            paths.add(layer.texture());
            paths.add(layer.outline());
        }
        Faces faces = head.faces();
        for (Face face : List.of(faces.normal(), faces.scared(), faces.dead())) {
            paths.add(face.eyes());
            paths.add(face.mouth());
        }
        return Set.copyOf(paths);
    }

    private static void checkStroke(String color, double width) {
        require(color.matches("#[a-fA-F0-9]{6}") && Double.isFinite(width) && width > 0,
                "Invalid stroke color or width");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
