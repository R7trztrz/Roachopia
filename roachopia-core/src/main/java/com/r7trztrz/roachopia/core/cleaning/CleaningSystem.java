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
                double fraction = CleaningTargeting.coverage(stain, spec.radius(), motion.x(), motion.y(), dx, dy);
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
        clean(spec.power(), stain -> CleaningTargeting.inside(stain, spec.radius(), x, y));
    }

    /** Credit only the uninterrupted part of this time slice inside each contact circle. */
    public void endSlice(ToolDefinition activeTool, double seconds, double x, double y, double endX, double endY) {
        if (activeTool == null || !(activeTool.spec() instanceof ToolSpec.ScrubSpec spec)) {
            return;
        }
        world.cleanStains(stain -> {
            double fraction = CleaningTargeting.coverage(stain, spec.radius(), x, y, endX - x, endY - y);
            boolean endsInside = CleaningTargeting.inside(stain, spec.radius(), endX, endY);
            double held = CleaningTargeting.inside(stain, spec.radius(), x, y)
                    ? contact.getOrDefault(stain.id(), 0.0) : 0;
            held += seconds * fraction;
            int damage = 0;
            double exit = world.gameTimeSeconds();
            if (!endsInside && fraction > 0) {
                exit -= seconds * CleaningTargeting.beforeEntry(stain, spec.radius(), endX, endY, x, y);
            }
            // A long slice may contain several complete cycles. Stop exactly at zero durability.
            while (held + 1e-12 >= spec.contactSeconds() && damage < stain.durability()) {
                held = Math.max(0, held - spec.contactSeconds());
                damage += Math.min(spec.power(), stain.durability() - damage);
                feedback(stain, damage, exit - held);
            }
            if (held > 0 && endsInside && damage < stain.durability()) {
                contact.put(stain.id(), held);
            } else {
                contact.remove(stain.id());
            }
            return damage;
        });
    }

    private void clean(int power, Predicate<Stain> affected) {
        world.cleanStains(stain -> {
            if (!affected.test(stain)) {
                return false;
            }
            feedback(stain, power, world.gameTimeSeconds());
            return true;
        }, power);
    }

    private void feedback(Stain stain, int damage, double time) {
        boolean finished = stain.durability() <= damage;
        if (finished) {
            strokes.remove(stain.id());
            contact.remove(stain.id());
        }
        events.accept(new CleaningEvent(finished ? CleaningEvent.Kind.SHINE : CleaningEvent.Kind.FOAM,
                stain.x(), stain.y(), time));
    }

    /**
     * Accumulates net displacement and requires a reversal of at least 120 degrees.
     *
     * @author Simon Tian
     */
    private static final class Stroke {
        private static final double REVERSAL_COSINE = -0.5; // cos(120 degrees)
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
            if (distance < minimum || ((lastX != 0 || lastY != 0) && dot > REVERSAL_COSINE * distance)) {
                return false;
            }
            lastX = x / distance;
            lastY = y / distance;
            x = y = 0;
            return true;
        }
    }
}
