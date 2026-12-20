package example.ship;

import com.flytech.api.ship.ShipAdapter;
import com.flytech.api.ship.ShipMove;
import com.flytech.api.ship.ShipMovement;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** Included only by -PshipQa, for disposable worlds. */
@EventBusSubscriber(modid = "ship_example")
public final class FaultInjection {
    @SubscribeEvent public static void register(RegisterCapabilitiesEvent event) {
        ShipMovement.register(event, BlockEntityType.DISPENSER);
        ShipMovement.register(event, BlockEntityType.DROPPER, new ShipAdapter() {
            @Override public void restored(ShipMove move, BlockEntity machine, boolean rollback) {
                if (!rollback) throw new IllegalStateException("Deliberate ship QA failure");
                machine.getPersistentData().putBoolean("qaRollback", true);
            }
        });
    }
}
