package example.ship;

import com.flytech.api.ship.ShipAdapter;
import com.flytech.api.ship.ShipMove;
import com.flytech.api.ship.ShipMovement;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod("ship_example")
public final class ShipExample {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("ship_example");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("ship_example");
    private static final DeferredRegister<BlockEntityType<?>> TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "ship_example");
    private static final net.neoforged.neoforge.registries.DeferredBlock<RelayBlock> RELAY =
            BLOCKS.register("relay", RelayBlock::new);
    private static final java.util.function.Supplier<BlockEntityType<Relay>> TYPE =
            TYPES.register("relay", () -> BlockEntityType.Builder.of(Relay::new, RELAY.get()).build(null));

    public ShipExample(IEventBus bus) {
        ITEMS.registerSimpleBlockItem(RELAY);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
        bus.addListener(this::compat);
    }

    private void compat(RegisterCapabilitiesEvent event) {
        ShipMovement.register(event, TYPE.get(), new ShipAdapter() {
            @Override public Optional<Component> check(ShipMove move, BlockEntity source) {
                Relay relay = (Relay) source;
                if (!move.contains(relay.anchor)) return Optional.of(Component.literal("请把中继器底座一起框入"));
                if (move.level().hasNeighborSignal(move.from())) return Optional.of(Component.literal("中继器有红石信号"));
                return Optional.empty();
            }

            @Override public void prepare(ShipMove move, CompoundTag destination) {
                BlockPos link = BlockPos.of(destination.getLong("anchor"));
                destination.putLong("anchor", move.remap(link).asLong());
            }

            @Override public void restored(ShipMove move, BlockEntity machine, boolean rollback) {
                // Both paths receive a new instance, with its own correct anchor.
                ((Relay) machine).reconnect();
            }
        });
    }

    static final class RelayBlock extends Block implements EntityBlock {
        RelayBlock() { super(Properties.of().strength(2)); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new Relay(pos, state);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                              Player player, BlockHitResult hit) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof Relay relay) {
                relay.reconnect();
                player.displayClientMessage(Component.literal("Anchor " + relay.anchor.toShortString()
                        + " | " + (relay.connected ? "online" : "offline") + " | #" + ++relay.counter), true);
                relay.setChanged();
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    static final class Relay extends BlockEntity {
        private BlockPos anchor;
        private int counter;
        private boolean connected;

        Relay(BlockPos pos, BlockState state) {
            super(TYPE.get(), pos, state);
            anchor = pos.below();
        }
        void reconnect() { connected = !level.isEmptyBlock(anchor); }
        @Override public void onLoad() {
            super.onLoad();
            if (!level.isClientSide) reconnect();
        }
        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putLong("anchor", anchor.asLong());
            tag.putInt("counter", counter);
        }
        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            if (tag.contains("anchor")) anchor = BlockPos.of(tag.getLong("anchor"));
            counter = tag.getInt("counter");
        }
    }
}
