package com.nebula.roots;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.GlowLichenBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.PillarBlock;
import net.minecraft.block.PlantBlock;
import net.minecraft.block.VineBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.WorldAccess;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Nebula Roots 1.5.0 —— 「长根」布局（用户 2026-12-26 反馈）：
 *
 * 用户原话：「不是周围围一圈就只有一个，一个占据一个的树根占据周围 5 个格，不是他们一共周围围一圈那种破树根」。
 * 所以 1.5.0 把 1.1–1.4 的「树干周围 3×3 一圈 8 块」彻底改成：
 *   · 每棵树从树干基部向外放射 1–3 条长根（巨樱花 4 条），每条根从树干旁边开始、连续向外延伸 {@link #ROOT_LENGTH} = 5 格；
 *   · 根贴着地面走：同高放不下就顺坡下 1 格 / 上 1 格（每步最多 ±1），绝不放悬空块、不进水、不穿实心方块；
 *   · 朝向、条数都由树干坐标哈希决定 → 同一棵树每次算出来一样（旧存档迁移也能复现同一条根）；
 *   · 每格根的朝向轴（Y/X/Z）也按坐标哈希随机，配合材质包 12 个盘根变体。
 *
 * 同时给 TreeRootsFeature / GiantCherryFeature / RootRepair 三个调用方共用：
 * 原木↔树根映射、自然土集合、可替换判断、支撑判断、树冠判断。
 */
public final class RootLayout {
    private RootLayout() {
    }

    /** 一条树根连续占几格。 */
    public static final int ROOT_LENGTH = 5;

    /** 原木 → 树根块（*_wood） */
    public static final Map<Block, Block> ROOT_FOR_LOG = new HashMap<>();
    /** 树根块 → 原木（迁移时反查树种） */
    public static final Map<Block, Block> LOG_FOR_ROOT = new HashMap<>();
    /** 8 种树根块（*_wood） */
    public static final Set<Block> ROOT_BLOCKS = new HashSet<>();
    /** 树根底部允许踩着的自然土方块 */
    public static final Set<Block> SOILS = new HashSet<>();

    static {
        put(Blocks.OAK_LOG, Blocks.OAK_WOOD);
        put(Blocks.SPRUCE_LOG, Blocks.SPRUCE_WOOD);
        put(Blocks.BIRCH_LOG, Blocks.BIRCH_WOOD);
        put(Blocks.JUNGLE_LOG, Blocks.JUNGLE_WOOD);
        put(Blocks.ACACIA_LOG, Blocks.ACACIA_WOOD);
        put(Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_WOOD);
        put(Blocks.MANGROVE_LOG, Blocks.MANGROVE_WOOD);
        put(Blocks.CHERRY_LOG, Blocks.CHERRY_WOOD);

        SOILS.add(Blocks.GRASS_BLOCK);
        SOILS.add(Blocks.DIRT);
        SOILS.add(Blocks.COARSE_DIRT);
        SOILS.add(Blocks.PODZOL);
        SOILS.add(Blocks.ROOTED_DIRT);
        SOILS.add(Blocks.MYCELIUM);
        SOILS.add(Blocks.MOSS_BLOCK);
        SOILS.add(Blocks.MUD);
    }

    private static void put(Block log, Block root) {
        ROOT_FOR_LOG.put(log, root);
        LOG_FOR_ROOT.put(root, log);
        ROOT_BLOCKS.add(root);
    }

    /**
     * 1.5.3：判定「这块方块能不能当树干基部脚下的地」。
     * 旧版只认 {@link #SOILS}（草方块/泥土/…），树干长在沙滩/砂砾/石头上的树（实测 (-214,63,-303) 长在沙子上）
     * 就会被漏掉。现在放宽成「不透明实心的自然方块」，只排除树叶/原木/树根。
     */
    public static boolean isTreeGround(net.minecraft.block.BlockState st) {
        if (st.isAir() || !st.isOpaque()) {
            return false;
        }
        Block b = st.getBlock();
        if (b instanceof LeavesBlock || ROOT_FOR_LOG.containsKey(b) || ROOT_BLOCKS.contains(b)) {
            return false;
        }
        return true;
    }

    // ---------------------------------------------------------------- 哈希
    public static int hash(int x, int y, int z) {
        int h = x * 73856093 ^ y * 19349663 ^ z * 83492791;
        h ^= (h >>> 13);
        h *= 0x5bd1e995;
        return h ^ (h >>> 15);
    }

    /** 一棵普通树长几条根：1–3 条（按树干坐标哈希，固定不变）。 */
    public static int rootCount(BlockPos base) {
        return 1 + Math.floorMod(hash(base.getX(), base.getY(), base.getZ()), 3);
    }

    /** 根块朝向轴：Y / X / Z 三选一（按坐标哈希，配合材质包 12 个盘根变体）。 */
    public static BlockState rootState(Block rootBlock, int x, int y, int z) {
        BlockState state = rootBlock.getDefaultState();
        if (state.contains(PillarBlock.AXIS)) {
            int h = hash(x, y, z);
            Direction.Axis axis = switch (Math.floorMod(h, 3)) {
                case 0 -> Direction.Axis.Y;
                case 1 -> Direction.Axis.X;
                default -> Direction.Axis.Z;
            };
            state = state.with(PillarBlock.AXIS, axis);
        }
        return state;
    }

    // ---------------------------------------------------------------- 可放/可换判断
    public static boolean canReplace(BlockState state) {
        if (state.isAir()) {
            return true;
        }
        Block b = state.getBlock();
        // 植物/藤蔓/发光地衣/薄雪都能被根顶掉（1.5.0 只认 PlantBlock，丛林藤蔓会把根截成 1 格）
        return b instanceof PlantBlock || b instanceof VineBlock || b instanceof GlowLichenBlock || b == Blocks.SNOW;
    }

    /** 这一格能不能当树根的「地面」：不是空气/水/树叶/植物，且上表面是实心的。 */
    public static boolean isSupport(WorldAccess world, BlockPos belowPos) {
        BlockState st = world.getBlockState(belowPos);
        if (st.isAir()) {
            return false;
        }
        Block b = st.getBlock();
        if (b instanceof LeavesBlock || b instanceof PlantBlock) {
            return false;
        }
        return st.isSideSolidFullSquare(world, belowPos, Direction.UP);
    }

    /** 树干底部上方 ±4 格、1..8 格高内至少 8 片树叶才算自然树。 */
    public static boolean hasCanopy(WorldAccess world, BlockPos base) {
        int leaves = 0;
        BlockPos.Mutable p = new BlockPos.Mutable();
        for (int dy = 1; dy <= 8; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    p.set(base.getX() + dx, base.getY() + dy, base.getZ() + dz);
                    if (world.getBlockState(p).getBlock() instanceof LeavesBlock) {
                        leaves++;
                        if (leaves >= 8) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- 长根布局
    /**
     * 从树干基部向外放射 n 条长根，每条连续 length 格。
     * 只写 [minX..maxX]×[minZ..maxZ] 范围内的格（世界生成时只能写当前区块，写邻居会丢）。
     *
     * @return 成功放下的根块总数
     */
    public static int placeRoots(WorldAccess world, BlockPos base, Block rootBlock, int rootCount, int length,
                                 int minX, int maxX, int minZ, int maxZ) {
        Direction[] dirs = orderedDirs(base);
        // 1.5.1：优先挑「整条根都能落在允许范围（当前区块）内」的方向——否则贴着区块边界的树，
        // 根一伸到区块外就被截断，只剩 1–2 格的短根（1.5.0 世界生成时大量出现的问题）。
        List<Direction> ok = new ArrayList<>(4);
        Direction fallback = null;
        int fallbackClr = 0;
        for (Direction d : dirs) {
            int clr = clearance(base, d, length, minX, maxX, minZ, maxZ);
            if (clr >= length) {
                ok.add(d);
            } else if (clr > fallbackClr) {
                fallbackClr = clr;
                fallback = d;
            }
        }
        if (ok.isEmpty() && fallback != null) {
            ok.add(fallback); // 角落/边缘树：至少试最有余量的那个方向
        }
        int n = Math.min(Math.max(0, rootCount), ok.size());
        int placed = 0;
        for (int k = 0; k < n; k++) {
            placed += placeOneRoot(world, base, rootBlock, ok.get(k), k, length, minX, maxX, minZ, maxZ);
        }
        return placed;
    }

    /** 从树干基部沿 dir 走 length 格，有几格落在 [minX..maxX]×[minZ..maxZ] 内。 */
    private static int clearance(BlockPos base, Direction d, int length, int minX, int maxX, int minZ, int maxZ) {
        int n = 0;
        for (int step = 1; step <= length; step++) {
            int x = base.getX() + d.getOffsetX() * step;
            int z = base.getZ() + d.getOffsetZ() * step;
            if (x < minX || x > maxX || z < minZ || z > maxZ) {
                break;
            }
            n++;
        }
        return n;
    }

    /**
     * 四个方向的优先顺序（按树干哈希固定）：
     * 哈希偶数 → 先对面（N/S 或 E/W），适合 2 条根对穿；
     * 哈希奇数 → 先相邻方向，适合 2 条根成 V 字。
     */
    public static Direction[] orderedDirs(BlockPos base) {
        Direction[] h = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        int hh = hash(base.getX(), base.getY() ^ 0x5bd1e995, base.getZ());
        int rot = Math.floorMod(hh, 4);
        if ((hh & 8) == 0) {
            return new Direction[]{h[rot], h[(rot + 2) & 3], h[(rot + 1) & 3], h[(rot + 3) & 3]};
        }
        return new Direction[]{h[rot], h[(rot + 1) & 3], h[(rot + 2) & 3], h[(rot + 3) & 3]};
    }

    /** 一条根：从距树干 1 格处开始，向外走 length 格；贴地 ±1 格，半路没地面就断在那里（不悬空）。 */
    private static int placeOneRoot(WorldAccess world, BlockPos base, Block rootBlock, Direction dir, int rootIndex,
                                    int length, int minX, int maxX, int minZ, int maxZ) {
        int x = base.getX();
        int z = base.getZ();
        int y = base.getY();
        int placed = 0;
        for (int step = 1; step <= length; step++) {
            x += dir.getOffsetX();
            z += dir.getOffsetZ();
            // 只能写允许的区块范围（世界生成时 = 当前区块）；出界就停，这条根不会断在半空
            if (x < minX || x > maxX || z < minZ || z > maxZ) {
                break;
            }
            Integer ny = pickY(world, x, y, z);
            if (ny == null) {
                break;   // 前面没地面（河/悬崖/被挡）→ 根停在上一步，不留悬空块
            }
            y = ny;
            BlockPos pos = new BlockPos(x, y, z);
            if (!canReplace(world.getBlockState(pos))) {
                break;
            }
            world.setBlockState(pos, rootState(rootBlock, x, y, z), Block.NOTIFY_LISTENERS);
            placed++;
        }
        return placed;
    }

    /**
     * 给下一步挑落脚高度：先同高；不行下坡 1 格；再不行上坡 1 格；都不行返回 null。
     * 要求：这一格可替换 + 它下面一格是实心支撑。
     */
    private static Integer pickY(WorldAccess world, int x, int y, int z) {
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int dy : new int[]{0, -1, 1}) {
            int cy = y + dy;
            m.set(x, cy, z);
            if (!canReplace(world.getBlockState(m))) {
                continue;
            }
            m.set(x, cy - 1, z);
            if (isSupport(world, m)) {
                return cy;
            }
        }
        return null;
    }
}
