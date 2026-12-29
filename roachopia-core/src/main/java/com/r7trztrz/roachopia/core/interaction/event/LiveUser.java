package com.r7trztrz.roachopia.core.interaction.event;

import java.util.Objects;
import java.util.Optional;

/**
 * Transient viewer identity. Adapters must distinguish ID namespaces such as UID and open ID.
 * An absent ID cannot be used to group viewers, even if two anonymous values compare equal.
 *
 * @author Simon Tian
 */
public record LiveUser(Optional<String> id, Optional<String> name) {
    private static final LiveUser ANONYMOUS = new LiveUser(Optional.empty(), Optional.empty());

    public LiveUser {
        id = Objects.requireNonNull(id, "id").map(String::strip)
                .filter(value -> !value.isEmpty() && !value.equals("0"));
        name = Objects.requireNonNull(name, "name").map(String::strip)
                .filter(value -> !value.isEmpty() && !value.contains("*"));
        if (id.isEmpty()) {
            name = Optional.empty();
        }
    }

    public static LiveUser anonymous() {
        return ANONYMOUS;
    }

    /** Accept missing platform fields without attributing a masked name to a viewer. */
    public static LiveUser identified(String id, String name) {
        var user = new LiveUser(Optional.ofNullable(id), Optional.ofNullable(name));
        return user.isAnonymous() ? anonymous() : user;
    }

    public boolean isAnonymous() {
        return id.isEmpty();
    }

    @Override
    public String toString() {
        return isAnonymous() ? "LiveUser[anonymous]" : "LiveUser[identified]";
    }
}
