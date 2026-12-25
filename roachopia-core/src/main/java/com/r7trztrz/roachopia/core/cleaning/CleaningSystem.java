package com.r7trztrz.roachopia.core.cleaning;

import com.r7trztrz.roachopia.core.entity.Stain;
import com.r7trztrz.roachopia.core.tool.ToolAction;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Resolves manual strokes, one-shot spray and continuous scrubbing independently per stain.
 * Only durability survives a change of gesture.
 *
 * @author Simon Tian
 */
public final class CleaningSystem {
    private final GameWorld world;
    private final Consumer<CleaningEvent> events;
    private final Map<UUID, Stroke> strokes = new HashMap<>();
    private final Map<UUID, Double> contact = new HashMap<>();
    private long gesture;

    public CleaningSystem(GameWorld world, Consumer<CleaningEvent> events) {
        this.world = Objects.requireNonNull(world);
        this.events = Objects.requireNonNull(events);
    }

    public void clear() {
        strokes.clear();
        contact.clear();
    }

    private void selectGesture(long next) {
        if (gesture != next) {
            clear();
            gesture = next;
        }
    }

    /** Resolve captured motion before advancing time so later impacts cannot be wiped retroactively. */
    public void drainMotion(ToolController tools) {
        for (var next = tools.pollWipeMotion(); next.isPresent(); next = tools.pollWipeMotion()) {
            var motion = next.get();
            selectGesture(motion.gesture());
            var spec = motion.spec();
            double dx = motion.endX() - motion.x();
            double dy = motion.endY() - motion.y();
            clean(spec.power(), stain -> {
                double fraction = coverage(stain, spec.radius(), motion.x(), motion.y(), dx, dy);
                return fraction > 0 && strokes.computeIfAbsent(stain.id(), key -> new Stroke())
                        .move(dx * fraction, dy * fraction, spec.minStrokeDistance());
            });
        }
        selectGesture(tools.gesture());
        if (tools.activeContinuousTool().isEmpty()) {
            clear();
        }
    }

    /** Resolve a single committed spray even after the pointer has moved. */
    public void resolve(ToolAction action) {
        if (!(action.tool().spec() instanceof ToolSpec.SprayCleanSpec spec)
                || action.dueSeconds() > Math.nextUp(world.gameTimeSeconds())) {
            throw new IllegalArgumentException("Expected a ready cleaning spray");
        }
        double x = action.x();
        double y = action.y();
        events.accept(new CleaningEvent(CleaningEvent.Kind.MIST, x, y, world.gameTimeSeconds()));
        clean(spec.power(), stain -> inside(stain, spec.radius(), x, y));
    }

    /** Credit only the uninterrupted part of this time slice inside each contact circle. */
    public void endSlice(ToolDefinition activeTool, double seconds, double x, double y, double endX, double endY) {
        if (activeTool == null || !(activeTool.spec() instanceof ToolSpec.ScrubSpec spec)) {
            return;
        }
        clean(spec.power(), stain -> {
            double held = inside(stain, spec.radius(), x, y) ? contact.getOrDefault(stain.id(), 0.0) : 0;
            held += seconds * coverage(stain, spec.radius(), x, y, endX - x, endY - y);
            boolean ready = held + 1e-12 >= spec.contactSeconds();
            if (ready) {
                held = Math.max(0, held - spec.contactSeconds());
            }
            if (held > 0 && inside(stain, spec.radius(), endX, endY)) {
                contact.put(stain.id(), held);
            } else {
                contact.remove(stain.id());
            }
            return ready;
        });
    }

    private void clean(int power, Predicate<Stain> affected) {
        world.cleanStains(stain -> {
            if (!affected.test(stain)) {
                return false;
            }
            boolean finished = stain.durability() <= power;
            if (finished) {
                strokes.remove(stain.id());
                contact.remove(stain.id());
            }
            events.accept(new CleaningEvent(finished ? CleaningEvent.Kind.SHINE : CleaningEvent.Kind.FOAM,
                    stain.x(), stain.y(), world.gameTimeSeconds()));
            return true;
        }, power);
    }

    // The dense center of the artwork spans half its width, excluding scattered droplets.
    private static boolean inside(Stain stain, double radius, double x, double y) {
        return Math.hypot(x - stain.x(), y - stain.y()) <= radius + stain.size() / 4;
    }

    /** Clip the segment to the circle, including sweeps with both endpoints outside. */
    private static double coverage(Stain stain, double radius, double x, double y, double dx, double dy) {
        double length = Math.hypot(dx, dy);
        if (length == 0) {
            return inside(stain, radius, x, y) ? 1 : 0;
        }
        double along = ((stain.x() - x) * dx + (stain.y() - y) * dy) / length;
        double side = ((stain.x() - x) * dy - (stain.y() - y) * dx) / length;
        double reach = radius + stain.size() / 4;
        if (Math.abs(side) >= reach) {
            return 0;
        }
        double half = Math.sqrt(reach * reach - side * side);
        return Math.max(0, Math.min(length, along + half) - Math.max(0, along - half)) / length;
    }

    /**
     * Accumulates net displacement and requires a reversal of at least 120 degrees.
     *
     * @author Simon Tian
     */
    private static final class Stroke {
        private double x;
        private double y;
        private double lastX;
        private double lastY;

        boolean move(double dx, double dy, double minimum) {
            x += dx;
            y += dy;
            double distance = Math.hypot(x, y);
            double dot = x * lastX + y * lastY;
            if (dot > 0) {
                x = y = 0;
                return false;
            }
            if (distance < minimum || ((lastX != 0 || lastY != 0) && dot > -0.5 * distance)) {
                return false;
            }
            lastX = x / distance;
            lastY = y / distance;
            x = y = 0;
            return true;
        }
    }
}
