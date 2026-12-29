package com.nebula.roots;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * Nebula Roots 1.5.3 —— 旧存档树根整理（迁移）。
 *
 * 1.1–1.4 生成的区域里，每棵树周围是「3×3 一圈 8 块」旧树根。用户要求「每条树根连续占 5 格」，
 * 只改世界生成只能影响新区块，所以玩家附近逐区块迁移：
 *   ① 以「树干基部」为单位（自然土正上方的原木 + 树冠检查）判断一棵树要不要迁移：
 *        · 一圈（3×3、同层+上一层）同种 *_wood ≥ 6 → 旧环形根；
 *        · 或一圈有根块、但没有任何一条根向外连续延伸 ≥ 4 格 → 旧根/半旧根（含被邻树迁移清掉一半的残环）；
 *   ② 要迁移 → 清掉树干周围半径 3、上下 1 格内的同种树根块，再用 1.5.x 的「长根」规则重摆
 *      （普通树 1–3 条、巨樱花 4 条，每条 5 格，贴地不悬空；方向/条数由树干坐标哈希决定，结果固定）；
 *      迁移过的树干记进 {@link MigratedState}（跨存档），每棵只迁一次；
 *   ③ 还没登记的旧根块（找不到树干的悬空孤儿、1.5.0 遗留个别悬空块）：脚下没支撑就清掉（不掉落）；
 *   ④ 已经是长根形态（有 ≥4 格长根链）的树不动。
 *
 * 1.5.1 相对 1.5.0 的修复：1.5.0 靠「扫到根块 → 倒查树干 → ring≥6」逐块触发，同一棵树的根块会被
 * 邻近树的迁移提前清掉一部分，ring 掉到 6 以下就整棵跳过（实测老存档只迁了 ~92%，剩 19 棵残环）；
 * 另外 findBase 只看 y±1，坡上树干基部比根低 2–3 格就找不到。现在改成以树干为单位 + 找基部下探 y−3。
 */
public final class RootRepair {
    private static final Logger LOG = LoggerFactory.getLogger("nebula_roots");
    /** 玩家周围多少区块内整理。 */
    private static final int RADIUS_CHUNKS = 8;
    /** 每 tick 最多处理几个区块（控制卡顿）。 */
    private static final int CHUNKS_PER_TICK = 3;
    /** 每个世界会话最多记多少已扫区块（超过就清空重来，防止无限占内存）。 */
    private static final int MAX_MEMORY = 40000;

    private static final ArrayDeque<Long> QUEUE = new ArrayDeque<>();
    private static final Set<Long> QUEUED = new HashSet<>();
    private static final Set<Long> DONE = new HashSet<>();
    private static int convertedTrees = 0;
    private static int removedFloating = 0;
    private static final boolean DEBUG_SCAN = Boolean.getBoolean("nebulaRoots.debugScan");
    private static long lastReportTick = -1000;

    private RootRepair() {
    }

    public static void register() {
        ServerTickEvents.END_WORLD_TICK.register(RootRepair::onWorldTick);
    }

    private static void onWorldTick(ServerWorld world) {
        if (world.getRegistryKey() != World.OVERWORLD) {
            return;
        }
        // 1) 把玩家周围区块排进队列（每会话只扫一次；没加载的区块会掉队后在下一 tick 重新入队）
        for (ServerPlayerEntity player : world.getPlayers()) {
            int pcx = player.getBlockX() >> 4;
            int pcz = player.getBlockZ() >> 4;
            for (int dx = -RADIUS_CHUNKS; dx <= RADIUS_CHUNKS; dx++) {
                for (int dz = -RADIUS_CHUNKS; dz <= RADIUS_CHUNKS; dz++) {
                    long key = ChunkPos.toLong(pcx + dx, pcz + dz);
                    if (DONE.contains(key) || !QUEUED.add(key)) {
                        continue;
                    }
                    QUEUE.add(key);
                }
            }
        }
        // 2) 每 tick 限量处理已加载区块
        for (int i = 0; i < CHUNKS_PER_TICK && !QUEUE.isEmpty(); i++) {
            long key = QUEUE.poll();
            QUEUED.remove(key);
            if (DONE.contains(key)) {
                continue;
            }
            int cx = ChunkPos.getPackedX(key);
            int cz = ChunkPos.getPackedZ(key);
            WorldChunk chunk;
            try {
                chunk = world.getChunkManager().getWorldChunk(cx, cz);
            } catch (Exception e) {
                chunk = null; // 还没加载好：下一 tick 重新排队
            }
            if (chunk == null) {
                continue;
            }
            try {
                scanChunk(world, chunk);
            } catch (Exception e) {
                LOG.warn("nebula_roots 旧树根整理出错 chunk=({},{}): {}", cx, cz, e.toString());
            }
            DONE.add(key);
        }
        if (DONE.size() > MAX_MEMORY) {
            DONE.clear();
            QUEUED.clear();
            QUEUE.clear();
        }
        // 3) 有改动时每 20 秒汇报一次
        long now = world.getTime();
        if ((convertedTrees > 0 || removedFloating > 0) && now - lastReportTick > 400) {
            lastReportTick = now;
            LOG.info("[NebulaRoots] 旧树根整理：环形根→长根 {} 棵，清除悬空/残留根 {} 块", convertedTrees, removedFloating);
            convertedTrees = 0;
            removedFloating = 0;
        }
        // 4) 1.5.5：登记表每 3 秒发现有新条目就立刻写盘（不再等世界保存——无头/秒退存档等不到保存会整轮白干）
        if (now % 60 == 0) {
            MigratedState.get(world).flush(world);
        }
    }

    private static void scanChunk(ServerWorld world, WorldChunk chunk) {
        MigratedState migrated = MigratedState.get(world);
        int dbgBases = 0, dbgConv0 = convertedTrees;
        ChunkPos cp = chunk.getPos();
        int bx = cp.getStartX();
        int bz = cp.getStartZ();
        BlockPos.Mutable p = new BlockPos.Mutable();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = bx + lx, wz = bz + lz;
                int top = world.getTopY(Heightmap.Type.WORLD_SURFACE, wx, wz);
                // 1.5.2：下探深度 30 → 96（头顶有玩家搭的跑道/高台时 heightmap 顶在半空，30 格够不着地面）。
                // 1.5.3：不再「先找自然土再看上面一格」——直接自上而下找「原木 + 脚下是实地（isTreeGround）」的基部，
                //        树干长在沙子/砂砾等非 SOILS 地面上的树也能认出来；顺路把这一列里的树根块交给兜底清理。
                int minScanY = Math.max(world.getBottomY() + 1, top - 96);
                boolean baseFound = false;
                for (int y = top; y >= minScanY; y--) {
                    p.set(wx, y, wz);
                    BlockState st = chunk.getBlockState(p);
                    Block b = st.getBlock();
                    if (!baseFound && RootLayout.ROOT_FOR_LOG.containsKey(b)) {
                        p.set(wx, y - 1, wz);
                        if (RootLayout.isTreeGround(chunk.getBlockState(p))) {
                            baseFound = true;
                            BlockPos base = new BlockPos(wx, y, wz);
                            if (RootLayout.hasCanopy(world, base)) {
                                dbgBases++;
                                handleTree(world, base, migrated, b);
                            }
                        }
                    }
                    if (RootLayout.ROOT_BLOCKS.contains(b)) {
                        handleStrayWood(world, migrated, new BlockPos(wx, y, wz));
                    }
                }
            }
        }
        if (DEBUG_SCAN) {
            LOG.info("[NebulaRoots:dbg] scan ({},{}) bases={} conv={}", cp.x, cp.z, dbgBases, convertedTrees - dbgConv0);
        }
    }

    /**
     * 以树干基部为单位判断/执行迁移。1.5.3 起不再靠「记过就不管」也不能全靠启发式：
     *   · 一圈 3×3×(dy0,1) 里一块同种树根都没有 → 不是旧根树（新树/无根树），跳过；
     *   · 「干净长根形态」= 贴着树干的每一块根都是某条一直走到第 5 格的长根的第一格，且没有多余的贴树干根块
     *     → 已经是 1.5.x 长根，登记一下即可；
     *   · 其余（旧环形根、被邻树清掉半圈的残环、世界生成时被区块边界截短的短根、1.5.0 残留）→ 重摆；
     * 重摆是确定性的（条数/方向由树干坐标哈希决定），同一棵树重摆结果完全一样。
     */
    private static void handleTree(ServerWorld world, BlockPos base, MigratedState migrated, Block log) {
        Block wood = RootLayout.ROOT_FOR_LOG.get(log);
        if (wood == null) {
            return;
        }
        long key = base.asLong();
        if (migrated.isMigrated(key)) {
            return;
        }
        int ring = countRing(world, base, wood);
        if (ring == 0) {
            return;
        }
        if (isCleanLongRoots(world, base, wood)) {
            migrated.mark(key);
            return;
        }
        convert(world, base, wood);
        migrated.mark(key);
        convertedTrees++;
    }

    /** 单块树根的兜底处理：倒查树干 → 交给 handleTree；找不到树干（孤儿根）且悬空 → 清掉。 */
    private static void handleStrayWood(ServerWorld world, MigratedState migrated, BlockPos pos) {
        BlockState st = world.getBlockState(pos);
        Block wood = st.getBlock();
        Block log = RootLayout.LOG_FOR_ROOT.get(wood);
        if (log == null) {
            return;
        }
        BlockPos base = findBase(world, pos, log);
        if (base != null) {
            handleTree(world, base, migrated, log);
            // 这棵树已迁移/已登记时 handleTree 不再动它；此刻这块根若还悬空（旧版遗留残块）也清掉
            if (world.getBlockState(pos).getBlock() == wood && !RootLayout.isSupport(world, pos.down())) {
                world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
                removedFloating++;
            }
            return;
        }
        // 找不到树干：脚下没支撑的悬空块清掉（不删贴地的，可能是玩家自己摆的木头）
        if (!RootLayout.isSupport(world, pos.down())) {
            world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
            removedFloating++;
        }
    }

    /** 在自己周围 ±3 格、y 下探 3 格内找「下面压着自然土的同种原木」= 树干基部（最近的优先）。 */
    private static BlockPos findBase(ServerWorld world, BlockPos pos, Block log) {
        BlockPos best = null;
        int bestD = Integer.MAX_VALUE;
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int d = Math.abs(dx) + Math.abs(dz);
                if (d > 4 || d >= bestD) {
                    continue;
                }
                for (int dy = 0; dy >= -3; dy--) {
                    m.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
                    if (world.getBlockState(m).getBlock() != log) {
                        continue; // 原木可能是树干中段：继续往下找基部
                    }
                    if (RootLayout.isTreeGround(world.getBlockState(m.down()))) {
                        best = m.toImmutable();
                        bestD = d;
                        break;
                    }
                }
            }
        }
        return best;
    }

    /**
     * 树干基部 3×3 一圈（下一层 / 同层 / 上一层，去掉树干自己那一列）里的同种树根块数量。
     * 1.5.4：之前只看 dy 0 / +1 两层——长根贴树干的第一格如果顺坡往下 1 格（dy=−1）就数不到，
     * 「干净长根」判定会把它当成多余/缺失而反复重摆；现在把下一层也算进来。
     */
    private static int countRing(ServerWorld world, BlockPos base, Block wood) {
        int c = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                for (int dy = -1; dy <= 1; dy++) {
                    if (world.getBlockState(base.add(dx, dy, dz)).getBlock() == wood) {
                        c++;
                    }
                }
            }
        }
        return c;
    }

    /**
     * 是不是「干净的长根形态」（1.5.3 新判定）：
     *   · 3×3×(dy0,1) 里的同种树根数 c ∈ [1,4]（普通树 1–3 条、巨樱花 4 条）；
     *   · 每块贴着树干的根块都必须有后续：沿该方向往外第 2..5 格连续有同种根（每步高度 ±1）；
     *   · 贴树干的根块数 == 实际能走到第 5 格的长根条数（没有「多余的一圈块」）。
     */
    private static boolean isCleanLongRoots(ServerWorld world, BlockPos base, Block wood) {
        int ring = countRing(world, base, wood);
        if (ring < 1 || ring > 4) {
            return false;
        }
        int chains = 0;
        for (Direction d : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            for (int dy = 1; dy >= -1; dy--) {
                BlockPos first = base.add(d.getOffsetX(), dy, d.getOffsetZ());
                if (world.getBlockState(first).getBlock() != wood) {
                    continue;
                }
                if (!chainReaches(world, base, wood, d, base.getY() + dy, RootLayout.ROOT_LENGTH)) {
                    return false;
                }
                chains++;
            }
        }
        return chains == ring;
    }

    /** 从贴树干的第 1 格（cy 高度）起，沿方向 d 往外走第 2..steps 格，每步高度 0/±1，必须全是同种树根。 */
    private static boolean chainReaches(ServerWorld world, BlockPos base, Block wood, Direction d, int cy, int steps) {
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int step = 2; step <= steps; step++) {
            int found = Integer.MIN_VALUE;
            for (int ddy : new int[]{0, -1, 1}) {
                m.set(base.getX() + d.getOffsetX() * step, cy + ddy, base.getZ() + d.getOffsetZ() * step);
                if (world.getBlockState(m).getBlock() == wood) {
                    found = cy + ddy;
                    break;
                }
            }
            if (found == Integer.MIN_VALUE) {
                return false;
            }
            cy = found;
        }
        return true;
    }

    /**
     * 把一棵树的旧环形根换成长根。
     * 1.5.4：不再「半径 3 内同种木块全清」——实测密林里相邻两棵树只隔 2–3 格，A 的重摆会把 B 刚摆好的
     * 第 5 格长根也清掉（(-311,64,-375) 东侧长根就被 2 格外的 (-303,63,-375) 清没了）。
     * 现在只清：① 贴着树干的 3×3×(dy −1..1) 一圈；② 顺着 4 个方向连着树干往外 2–3 格的旧残段
     * （沿「每步高度 ±1」的走法追 2 步）——自己的残根清干净，别人的长根不碰。
     */
    private static void convert(ServerWorld world, BlockPos base, Block wood) {
        java.util.List<BlockPos> clear = new java.util.ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos q = base.add(dx, dy, dz);
                    if (world.getBlockState(q).getBlock() == wood) {
                        clear.add(q);
                    }
                }
            }
        }
        for (Direction d : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            int y = Integer.MIN_VALUE;
            for (int dy = 1; dy >= -1; dy--) {
                BlockPos q = base.add(d.getOffsetX(), dy, d.getOffsetZ());
                if (world.getBlockState(q).getBlock() == wood) {
                    y = base.getY() + dy;
                    break;
                }
            }
            if (y == Integer.MIN_VALUE) {
                continue;
            }
            for (int step = 2; step <= 3; step++) {
                int found = Integer.MIN_VALUE;
                for (int ddy : new int[]{0, -1, 1}) {
                    BlockPos q = new BlockPos(base.getX() + d.getOffsetX() * step, y + ddy, base.getZ() + d.getOffsetZ() * step);
                    if (world.getBlockState(q).getBlock() == wood) {
                        found = y + ddy;
                        break;
                    }
                }
                if (found == Integer.MIN_VALUE) {
                    break;
                }
                y = found;
                clear.add(new BlockPos(base.getX() + d.getOffsetX() * step, y, base.getZ() + d.getOffsetZ() * step));
            }
        }
        for (BlockPos q : clear) {
            world.setBlockState(q, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
        }
        int count = isGiantCherry(world, base) ? 4 : RootLayout.rootCount(base);
        RootLayout.placeRoots(world, base, wood, count, RootLayout.ROOT_LENGTH,
                base.getX() - 8, base.getX() + 8, base.getZ() - 8, base.getZ() + 8);
    }

    /** 巨樱花树：樱花原木、正上方连续 9 格以上还是樱花原木（普通樱花树只有 4–6 格）。 */
    private static boolean isGiantCherry(ServerWorld world, BlockPos base) {
        if (world.getBlockState(base).getBlock() != Blocks.CHERRY_LOG) {
            return false;
        }
        int n = 0;
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int dy = 1; dy <= 12; dy++) {
            m.set(base.getX(), base.getY() + dy, base.getZ());
            BlockState st = world.getBlockState(m);
            if (st.getBlock() == Blocks.CHERRY_LOG) {
                n++;
            } else {
                break;
            }
        }
        return n >= 9;
    }
}
