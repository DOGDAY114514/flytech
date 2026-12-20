package com.flytech.logic;

import com.flytech.net.FleetPacket;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.enchanting.EnchantedEntityLootEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid="flytech")
public final class Cannon {
    public static final ResourceKey<DamageType> ROUND=ResourceKey.create(Registries.DAMAGE_TYPE,ResourceLocation.parse("flytech:interceptor"));
    private static final ResourceLocation GUARDIAN=ResourceLocation.parse("draconicevolution:draconic_guardian");
    // DE completes the fight after 200 death ticks. A pilot can leave simulation
    // distance in seconds or immediately recover to a distant carrier.
    private static final TicketType<ChunkPos> FINISH_FIGHT=TicketType.create("flytech:finish_fight",
            java.util.Comparator.comparingLong(ChunkPos::toLong),260);
    public static final float DAMAGE=1_000_000;
    @SubscribeEvent public static void looting(EnchantedEntityLootEvent e) {
        if(e.getDamageSource().is(ROUND) && e.getEnchantment().is(Enchantments.LOOTING))
            e.setEnchantmentLevel(Math.max(50,e.getEnchantmentLevel()));
    }
    // Instant rounds. No client-supplied coordinates, target, damage or firing rate.
    static void fire(ServerLevel world,ServerPlayer pilot,Interceptor jet) {
        Vec3 start=pilot.getEyePosition(),dir=pilot.getLookAngle();
        double range=192;
        for(int i=4;i<=192;i+=4) {
            var at=net.minecraft.core.BlockPos.containing(start.add(dir.scale(i)));
            if(!world.isLoaded(at) || !world.isInWorldBounds(at)) { range=i-4; break; }
        }
        Vec3 end=world.clip(new ClipContext(start,start.add(dir.scale(range)),ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,pilot)).getLocation();
        double nearest=start.distanceToSqr(end);
        Entity hit=null;
        for(Entity entity:world.getEntities(jet,new AABB(start,end).inflate(1),
                e->e!=pilot && !e.isSpectator() && (e instanceof LivingEntity || e instanceof PartEntity<?>))) {
            Entity parent=entity instanceof PartEntity<?> part?part.getParent():entity;
            if(!(parent instanceof LivingEntity mob) || mob==pilot || !mob.isAlive()) continue;
            var box=entity.getBoundingBox().inflate(.12);
            var point=box.contains(start)?start:box.clip(start,end).orElse(null);
            if(point==null || start.distanceToSqr(point)>=nearest) continue;
            nearest=start.distanceToSqr(point); end=point; hit=entity;
        }
        boolean landed=false;
        if(hit!=null) {
            Entity victim=hit instanceof PartEntity<?> part?part.getParent():hit;
            if(!pilot.isAlliedTo(victim) && !(victim instanceof Player other && !pilot.canHarmPlayer(other))
                    && Claims.allowed(world,victim.blockPosition(),pilot.getUUID())) {
                var source=new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ROUND),jet,pilot);
                // Some multipart entities only accept attacks on the part. The DE
                // integration is on the guardian itself so head, wing and body agree.
                boolean guardian=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()).equals(GUARDIAN);
                landed=(guardian?victim:hit).hurt(source,DAMAGE);
                if(guardian && landed && victim instanceof LivingEntity boss && boss.isDeadOrDying()) {
                    var chunk=boss.chunkPosition();
                    world.getChunkSource().addRegionTicket(FINISH_FIGHT,chunk,2,chunk);
                }
            }
        }
        world.playSound(null,jet.blockPosition(),SoundEvents.FIREWORK_ROCKET_BLAST,SoundSource.PLAYERS,.7f,1.7f);
        world.sendParticles(landed?ParticleTypes.CRIT:ParticleTypes.ELECTRIC_SPARK,end.x,end.y,end.z,10,.23,.23,.23,.14);
        var packet=new CompoundTag();
        packet.putInt("round",jet.getId()); packet.putBoolean("landed",landed);
        packet.putDouble("x",end.x);packet.putDouble("y",end.y);packet.putDouble("z",end.z);
        PacketDistributor.sendToPlayersTrackingEntity(jet,new FleetPacket(packet));
    }
}
