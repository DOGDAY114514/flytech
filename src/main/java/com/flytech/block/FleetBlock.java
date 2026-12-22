package com.flytech.block;

import com.flytech.blockentity.*;
import com.flytech.logic.Console;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import java.util.List;

public class FleetBlock extends BaseEntityBlock {
    public final String id;
    public final boolean drone;
    public FleetBlock(String id) {
        super(Properties.of().sound(SoundType.METAL).strength(3, 6).noOcclusion().lightLevel(s -> 7));
        this.id = id;
        drone = id.startsWith("area_") || List.of("flying_storage_bus","logistics","builder","harvester","spatial","quantum","weather","fabricator","stock_keeper").contains(id);
    }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return MapCodec.unit(this); }
    @Override protected RenderShape getRenderShape(BlockState s) { return drone ? RenderShape.INVISIBLE : RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState s) { return new FleetMachine(pos, s); }
    @Override public void setPlacedBy(Level l, BlockPos p, BlockState s, LivingEntity e, ItemStack item) {
        if (!l.isClientSide && e instanceof Player owner && l.getBlockEntity(p) instanceof FleetMachine m) m.placedBy(owner);
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp && l.getBlockEntity(p) instanceof FleetMachine m && m.checkAccess(sp))
            Console.open(sp, m);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
    @Override public List<ItemStack> getDrops(BlockState s, LootParams.Builder params) {
        return keep(super.getDrops(s, params), params);
    }
    public static List<ItemStack> keep(List<ItemStack> drops, LootParams.Builder params) {
        if (!drops.isEmpty() && params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof OwnedMachine m) {
            var data = m.saveWithFullMetadata(params.getLevel().registryAccess());
            data.getAllKeys().removeIf(k -> !List.of("id","chips","vault","escrow","upgrades","power","materials","legacyFrame","stellarReserve","massPoints","drones","fighters").contains(k));
            // Carry the saved CPU slots, never the previous owner's links or control settings.
            if (m instanceof FleetMachine machine && machine.kind.equals("quantum_matrix")) {
                var cpus = machine.options.getCompound("matrixCPU");
                if (cpus.getAllKeys().stream().anyMatch(key -> !key.equals("version"))) {
                    var options = new net.minecraft.nbt.CompoundTag();
                    options.put("matrixCPU", cpus.copy());
                    data.put("options", options);
                }
            }
            if (!m.slots().isEmpty() || data.contains("upgrades") || data.contains("power") || data.contains("materials") || data.contains("vault") || data.contains("escrow"))
                drops.getFirst().set(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA,
                        net.minecraft.world.item.component.CustomData.of(data));
        }
        return drops;
    }
}
