package com.r7trztrz.roachopia.desktop.persistence;

import com.r7trztrz.roachopia.core.economy.PlayerState;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.interaction.SpawnOrigin;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Maps durable progress without file access, session clocks or live player mutations.
 *
 * @author Simon Tian
 */
public final class PlayerSaveMapper {
    private final ToolCatalog catalog;
    private final Set<ToolId> vacuums = EnumSet.noneOf(ToolId.class);

    public PlayerSaveMapper(ToolCatalog catalog) {
        this.catalog = catalog;
        for (var id : ToolId.values()) {
            if (catalog.get(id).spec() instanceof ToolSpec.VacuumSpec) {
                vacuums.add(id);
            }
        }
    }

    /** Capture on the game thread. No live storage objects escape into the snapshot. */
    public PlayerSave snapshot(PlayerState player, Instant now) {
        var gear = player.equipment();
        var owned = gear.ownedTools().stream().sorted().toList();
        var storage = new EnumMap<ToolId, List<PlayerSave.StoredBody>>(ToolId.class);
        for (var id : vacuums) {
            storage.put(id, player.vacuums().contents(id).stream()
                    .map(body -> new PlayerSave.StoredBody(body.id(), body.heading(), body.appearance(),
                            body.killingTool(), body.splattered(), body.saleValue(), snapshot(body.origin()))).toList());
        }
        var created = player.createdAt();
        var updated = now.isBefore(created) ? created : now;
        return new PlayerSave(PlayerSave.VERSION, player.playerId(), created.toString(), updated.toString(),
                new PlayerSave.Funds(player.wallet().balance()), new PlayerSave.Gear(owned, gear.equippedTools()),
                storage);
    }

    /** Return a new, fully validated player. Callers keep the current player on failure. */
    public PlayerState restore(PlayerSave save) {
        if (save.schemaVersion() != PlayerSave.VERSION) {
            throw new IllegalArgumentException("Unsupported player save version: " + save.schemaVersion());
        }
        var created = timestamp(save.createdAt());
        if (timestamp(save.updatedAt()).isBefore(created)) {
            throw new IllegalArgumentException("Save predates player creation");
        }
        var gear = save.equipment();
        var owned = Set.copyOf(gear.owned());
        if (owned.size() != gear.owned().size()) {
            throw new IllegalArgumentException("Duplicate owned tool");
        }
        if (!save.vacuumStorage().keySet().equals(vacuums)) {
            throw new IllegalArgumentException("Missing or unexpected vacuum slot");
        }
        var loads = new EnumMap<ToolId, List<Corpse>>(ToolId.class);
        save.vacuumStorage().forEach((id, bodies) -> loads.put(id, bodies.stream()
                .map(PlayerSaveMapper::storedBody).toList()));
        try {
            return PlayerState.restore(catalog, save.playerId(), created, save.wallet().balance(),
                    owned, gear.equipped(), loads);
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("Stored sale total exceeds the wallet limit", overflow);
        }
    }

    private static Instant timestamp(String text) {
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException error) {
            throw new IllegalArgumentException("Invalid save timestamp", error);
        }
    }

    private static PlayerSave.StoredOrigin snapshot(SpawnOrigin origin) {
        return new PlayerSave.StoredOrigin(origin.trigger(), origin.platform().map(Enum::name).orElse(""),
                origin.userId().orElse(""));
    }

    private static SpawnOrigin restoreOrigin(PlayerSave.StoredOrigin origin) {
        var platform = Optional.of(origin.platform()).filter(value -> !value.isEmpty()).map(LivePlatform::valueOf);
        var userId = Optional.of(origin.userId()).filter(value -> !value.isEmpty());
        return new SpawnOrigin(origin.trigger(), platform, userId);
    }

    private static Corpse storedBody(PlayerSave.StoredBody body) {
        // Vacuum sales and ejections never pass through the ground pickup delay.
        return new Corpse(body.id(), 0, 0, body.heading(), body.appearance(), body.killingTool(),
                body.splattered(), body.saleValue(), 0, restoreOrigin(body.origin()));
    }
}
