package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.collection.VacuumStorage;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;

import java.util.Objects;

/**
 * Durable player progress shared by gameplay and commerce. World and input state stay local.
 *
 * @author Simon Tian
 */
public final class PlayerState {
    private final Equipment equipment;
    private final Wallet wallet;
    private final VacuumStorage vacuums = new VacuumStorage();

    public PlayerState(ToolCatalog catalog) {
        this(new Equipment(catalog), new Wallet());
    }

    public PlayerState(Equipment equipment, Wallet wallet) {
        this.equipment = Objects.requireNonNull(equipment);
        this.wallet = Objects.requireNonNull(wallet);
    }

    public Equipment equipment() {
        return equipment;
    }

    public Wallet wallet() {
        return wallet;
    }

    public VacuumStorage vacuums() {
        return vacuums;
    }
}
