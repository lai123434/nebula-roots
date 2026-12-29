package com.nebula.roots.mixin;

import com.nebula.roots.RootShapes;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Nebula Roots 1.4.0 —— 把 8 种 *_wood 的碰撞体 / 准星描边从整格立方体换成 RootShapes 的根形台阶。
 * 只改 getCollisionShape（撞不撞）和 getOutlineShape（黑框描边），其他方块原样放行。
 */
@Mixin(AbstractBlock.class)
public abstract class AbstractBlockRootMixin {

    @Inject(method = "getCollisionShape", at = @At("HEAD"), cancellable = true)
    private void nebulaRoots$rootCollision(BlockState state, BlockView world, BlockPos pos, ShapeContext context,
                                           CallbackInfoReturnable<VoxelShape> cir) {
        VoxelShape s = RootShapes.forState(state);
        if (s != null) {
            cir.setReturnValue(s);
        }
    }

    @Inject(method = "getOutlineShape", at = @At("HEAD"), cancellable = true)
    private void nebulaRoots$rootOutline(BlockState state, BlockView world, BlockPos pos, ShapeContext context,
                                         CallbackInfoReturnable<VoxelShape> cir) {
        VoxelShape s = RootShapes.forState(state);
        if (s != null) {
            cir.setReturnValue(s);
        }
    }
}
