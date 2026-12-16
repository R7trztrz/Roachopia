package com.r7trztrz.roachopia.desktop.performance;

import java.lang.management.ManagementFactory;

/**
 * Low-frequency JVM readings. GC totals are cumulative since JVM startup.
 * Unsupported process CPU or GC readings use -1.
 *
 * @author Simon Tian
 */
public record RuntimeMetrics(double processCpuPercent, long heapBytes, long collections, long gcMillis) {
    public static RuntimeMetrics sample() {
        var os = ManagementFactory.getOperatingSystemMXBean();
        double load = os instanceof com.sun.management.OperatingSystemMXBean bean
                ? bean.getProcessCpuLoad() : -1;
        long heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
        long count = 0;
        long time = 0;
        var collectors = ManagementFactory.getGarbageCollectorMXBeans();
        for (var gc : collectors) {
            long events = gc.getCollectionCount();
            long millis = gc.getCollectionTime();
            count = count < 0 || events < 0 ? -1 : count + events;
            time = time < 0 || millis < 0 ? -1 : time + millis;
        }
        return new RuntimeMetrics(load < 0 ? -1 : 100 * load, heap,
                collectors.isEmpty() ? -1 : count, collectors.isEmpty() ? -1 : time);
    }
}
