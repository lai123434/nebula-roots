package com.nebula.roots;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;

import java.util.Set;

/**
 * Nebula Roots 1.4.0 —— 树根方块的「根形碰撞体」。
 *
 * 问题（AI 玩家实测）：Nebula Cream 5.3.0 把 8 种 *_wood 的方块模型换成了「单根盘树」——
 * 底垫 16×16×2.7px + 逐级收细的根柱（到 15px 高只剩 9×9 左右），可原版 *_wood 的碰撞体是整格 1×1×1 的立方体：
 *   ① 站在根块收细后空着的角上，人会悬空 0.7~0.8 格；
 *   ② 从外面走向根块，会在方块边界处被"看不见的墙"挡住（比视觉早 0.15~0.3 格）。
 *
 * 修法：给 8 种 *_wood 一个与模型一致的三级台阶碰撞体（同时用作准星描边 OUTLINE）：
 *   L1 0..3px  全 16×16（底垫）  → 0.1875 高，可直接踩上去
 *   L2 3..8px  2..14（12×12）    → 0.5 高
 *   L3 8..15px 3.5..12.5（9×9）  → 0.9375 高，可踩着根爬到顶
 * 配合 Nebula Cream 5.3.0+ 的树根模型使用；不装材质包时这些方块仍是原版木头外观，碰撞会显得偏小（属预期，配套使用）。
 */
public final class RootShapes {
    private RootShapes() {
    }

    /** 8 种原版 *_wood（树皮六面块）——Nebula Roots 世界生成摆放的树根块。 */
    private static final Set<Block> ROOT_BLOCKS = Set.of(
            Blocks.OAK_WOOD, Blocks.SPRUCE_WOOD, Blocks.BIRCH_WOOD, Blocks.JUNGLE_WOOD,
            Blocks.ACACIA_WOOD, Blocks.DARK_OAK_WOOD, Blocks.MANGROVE_WOOD, Blocks.CHERRY_WOOD);

    /** 三级台阶根形：底垫 + 中段根柱 + 上段根柱（像素坐标，1px = 1/16 格）。 */
    private static final VoxelShape ROOT_SHAPE = VoxelShapes.union(
            Block.createCuboidShape(0.0, 0.0, 0.0, 16.0, 3.0, 16.0),
            Block.createCuboidShape(2.0, 3.0, 2.0, 14.0, 8.0, 14.0),
            Block.createCuboidShape(3.5, 8.0, 3.5, 12.5, 15.0, 12.5));

    public static boolean isRootBlock(Block block) {
        return ROOT_BLOCKS.contains(block);
    }

    public static VoxelShape shape() {
        return ROOT_SHAPE;
    }

    /** 不是 8 种 *_wood 就返回 null（mixin 里据此放行原逻辑）。 */
    public static VoxelShape forState(BlockState state) {
        return ROOT_BLOCKS.contains(state.getBlock()) ? ROOT_SHAPE : null;
    }
}
