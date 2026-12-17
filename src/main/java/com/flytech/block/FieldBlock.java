package com.flytech.block;

import com.flytech.logic.Fleet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

public class FieldBlock extends TransparentBlock {
    public FieldBlock() {
        super(Properties.of().noOcclusion().strength(-1, 3600000).noLootTable().lightLevel(s -> 6)
                .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).sound(SoundType.GLASS));
    }
    @Override protected void onPlace(BlockState s, Level l, BlockPos p, BlockState previous, boolean moved) {
        if (!l.isClientSide) l.scheduleTick(p, this, 60 + Math.floorMod(p.hashCode(), 30));
    }
    @Override protected void tick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) {
        if (Fleet.floorAt(l, p)) l.scheduleTick(p, this, 60);
        else l.removeBlock(p, false);
    }
}
