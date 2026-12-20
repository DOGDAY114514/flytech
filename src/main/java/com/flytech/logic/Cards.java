package com.flytech.logic;

import appeng.api.upgrades.Upgrades;
import com.flytech.blockentity.OwnedMachine;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import java.util.*;

/** Keep the actual stacks, including data components on addon cards. */
public final class Cards {
    private final List<ItemStack> slots=new ArrayList<>();
    private int speed=1, yield=1;
    private final Set<String> flags=new HashSet<>();
    public int speed(){return speed;}
    public int yieldBonus(){return yield;}
    public boolean grants(String name){return flags.contains(name);}
    public String summary(){return slots.size()+"/8  ×"+speed+"  产量 ×"+yield;}
    private void recalc(){
        speed=yield=1; flags.clear();
        for(var s:slots){
            var id=BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
            if(id.contains("redstone")) flags.add("redstone");
            else if(id.contains("range")||id.contains("wireless")) flags.add("range");
            else if(id.contains("energy")||id.contains("efficiency")) flags.add("efficiency");
            else if(id.contains("capacity")||id.contains("fortune")||id.contains("yield")) yield+=2;
            else speed=Math.min(32,speed+(id.contains("acceler")||id.contains("speed")?4:1));
        }
    }
    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> EXTRA =
            net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                    net.minecraft.resources.ResourceLocation.parse("flytech:upgrade_cards"));
    static boolean supported(ItemStack stack){
        if(stack.isEmpty())return false;
        if(Upgrades.isUpgradeCardItem(stack)||stack.is(EXTRA))return true;
        var key=BuiltInRegistries.ITEM.getKey(stack.getItem());
        if(!key.getPath().endsWith("_card")&&!key.getPath().endsWith("_upgrade"))return false;
        var mod=net.neoforged.fml.ModList.get().getModContainerById(key.getNamespace());
        return !key.getNamespace().equals("flytech")&&mod.isPresent()&&mod.get().getModInfo()
                .getDependencies().stream().anyMatch(d->d.getModId().equals("ae2"));
    }
    public boolean add(ItemStack stack){
        if(slots.size()>=8 || !supported(stack))return false;
        slots.add(stack.copyWithCount(1));recalc();return true;
    }
    public static void use(PlayerInteractEvent.RightClickBlock e){
        var held=e.getItemStack();
        if(!supported(held)
                || !(e.getLevel().getBlockEntity(e.getPos()) instanceof OwnedMachine m))return;
        e.setCanceled(true);e.setCancellationResult(InteractionResult.SUCCESS);
        if(e.getLevel().isClientSide || !m.checkAccess(e.getEntity()))return;
        if(m.cards.add(held)){
            if(!e.getEntity().isCreative())held.shrink(1);
            m.setChanged();
            e.getEntity().displayClientMessage(Component.literal("AE · "+m.cards.summary()),true);
        }else e.getEntity().displayClientMessage(Component.literal("升级卡槽已满"),true);
    }
    public void eject(OwnedMachine m){
        if(m.getLevel()!=null&&!m.getLevel().isClientSide) for(var s:slots)Block.popResource(m.getLevel(),m.getBlockPos(),s);
        slots.clear();recalc();
    }
    public void save(CompoundTag t,HolderLookup.Provider r){
        ListTag a=new ListTag();for(var s:slots)a.add(s.save(r));
        if(!a.isEmpty())t.put("upgrades",a);
    }
    public void load(CompoundTag t,HolderLookup.Provider r){
        slots.clear();
        for(var a:t.getList("upgrades",10))if(slots.size()<8)ItemStack.parse(r,a).ifPresent(slots::add);
        recalc();
    }
}
