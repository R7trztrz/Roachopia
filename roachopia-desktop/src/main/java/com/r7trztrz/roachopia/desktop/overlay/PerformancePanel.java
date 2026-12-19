package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.behavior.MouseProximity;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.performance.FrameMetrics;
import com.r7trztrz.roachopia.desktop.performance.RuntimeMetrics;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Read-only developer overlay. Only the FX thread accesses scene nodes and
 * frame statistics. A worker publishes immutable JVM snapshots independently.
 *
 * @author Simon Tian
 */
final class PerformancePanel extends VBox {
    private static final long REFRESH_NANOS = 500_000_000L;
    private static final String UNAVAILABLE = "—";

    private final Label fps = value("fps");
    private final Label frame = value("frame");
    private final Label p99 = value("p99");
    private final Label logic = value("logic");
    private final Label animation = value("animation");
    private final Label submission = value("submission");
    private final Label population = value("population");
    private final Label nearby = value("nearby");
    private final Label cpu = value("cpu");
    private final Label heap = value("heap");
    private final Label gc = value("gc");
    private final Label canvas = value("canvas");
    private long lastRefresh;
    private ScheduledExecutorService worker;
    private AtomicReference<RuntimeMetrics> latest;

    PerformancePanel() {
        super(5);
        setId("performance-panel");
        setMouseTransparent(true);
        setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
        Label shortcut = new Label("F3");
        shortcut.getStyleClass().add("shortcut");
        var header = row("性能监测", shortcut);
        header.getStyleClass().add("panel-header");
        getChildren().addAll(header, new Separator(),
                row("帧率 / 上限", fps), row("平均帧间隔", frame), row("P99 帧间隔", p99),
                new Separator(), row("逻辑更新", logic), row("动画计算", animation),
                row("绘制提交", submission), new Separator(),
                row("蟑螂数量", population), row("感知到鼠标", nearby),
                row("进程 CPU", cpu), row("堆内存", heap),
                row("累计 GC", gc), row("画布尺寸", canvas));
    }

    void start(FrameMetrics metrics, GameWorld world, int limit) {
        // On Windows, querying process CPU usage can block for many frame intervals.
        worker = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "roachopia-runtime-metrics");
            thread.setDaemon(true);
            return thread;
        });
        // A slow read from a previous session must never overwrite the new session.
        var session = new AtomicReference<RuntimeMetrics>();
        latest = session;
        worker.scheduleAtFixedRate(() -> session.set(RuntimeMetrics.sample()),
                0, REFRESH_NANOS, TimeUnit.NANOSECONDS);
        refresh(metrics, world, limit);
    }

    void stop() {
        worker.shutdownNow();
    }

    RuntimeMetrics latestRuntime() {
        return latest.get();
    }

    void refreshIfDue(FrameMetrics metrics, GameWorld world, int limit) {
        if (System.nanoTime() - lastRefresh >= REFRESH_NANOS) {
            refresh(metrics, world, limit);
        }
    }

    void refresh(FrameMetrics metrics, GameWorld world, int limit) {
        lastRefresh = System.nanoTime();
        var stats = metrics.snapshot();
        var runtime = latestRuntime();
        boolean ready = stats.samples() > 0;
        fps.setText((ready ? decimal(stats.fps(), "%.1f") : UNAVAILABLE) + " / " + limit);
        frame.setText(ready ? decimal(stats.frameMs(), "%.2f ms") : UNAVAILABLE);
        p99.setText(ready ? decimal(stats.p99Ms(), "%.2f ms") : UNAVAILABLE);
        logic.setText(ready ? decimal(stats.logicMs(), "%.3f ms") : UNAVAILABLE);
        animation.setText(ready ? decimal(stats.animationMs(), "%.3f ms") : UNAVAILABLE);
        submission.setText(ready ? decimal(stats.submissionMs(), "%.3f ms") : UNAVAILABLE);
        population.setText(world.roaches().size() + " / " + world.config().maxRoaches());
        long nearbyCount = world.roaches().stream()
                .filter(roach -> roach.mouseProximity() != MouseProximity.OUTSIDE).count();
        nearby.setText(nearbyCount + " 只");
        canvas.setText(Math.round(world.width()) + " × " + Math.round(world.height()));
        if (runtime == null) {
            cpu.setText(UNAVAILABLE);
            heap.setText(UNAVAILABLE);
            gc.setText(UNAVAILABLE);
            return;
        }
        cpu.setText(decimal(runtime.processCpuPercent(), "%.1f%%"));
        heap.setText(decimal(runtime.heapBytes() / 1048576.0, "%.1f MiB"));
        String count = runtime.collections() < 0 ? UNAVAILABLE : runtime.collections() + " 次";
        String millis = runtime.gcMillis() < 0 ? UNAVAILABLE : runtime.gcMillis() + " ms";
        gc.setText(count + " / " + millis);
    }

    private static String decimal(double number, String pattern) {
        return number < 0 ? UNAVAILABLE : String.format(Locale.ROOT, pattern, number);
    }

    private static Label value(String name) {
        Label label = new Label();
        label.setId("performance-" + name);
        label.getStyleClass().add("reading");
        return label;
    }

    private static HBox row(String title, Label reading) {
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(6, new Label(title), spacer, reading);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }
}
