package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.loop.GameLoop;
import com.r7trztrz.roachopia.desktop.overlay.ToolSurface;
import javafx.geometry.Point2D;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

import java.io.IOException;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

/**
 * Replays a reference gesture or drives the same local tool surface with live input.
 * Reverse seeks reconstruct the scene and replay all input edges in order.
 *
 * @author Simon Tian
 */
final class InteractionPreview {
    static final int WIDTH = 480;
    static final int HEIGHT = 300;
    private static final int FPS = 60;
    private static final int PRESS = 9;
    private final ToolCatalog catalog;
    private final ToolSurface surface;
    private final Consumer<String> result;
    private final GameLoop clock = new GameLoop(this::tick);
    private GameWorld world;
    private ToolAnimations animation;
    private ToolId id;
    private ToolSpec spec;
    private boolean manual;
    private boolean miss;
    private boolean show = true;
    private int frame;
    private int release;
    private Point2D pointer;

    InteractionPreview(RoachAssets roaches, ToolAssets assets, ToolCatalog catalog,
                       Consumer<String> result) throws IOException {
        this.catalog = catalog;
        this.result = result;
        surface = new ToolSurface(WIDTH, HEIGHT, roaches, assets);
        surface.setId("interaction");
        surface.setOnMouseMoved(event -> pointer = local(event));
        surface.setOnMouseDragged(event -> {
            pointer = local(event);
            surface.drag(pointer);
        });
        surface.setOnMousePressed(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                pointer = local(event);
                surface.press(pointer);
                tick(0);
            }
        });
        surface.setOnMouseReleased(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                pointer = local(event);
                tick(0);
                surface.release();
                tick(0);
            }
        });
        surface.setOnMouseExited(event -> {
            if (!event.isPrimaryButtonDown()) {
                pointer = null;
            }
        });
    }

    private Point2D local(MouseEvent event) {
        return surface.sceneToLocal(event.getSceneX(), event.getSceneY());
    }

    ToolSurface surface() {
        return surface;
    }

    double configure(ToolId id, ToolAnimations animation, boolean miss, boolean manual) {
        stop();
        this.id = id;
        this.animation = animation;
        this.manual = manual;
        this.miss = miss && !manual;
        spec = catalog.get(id).spec();
        surface.setMouseTransparent(!manual);
        reset();
        if (manual) {
            clock.start();
        }
        double tail = id.category() == ToolCategory.CLEANING ? animation.cleaning().particleSeconds()
                : Math.max(animation.vacuum().travelSeconds(), animation.vacuum().ejectSeconds());
        return (double) release / FPS + tail + .15;
    }

    private void reset() {
        frame = 0;
        world = new GameWorld(WIDTH, HEIGHT, GameWorldConfig.DEFAULT, new Random(34));
        var equipment = new Equipment(catalog);
        for (var item : catalog.toolsIn(id.category())) {
            if (!equipment.owns(item.id())) {
                equipment.unlock(item.id());
            }
            if (item.id() == id) {
                break;
            }
        }
        seed();
        surface.bind(world, equipment, id.category(), animation, new Random(1));
        pointer = manual ? null : position(0);
        surface.advance(0, pointer);
        draw();
    }

    private void seed() {
        release = PRESS + 72;
        if (id.category() == ToolCategory.CLEANING) {
            body(240, 155, true);
            if (manual || id == ToolId.CLEANING_SPRAY) {
                body(144, 155, true);
                body(336, 155, true);
            }
            if (spec instanceof ToolSpec.WipeSpec wipe) {
                int durability = world.stains().get(0).durability();
                release = PRESS + 16 * ((durability + wipe.power() - 1) / wipe.power());
            } else if (spec instanceof ToolSpec.ScrubSpec scrub) {
                release = PRESS + (int) Math.ceil(scrub.contactSeconds() * FPS) + 15;
            } else {
                release = PRESS + 34;
            }
        } else if (spec instanceof ToolSpec.VacuumSpec vacuum) {
            int count = vacuum.capacity() + (vacuum.autoEject() ? 3 : 0);
            for (int i = 0; i < count; i++) {
                double angle = i * 2.4;
                double r = Math.sqrt((i + 1.0) / count) * (vacuum.radius() + 8);
                body(230 + r * Math.cos(angle), 155 + r * Math.sin(angle), false);
            }
            release = PRESS + (int) Math.ceil(count * vacuum.intakeIntervalSeconds() * FPS) + 8;
        } else if (spec instanceof ToolSpec.ScoopSpec scoop) {
            for (int i = 0; i < scoop.capacity(); i++) {
                body(111 + 57 * i, 155 + (i % 2) * 17, false);
            }
        } else if (spec instanceof ToolSpec.GrabSpec grab) {
            body(165, 166, false);
            if (grab.capacity() > 1) {
                body(190, 145, false);
            }
        }
        world.update(Corpse.DEATH_DURATION_SECONDS);
        if (id.category() == ToolCategory.CLEANING) {
            for (var corpse : List.copyOf(world.corpses())) {
                world.collectCorpse(corpse.id()).orElseThrow();
            }
        }
    }

    private void body(double x, double y, boolean stain) {
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(x, y, world.corpses().size() * 67 % 360);
        world.killRoach(roach.id(), stain ? ToolId.SLIPPER : ToolId.INSECTICIDE, stain).orElseThrow();
    }

    private Point2D position(int index) {
        int elapsed = Math.max(0, index - PRESS);
        double t = Math.min(1, (double) elapsed / (release - PRESS));
        double x = 240;
        double y = 155;
        if (spec instanceof ToolSpec.WipeSpec) {
            x -= 42 * Math.cos(elapsed * Math.PI / 16);
        } else if (spec instanceof ToolSpec.GrabSpec) {
            x = 177 + 150 * t;
            y -= 41 * Math.sin(Math.PI * t);
        } else if (spec instanceof ToolSpec.ScoopSpec) {
            x = 90 + 270 * t;
        } else if (spec instanceof ToolSpec.VacuumSpec) {
            x = 230;
        }
        if (miss) {
            return new Point2D(spec instanceof ToolSpec.WipeSpec ? x : 42, 42);
        }
        double retreat = Math.min(1, Math.max(0, index - release) / 12.0);
        return new Point2D(x + (x > 300 ? -110 : 107) * retreat, y + 55 * retreat);
    }

    void seek(double seconds) {
        if (manual) {
            return;
        }
        int target = (int) Math.floor(seconds * FPS + 1e-8);
        if (target < frame) {
            reset();
        }
        while (frame < target) {
            frame++;
            pointer = position(frame);
            surface.advance(1.0 / FPS, pointer);
            if (frame == PRESS || id == ToolId.CLEANING_SPRAY && frame == PRESS + 30) {
                surface.press(pointer);
                surface.advance(0, pointer);
            }
            if (frame == release || id == ToolId.CLEANING_SPRAY && frame == PRESS + 4) {
                surface.release();
                surface.advance(0, pointer);
            }
        }
        draw();
    }

    void eject() {
        if (manual && id == ToolId.POWER_VACUUM) {
            surface.eject();
            draw();
        }
    }

    void cancelInput() {
        if (manual) {
            pointer = null;
            tick(0);
            surface.release();
        }
    }

    void stop() {
        clock.stop();
        if (manual) {
            surface.release();
        }
        manual = false;
    }

    private void tick(double seconds) {
        surface.advance(seconds, pointer);
        draw();
    }

    void showTool(boolean visible) {
        show = visible;
        if (world != null) {
            draw();
        }
    }

    private void draw() {
        surface.render(show || manual);
        var state = surface.frame();
        if (id.category() == ToolCategory.CLEANING) {
            int remaining = world.stains().stream().mapToInt(stain -> stain.durability()).sum();
            result.accept("污渍  " + world.stains().size() + "   ·   耐久  " + remaining);
        } else if (spec instanceof ToolSpec.VacuumSpec) {
            result.accept("机内  " + state.vacuumLoad() + "   ·   罐  " + world.canisters().size());
        } else {
            result.accept("携带  " + state.carried().size() + "   ·   地面  " + world.corpses().size());
        }
    }
}
