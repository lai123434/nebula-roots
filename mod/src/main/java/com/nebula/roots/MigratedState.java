package com.nebula.roots;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Nebula Roots 1.5.1（1.5.5 改成即时写盘）—— 记录已经整理过的树干基部坐标（long = BlockPos.asLong）。
 *
 * 1.5.1–1.5.4 用的是 PersistentState（存在 data/…dat），只在「世界保存」时才写盘：
 * 实测无头客户端每轮 2–3 分钟就被结束，从没等到过一次世界保存 → 状态文件从来没生成过，
 * 每次进存档全部树又重新检查/重摆（浪费 + 日志刷屏）。
 * 1.5.5 改成自己写一个纯文本文件（世界目录下 nebula_roots_migrated_v3.txt），
 * RootRepair 每 60 tick 发现有新登记就整份重写（tmp + 原子移动），游戏被强杀也不丢（最多丢 3 秒）。
 */
public final class MigratedState {
    private static final String FILE_NAME = "nebula_roots_migrated_v3.txt";
    private static final MigratedState INSTANCE = new MigratedState();

    private final LongOpenHashSet trees = new LongOpenHashSet();
    private boolean loaded = false;
    private boolean dirty = false;

    private MigratedState() {
    }

    public static MigratedState get(ServerWorld world) {
        INSTANCE.ensureLoaded(world);
        return INSTANCE;
    }

    private void ensureLoaded(ServerWorld world) {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            Path f = file(world);
            if (Files.exists(f)) {
                for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                    try {
                        trees.add(Long.parseLong(line.trim()));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static Path file(ServerWorld world) {
        return world.getServer().getSavePath(WorldSavePath.ROOT).resolve(FILE_NAME);
    }

    public boolean isMigrated(long key) {
        return trees.contains(key);
    }

    public void mark(long key) {
        if (trees.add(key)) {
            dirty = true;
        }
    }

    /** 有新登记就整份写盘（先写 .tmp 再原子替换，避免写一半被杀文件坏掉）。 */
    public void flush(ServerWorld world) {
        if (!dirty) {
            return;
        }
        try {
            Path f = file(world);
            Path tmp = f.resolveSibling(FILE_NAME + ".tmp");
            StringBuilder sb = new StringBuilder(trees.size() * 20);
            for (long l : trees) {
                sb.append(l).append('\n');
            }
            Files.write(tmp, sb.toString().getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception e) {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            }
            dirty = false;
        } catch (Exception ignored) {
        }
    }
}
