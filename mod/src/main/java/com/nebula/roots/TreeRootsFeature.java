package com.nebula.roots;

import com.mojang.serialization.Codec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.util.FeatureContext;

/**
 * 星云树根：世界生成（VEGETAL_DECORATION 阶段，排在原版树之后触发）时扫描本区块，
 * 找到「底部压在自然土上、上方有树冠的原木」（自然树的树干根）。
 *
 * 1.5.0（用户 2026-12-26 反馈后重写）：不再在树干周围 3×3 摆一圈 8 块，而是
 *   ——每棵树放射 1–3 条「长根」，每条从树干旁边连续向外延伸 5 格（RootLayout.placeRoots）。
 *   只写当前正在生成的区块；每一步都要求脚下是实心支撑（贴地走，上/下坡最多 ±1 格），不悬空。
 */
public class TreeRootsFeature extends Feature<DefaultFeatureConfig> {

    public TreeRootsFeature(Codec<DefaultFeatureConfig> codec) {
        super(codec);
    }

    @Override
    public boolean generate(FeatureContext<DefaultFeatureConfig> context) {
        StructureWorldAccess world = context.getWorld();
        BlockPos origin = context.getOrigin();
        ChunkPos chunk = new ChunkPos(origin);
        int minX = chunk.getStartX();
        int minZ = chunk.getStartZ();
        int maxX = minX + 15;
        int maxZ = minZ + 15;
        int minY = origin.getY() - 10;
        int maxY = origin.getY() + 10;
        boolean placedAny = false;
        BlockPos.Mutable probe = new BlockPos.Mutable();

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = minY; y <= maxY; y++) {
                    probe.set(x, y, z);
                    BlockState state = world.getBlockState(probe);
                    Block root = RootLayout.ROOT_FOR_LOG.get(state.getBlock());
                    if (root == null) {
                        continue;
                    }
                    BlockPos base = probe.toImmutable();
                    // 只认「树根」：下面是自然土，且上方有树冠（排除村庄房屋柱子、沉船等含原木的结构）
                    if (!RootLayout.SOILS.contains(world.getBlockState(base.down()).getBlock())) {
                        continue;
                    }
                    if (!RootLayout.hasCanopy(world, base)) {
                        continue;
                    }
                    int n = RootLayout.rootCount(base);
                    int placed = RootLayout.placeRoots(world, base, root, n, RootLayout.ROOT_LENGTH,
                            minX, maxX, minZ, maxZ);
                    if (placed > 0) {
                        placedAny = true;
                    }
                }
            }
        }
        return placedAny;
    }
}
