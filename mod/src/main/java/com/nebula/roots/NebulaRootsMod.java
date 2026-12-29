package com.nebula.roots;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.PlacedFeature;

/**
 * Nebula Roots 星云树根 —— 入口（1.5.1）：
 * ① tree_roots：主世界所有群系 VEGETAL_DECORATION 阶段——自然树从树干基部向外放射 1–3 条「长根」，每条连续 5 格（*_wood，贴地不悬空，优先选不越区块边界的方向）；
 * ② giant_cherry：樱花树林（cherry_grove）额外长「星云巨樱花树 2.0」——10 格主干 + 4 条阶梯主枝（40 原木）+ 503 块叶的伞形层叠花冠 + 4 条 5 格长根 + 18 处樱花花瓣点缀；
 * ③ RootRepair（1.5.1）：玩家附近（8 区块）逐区块、以树干为单位把旧版「3×3 一圈 8 块」环形根迁移成长根（迁移记录存 MigratedState 跨存档，一棵只迁一次）、清悬空残留根（旧存档也生效）。
 */
public class NebulaRootsMod implements ModInitializer {
    public static final String MOD_ID = "nebula_roots";
    public static final RegistryKey<Feature<?>> TREE_ROOTS_FEATURE =
            RegistryKey.of(RegistryKeys.FEATURE, new Identifier(MOD_ID, "tree_roots"));
    public static final RegistryKey<PlacedFeature> TREE_ROOTS_PLACED =
            RegistryKey.of(RegistryKeys.PLACED_FEATURE, new Identifier(MOD_ID, "tree_roots"));
    public static final RegistryKey<Feature<?>> GIANT_CHERRY_FEATURE =
            RegistryKey.of(RegistryKeys.FEATURE, new Identifier(MOD_ID, "giant_cherry"));
    public static final RegistryKey<PlacedFeature> GIANT_CHERRY_PLACED =
            RegistryKey.of(RegistryKeys.PLACED_FEATURE, new Identifier(MOD_ID, "giant_cherry"));

    @Override
    public void onInitialize() {
        Registry.register(Registries.FEATURE, TREE_ROOTS_FEATURE, new TreeRootsFeature(DefaultFeatureConfig.CODEC));
        Registry.register(Registries.FEATURE, GIANT_CHERRY_FEATURE, new GiantCherryFeature(DefaultFeatureConfig.CODEC));
        BiomeModifications.addFeature(
                BiomeSelectors.foundInOverworld(),
                GenerationStep.Feature.VEGETAL_DECORATION,
                TREE_ROOTS_PLACED);
        BiomeModifications.addFeature(
                BiomeSelectors.includeByKey(BiomeKeys.CHERRY_GROVE),
                GenerationStep.Feature.VEGETAL_DECORATION,
                GIANT_CHERRY_PLACED);
        RootRepair.register();
    }
}
