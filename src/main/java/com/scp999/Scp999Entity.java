package com.scp999;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.UUID;

public class Scp999Entity extends PathfinderMob {
    private static final EntityDataAccessor<Integer> CARRIER =
            SynchedEntityData.defineId(Scp999Entity.class, EntityDataSerializers.INT);
    private static final byte EVENT_WIGGLE = 100;

    private int socialCooldown = 100;
    private int petCooldown = 0;
    private int carriedTicks = 0;
    /** Используется только на клиенте для анимации. */
    public int wiggleTicks = 0;
    private UUID owner;
    private boolean staying;
    private BlockPos cageGate;

    public Scp999Entity(EntityType<? extends Scp999Entity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, Scp999Mod.MAX_HEALTH)
                .add(Attributes.MOVEMENT_SPEED, 0.27D)
                .add(Attributes.FOLLOW_RANGE, 16.0D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(CARRIER, -1);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new FollowPersonGoal());
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.7D) {
            @Override
            public boolean canUse() {
                return !staying && super.canUse();
            }
        });
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    // ---------- хозяин ----------

    public void setCage(BlockPos gate) {
        cageGate = gate;
    }

    private void bond(Player player) {
        owner = player.getUUID();
        cageGate = null;
        particles(ParticleTypes.HEART, this, 12);
        speak();
        player.displayClientMessage(Component.translatable("message.scp999.bond"), false);
    }

    private void checkCage() {
        BlockState state = level().getBlockState(cageGate);
        boolean closed = state.getBlock() instanceof FenceGateBlock && !state.getValue(FenceGateBlock.OPEN);
        if (closed) return;
        Player player = level().getNearestPlayer(this, 10.0D);
        if (player != null) bond(player);
    }

    private Player ownerHere() {
        return owner == null ? null : level().getPlayerByUUID(owner);
    }

    /** Как собака: если хозяин далеко, переносимся к нему. */
    private void teleportToOwner() {
        Player player = ownerHere();
        if (player == null || staying || player.isSpectator() || !player.onGround()
                || distanceToSqr(player) < 144.0D) return;
        for (int i = 0; i < 20; i++) {
            BlockPos pos = player.blockPosition().offset(random.nextInt(7) - 3, random.nextInt(3) - 1,
                    random.nextInt(7) - 3);
            Vec3 target = Vec3.atBottomCenterOf(pos);
            if (level().getBlockState(pos.below()).isFaceSturdy(level(), pos.below(), Direction.UP)
                    && level().getFluidState(pos).isEmpty()
                    && level().noCollision(this, getDimensions(getPose()).makeBoundingBox(target))) {
                teleportTo(target.x, target.y, target.z);
                getNavigation().stop();
                return;
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (owner != null) tag.putUUID("Scp999Owner", owner);
        tag.putBoolean("Scp999Staying", staying);
        if (cageGate != null) tag.putLong("Scp999Cage", cageGate.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        owner = tag.hasUUID("Scp999Owner") ? tag.getUUID("Scp999Owner") : null;
        staying = tag.getBoolean("Scp999Staying");
        cageGate = tag.contains("Scp999Cage") ? BlockPos.of(tag.getLong("Scp999Cage")) : null;
    }

    // ---------- на руках ----------

    public int getCarrierId() {
        return entityData.get(CARRIER);
    }

    public boolean isCarried() {
        return getCarrierId() != -1;
    }

    private boolean isCarrying(Player player) {
        return !level().getEntitiesOfClass(Scp999Entity.class, player.getBoundingBox().inflate(4.0D),
                e -> e.getCarrierId() == player.getId()).isEmpty();
    }

    private void pickUp(Player player) {
        getNavigation().stop();
        carriedTicks = 0;
        entityData.set(CARRIER, player.getId());
        player.displayClientMessage(Component.translatable("message.scp999.carry"), true);
        speak();
    }

    public void tryRelease(Player player) {
        // небольшая задержка, чтобы одно долгое нажатие не взяло и сразу не отпустило
        if (getCarrierId() != player.getId() || carriedTicks < 10) return;
        release(player);
    }

    private void release(Player player) {
        entityData.set(CARRIER, -1);
        noPhysics = false;
        setNoGravity(false);
        if (player != null) {
            Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot());
            Vec3 target = player.position().add(forward.scale(1.1D));
            // не даём поставить сквозь стену или стекло
            HitResult wall = level().clip(new ClipContext(player.getEyePosition(), target.add(0.0D, 0.4D, 0.0D),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            boolean free = wall.getType() == HitResult.Type.MISS
                    && level().noCollision(this, getDimensions(getPose()).makeBoundingBox(target));
            Vec3 place = free ? target : player.position();
            teleportTo(place.x, place.y, place.z);
        }
        setDeltaMovement(Vec3.ZERO);
        socialCooldown = 100;
    }

    private void holdBy(Player player) {
        noPhysics = true;
        setNoGravity(true);
        Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot());
        setPos(player.getX() + forward.x * 0.8D, player.getY() + 0.35D, player.getZ() + forward.z * 0.8D);
        setDeltaMovement(Vec3.ZERO);
        float yaw = player.getYRot() + 180.0F;
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        fallDistance = 0.0F;
    }

    @Override
    public void tick() {
        super.tick();
        Entity carrier = isCarried() ? level().getEntity(getCarrierId()) : null;
        boolean valid = carrier instanceof Player && carrier.isAlive() && !carrier.isSpectator();
        if (valid) {
            carriedTicks++;
            holdBy((Player) carrier);
        } else if (!level().isClientSide && isCarried()) {
            release(null);
        } else if (!isCarried() && (noPhysics || isNoGravity())) {
            noPhysics = false;
            setNoGravity(false);
        }

        if (level().isClientSide) {
            if (wiggleTicks > 0) wiggleTicks--;
            return;
        }
        if (petCooldown > 0) petCooldown--;
        if (tickCount % 10 == 0 && !isCarried()) {
            if (cageGate != null) checkCage();
            else teleportToOwner();
        }
        if (tickCount % 20 == 0 && getHealth() < getMaxHealth()) heal(5.0F);
        if (socialCooldown > 0) {
            socialCooldown--;
        } else if (!isCarried()) {
            playWithPerson();
        }
    }

    @Override
    public void travel(Vec3 input) {
        if (!isCarried()) super.travel(input);
    }

    @Override
    public boolean isPickable() {
        // на руках не мешает прицеливаться
        return !isCarried() && super.isPickable();
    }

    @Override
    public boolean isPushable() {
        return !isCarried() && super.isPushable();
    }

    @Override
    protected void pushEntities() {
        if (!isCarried()) super.pushEntities();
    }

    // ---------- щекотка, лечение, поглаживание ----------

    private void playWithPerson() {
        Player player = level().getNearestPlayer(this, 2.2D);
        if (player == null || player.isSpectator() || !hasLineOfSight(player)) return;

        boolean hurt = player.getHealth() < player.getMaxHealth();
        // раненого лечит чаще, здорового в основном щекочет
        if (random.nextFloat() < (hurt ? 0.6F : 0.2F)) {
            player.heal(6.0F);
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 0));
            particles(ParticleTypes.HEART, player, 8);
            player.displayClientMessage(Component.translatable("message.scp999.heal"), true);
        } else {
            particles(ParticleTypes.NOTE, player, 8);
            player.displayClientMessage(Component.translatable("message.scp999.tickle"), true);
        }
        getLookControl().setLookAt(player, 30.0F, 30.0F);
        level().broadcastEntityEvent(this, EVENT_WIGGLE);
        speak();
        socialCooldown = 200 + random.nextInt(300);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || isCarried()) return InteractionResult.PASS;

        if (player.isSecondaryUseActive()) {
            if (!level().isClientSide && !isCarrying(player)) {
                if (owner == null) bond(player);
                pickUp(player);
            }
            return InteractionResult.SUCCESS;
        }

        // палка: «жди здесь» / «за мной»
        if (player.getItemInHand(hand).is(Items.STICK)) {
            if (!level().isClientSide) {
                if (owner == null) bond(player);
                if (player.getUUID().equals(owner)) {
                    staying = !staying;
                    getNavigation().stop();
                    player.displayClientMessage(Component.translatable(
                            staying ? "message.scp999.stay" : "message.scp999.follow"), true);
                    speak();
                }
            }
            return InteractionResult.SUCCESS;
        }

        if (!level().isClientSide && petCooldown == 0) {
            if (owner == null && cageGate == null) bond(player);
            petCooldown = 20;
            particles(ParticleTypes.HEART, this, 6);
            level().broadcastEntityEvent(this, EVENT_WIGGLE);
            speak();
            player.displayClientMessage(Component.translatable("message.scp999.pet",
                    (int) Math.ceil(getHealth()), (int) getMaxHealth()), true);
        }
        return InteractionResult.SUCCESS;
    }

    private void particles(ParticleOptions type, Entity at, int count) {
        ((ServerLevel) level()).sendParticles(type, at.getX(), at.getY() + at.getBbHeight() * 0.8D, at.getZ(),
                count, 0.35D, 0.3D, 0.35D, 0.02D);
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_WIGGLE) {
            wiggleTicks = 30;
        } else {
            super.handleEntityEvent(id);
        }
    }

    // ---------- звуки и прочее ----------

    private void speak() {
        playSound(Scp999Mod.VOICE, 1.0F, 0.9F + random.nextFloat() * 0.2F);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return Scp999Mod.VOICE;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 240;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return Scp999Mod.VOICE;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return Scp999Mod.VOICE;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
        return (isCarried() && source.is(DamageTypes.IN_WALL)) || super.isInvulnerableTo(level, source);
    }

    /** Ходит за ближайшим человеком. Не телепортируется, поэтому из загона не сбежит. */
    private class FollowPersonGoal extends Goal {
        private Player target;
        private int repath;

        FollowPersonGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (isCarried() || staying) return false;
            target = owner != null ? ownerHere() : level().getNearestPlayer(Scp999Entity.this, 16.0D);
            return target != null && !target.isSpectator() && distanceToSqr(target) > 4.0D;
        }

        @Override
        public boolean canContinueToUse() {
            return !isCarried() && !staying && target != null && target.isAlive() && !target.isSpectator()
                    && distanceToSqr(target) > 2.6D && distanceToSqr(target) < 256.0D;
        }

        @Override
        public void start() {
            repath = 0;
        }

        @Override
        public void tick() {
            getLookControl().setLookAt(target, 10.0F, getMaxHeadXRot());
            if (--repath <= 0) {
                repath = adjustedTickDelay(10);
                getNavigation().moveTo(target, 1.0D);
            }
        }

        @Override
        public void stop() {
            target = null;
            getNavigation().stop();
        }
    }
}
