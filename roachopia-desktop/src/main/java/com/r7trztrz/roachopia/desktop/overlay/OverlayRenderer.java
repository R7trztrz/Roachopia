package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.performance.FrameMetrics;
import com.r7trztrz.roachopia.desktop.render.GameRenderer;
import javafx.scene.canvas.Canvas;

/**
 * Composes the world, sealed loads, intake flights and tools in the same order on every surface.
 *
 * @author Simon Tian
 */
final class OverlayRenderer {
    private final GameRenderer scene;
    final ToolRenderer sprites;
    final VacuumEffects vacuum;
    final CarryView carry;
    final CanisterRenderer cans;

    OverlayRenderer(Canvas canvas, GameRenderer scene, ToolAssets assets, ToolAnimations animations) {
        this.scene = scene;
        sprites = new ToolRenderer(canvas, assets, animations);
        carry = new CarryView(assets, scene, animations);
        vacuum = new VacuumEffects(canvas, scene, animations.vacuum());
        cans = new CanisterRenderer(canvas, assets, animations.vacuum());
    }

    void advance(double now) {
        sprites.advance(now);
        vacuum.advance(now);
    }

    void render(GameWorld world, ToolController tools, ToolFrame frame, FrameMetrics metrics) {
        scene.render(world, metrics);
        cans.render(world, tools.canisterDrag().orElse(null));
        vacuum.render(frame);
        sprites.render(frame, carry);
    }

    void clear() {
        sprites.clear();
        vacuum.clear();
        carry.setVisible(false);
        cans.setVisible(false);
    }
}
