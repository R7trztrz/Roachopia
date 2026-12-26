package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.core.tool.ToolSpec;

import java.util.EnumMap;
import java.util.List;
import java.util.stream.Stream;

/**
 * Converts action parameters into comparable player-facing attributes without
 * exposing pixel distances, timings or cleaning stroke counts.
 *
 * @author Simon Tian
 */
public final class ToolComparison {
    private ToolComparison() {
    }

    /**
     * Order defines the detail layout. Different physical quantities never share a row.
     *
     * @author Simon Tian
     */
    public enum Attribute {
        METHOD, RANGE, CHAIN_RANGE, RECHARGE, SPLATTER, EXPOSURE, BOUNCES,
        POWER, CONTACT, CAPACITY, INTAKE, EJECTION;

        public String label() {
            return ShopText.label("attribute", this);
        }
    }

    /**
     * Different mechanics have no implied advantage over one another.
     *
     * @author Simon Tian
     */
    public enum Change {
        BETTER, WORSE, SAME, DIFFERENT
    }

    /**
     * A comparison reads from the equipped tool to the selected product.
     *
     * @author Simon Tian
     */
    public record Row(Attribute attribute, String current, String selected, Change change) {
    }

    /**
     * Higher scores are preferable. Descriptive values have no score.
     *
     * @author Simon Tian
     */
    private record Value(String text, Double score) {
        Change compareTo(Value selected) {
            if (score == null || selected.score == null) {
                return equals(selected) ? Change.SAME : Change.DIFFERENT;
            }
            if (score.equals(selected.score)) {
                return Change.SAME;
            }
            return selected.score > score ? Change.BETTER : Change.WORSE;
        }
    }

    static List<Row> compare(ToolSpec current, ToolSpec selected) {
        var before = attributes(current);
        var after = attributes(selected);
        var absent = new Value(ShopText.text("absent"), null);
        return Stream.of(Attribute.values())
                .filter(key -> before.containsKey(key) || after.containsKey(key))
                .map(key -> {
                    var left = before.getOrDefault(key, absent);
                    var right = after.getOrDefault(key, absent);
                    return new Row(key, left.text(), right.text(), left.compareTo(right));
                }).toList();
    }

    private static EnumMap<Attribute, Value> attributes(ToolSpec spec) {
        var values = new EnumMap<Attribute, Value>(Attribute.class);
        if (spec instanceof ToolSpec.StrikeSpec strike) {
            method(values, "strike");
            values.put(Attribute.RANGE, range(strike.radius()));
            values.put(Attribute.RECHARGE, time(strike.cooldownSeconds()));
            values.put(Attribute.SPLATTER, splatter(strike.splatterProbability()));
        } else if (spec instanceof ToolSpec.SprayAttackSpec spray) {
            method(values, "attackSpray");
            values.put(Attribute.RANGE, range(spray.radius()));
            values.put(Attribute.EXPOSURE, time(spray.lethalContactSeconds()));
            values.put(Attribute.SPLATTER, splatter(0));
        } else if (spec instanceof ToolSpec.ChainLightningSpec chain) {
            method(values, "chain");
            values.put(Attribute.CHAIN_RANGE, range(chain.chainRadius()));
            values.put(Attribute.RECHARGE, time(chain.cooldownSeconds()));
            values.put(Attribute.SPLATTER, splatter(0));
            values.put(Attribute.BOUNCES, amount(chain.maxBounces()));
        } else if (spec instanceof ToolSpec.WipeSpec wipe) {
            method(values, "wipe");
            cleaning(values, wipe.radius(), wipe.power());
        } else if (spec instanceof ToolSpec.SprayCleanSpec spray) {
            method(values, "cleanSpray");
            cleaning(values, spray.radius(), spray.power());
        } else if (spec instanceof ToolSpec.ScrubSpec scrub) {
            method(values, "scrub");
            cleaning(values, scrub.radius(), scrub.power());
            values.put(Attribute.CONTACT, time(scrub.contactSeconds()));
        } else if (spec instanceof ToolSpec.GrabSpec grab) {
            method(values, "grab");
            collection(values, grab.radius(), grab.capacity());
        } else if (spec instanceof ToolSpec.ScoopSpec scoop) {
            method(values, "scoop");
            collection(values, scoop.radius(), scoop.capacity());
        } else if (spec instanceof ToolSpec.VacuumSpec vacuum) {
            method(values, "vacuum");
            collection(values, vacuum.radius(), vacuum.capacity());
            double interval = vacuum.intakeIntervalSeconds();
            values.put(Attribute.INTAKE, new Value(ShopText.text(interval <= .1 ? "speed.rapid" : "speed.fast"), -interval));
            values.put(Attribute.EJECTION, new Value(ShopText.text(vacuum.autoEject() ? "eject.auto" : "eject.stop"), null));
        } else {
            throw new IllegalArgumentException("Unsupported tool specification: " + spec);
        }
        return values;
    }

    private static void method(EnumMap<Attribute, Value> values, String key) {
        values.put(Attribute.METHOD, new Value(ShopText.text("method." + key), null));
    }

    private static void cleaning(EnumMap<Attribute, Value> values, double radius, int power) {
        values.put(Attribute.RANGE, range(radius));
        values.put(Attribute.POWER, new Value(ShopText.text("power." + Math.min(power, 5)), (double) power));
    }

    private static void collection(EnumMap<Attribute, Value> values, double radius, int capacity) {
        values.put(Attribute.RANGE, range(radius));
        values.put(Attribute.CAPACITY, amount(capacity));
    }

    private static Value amount(int count) {
        return new Value(Integer.toString(count), (double) count);
    }

    // These bands affect wording only. Comparisons use the unrounded gameplay values.
    private static Value range(double radius) {
        String size = radius <= 16 ? "tiny" : radius <= 32 ? "small" : radius <= 40 ? "medium"
                : radius <= 48 ? "large" : radius <= 64 ? "wide" : "huge";
        return new Value(ShopText.text("range." + size), radius);
    }

    private static Value time(double seconds) {
        String speed = seconds <= .23 ? "rapid" : seconds <= .3 ? "fast" : seconds <= .5 ? "normal" : "slow";
        return new Value(ShopText.text("speed." + speed), -seconds);
    }

    private static Value splatter(double probability) {
        String chance = probability == 0 ? "none" : probability == 1 ? "always" : "possible";
        return new Value(ShopText.text("splatter." + chance), -probability);
    }
}
