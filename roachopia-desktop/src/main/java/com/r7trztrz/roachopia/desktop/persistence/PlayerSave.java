package com.r7trztrz.roachopia.desktop.persistence;

import com.r7trztrz.roachopia.core.interaction.SpawnOrigin;
import com.r7trztrz.roachopia.core.roach.RoachAppearance;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolId;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable version-two wire format. Timestamps use ISO-8601 UTC strings.
 * Nested collections are copied before a save can leave the simulation thread.
 *
 * @author Simon Tian
 */
public record PlayerSave(int schemaVersion, UUID playerId, String createdAt, String updatedAt,
                         Funds wallet, Gear equipment, Map<ToolId, List<StoredBody>> vacuumStorage) {
    public static final int VERSION = 2;

    public PlayerSave {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(createdAt);
        Objects.requireNonNull(updatedAt);
        Objects.requireNonNull(wallet);
        Objects.requireNonNull(equipment);
        var loads = new EnumMap<ToolId, List<StoredBody>>(ToolId.class);
        vacuumStorage.forEach((id, bodies) -> loads.put(id, List.copyOf(bodies)));
        vacuumStorage = Collections.unmodifiableMap(loads);
    }

    /**
     * Only settled funds are durable.
     *
     * @author Simon Tian
     */
    public record Funds(long balance) {
    }

    /**
     * Keep the list until validation so duplicate entries cannot disappear during parsing.
     *
     * @author Simon Tian
     */
    public record Gear(List<ToolId> owned, Map<ToolCategory, ToolId> equipped) {
        public Gear {
            owned = List.copyOf(owned);
            equipped = Map.copyOf(equipped);
        }
    }

    /**
     * Empty strings encode absent platform and viewer fields in the strict, non-null JSON format.
     *
     * @author Simon Tian
     */
    public record StoredOrigin(SpawnOrigin.Trigger trigger, String platform, String userId) {
        public StoredOrigin {
            Objects.requireNonNull(trigger);
            Objects.requireNonNull(platform);
            Objects.requireNonNull(userId);
        }

        @Override
        public String toString() {
            return "StoredOrigin[trigger=" + trigger + "]";
        }
    }

    /**
     * The killing tool and splatter outcome uniquely determine the death pose.
     * A stored body has no desktop position or running death animation.
     *
     * @author Simon Tian
     */
    public record StoredBody(UUID id, double heading, RoachAppearance appearance, ToolId killingTool,
                             boolean splattered, long saleValue, StoredOrigin origin) {
        public StoredBody {
            Objects.requireNonNull(id);
            Objects.requireNonNull(appearance);
            Objects.requireNonNull(killingTool);
            Objects.requireNonNull(origin);
        }
    }
}
