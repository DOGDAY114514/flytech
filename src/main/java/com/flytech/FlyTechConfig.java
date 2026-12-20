package com.flytech;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.ModConfigSpec;

/** 通用配置（config/flytech-common.toml）。改完重开游戏生效。 */
public final class FlyTechConfig {

    private static final Set<Block> PROTECTED_CACHE = new HashSet<>();
    private static List<? extends String> cachedProtected = List.of();

    public static final ModConfigSpec.IntValue SHIP_MAX_BLOCKS;
    public static final ModConfigSpec.IntValue DESTROYER_ENERGY_PER_BLOCK;
    public static final ModConfigSpec.IntValue DESTROYER_BLOCKS_PER_TICK;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> DESTROYER_PROTECTED;
    public static final ModConfigSpec.IntValue POWER_FLYER_RANGE;
    public static final ModConfigSpec.IntValue POWER_FLYER_TRANSFER;
    public static final ModConfigSpec.BooleanValue POWER_FLYER_DROP;
    public static final ModConfigSpec.BooleanValue POWER_FLYER_CROSS_DIMENSION;
    public static final ModConfigSpec.BooleanValue REQUIRE_OWNER;
    public static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment("天空母舰").push("mothership");
        SHIP_MAX_BLOCKS = builder
                .comment("一次移动的非空气方块数。大船会增加单刻耗时和内存占用，选区体积仍限制在 32768 格。")
                .defineInRange("maxBlocks", 4096, 1, 32768);
        builder.pop();

        builder.comment("飞行区块破坏器").push("destroyer");
        DESTROYER_ENERGY_PER_BLOCK = builder
                .comment("每挖掉一格消耗多少 AE")
                .defineInRange("energyPerBlock", 60, 1, 100_000);
        DESTROYER_BLOCKS_PER_TICK = builder
                .comment("每 5 tick 最多挖几格")
                .defineInRange("blocksPerTick", 4, 1, 64);
        DESTROYER_PROTECTED = builder
                .comment("永远跳过的方块 id（另外还会跳过所有带方块实体的方块与不可破坏方块）")
                .defineListAllowEmpty(List.of("protectedBlocks"),
                        List.of("minecraft:bedrock", "minecraft:barrier", "minecraft:end_portal",
                                "minecraft:end_portal_frame", "minecraft:end_gateway", "minecraft:nether_portal"),
                        () -> "minecraft:bedrock",
                        o -> o instanceof String s && ResourceLocation.tryParse(s) != null);
        builder.pop();

        builder.comment("电源飞行器").push("powerFlyer");
        POWER_FLYER_RANGE = builder
                .comment("无线供电半径（格）")
                .defineInRange("range", 12, 1, 64);
        POWER_FLYER_TRANSFER = builder
                .comment("每次脉冲最多转出多少 AE")
                .defineInRange("transfer", 400, 1, 100_000);
        POWER_FLYER_DROP = builder
                .comment("没电（离线超过约 15 秒）时掉落成物品")
                .define("dropWhenUnpowered", true);
        POWER_FLYER_CROSS_DIMENSION = builder
                .comment("新放下的电源飞行器默认是否跨维度供电（潜行右键可单独切换）")
                .define("crossDimensionByDefault", false);
        builder.pop();

        builder.comment("多人").push("multiplayer");
        REQUIRE_OWNER = builder
                .comment("开启后只有放置者（或 OP）能打开/操作这些机器")
                .define("requireOwner", false);
        builder.pop();

        SPEC = builder.build();
    }

    private FlyTechConfig() {
    }

    /** 配置里的保护方块集合（按配置值缓存）。 */
    public static Set<Block> protectedBlocks() {
        List<? extends String> current = DESTROYER_PROTECTED.get();
        if (current.equals(cachedProtected)) {
            return PROTECTED_CACHE;
        }
        cachedProtected = List.copyOf(current);
        PROTECTED_CACHE.clear();
        for (String id : cachedProtected) {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl == null) {
                continue;
            }
            Block block = BuiltInRegistries.BLOCK.get(rl);
            if (block != null) {
                PROTECTED_CACHE.add(block);
            }
        }
        return PROTECTED_CACHE;
    }
}
