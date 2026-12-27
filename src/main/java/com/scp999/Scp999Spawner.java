package com.scp999;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

/** Один раз за мир ставит рядом с игроком клетку с SCP-999. */
public class Scp999Spawner extends SavedData {
    private static final SavedData.Factory<Scp999Spawner> FACTORY = new SavedData.Factory<>(
            Scp999Spawner::new, Scp999Spawner::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private boolean spawned;
    private int ticksLeft = -1;

    private static Scp999Spawner load(CompoundTag tag, HolderLookup.Provider registries) {
        Scp999Spawner data = new Scp999Spawner();
        data.spawned = tag.getBoolean("spawned");
        data.ticksLeft = tag.contains("ticksLeft") ? tag.getInt("ticksLeft") : -1;
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putBoolean("spawned", spawned);
        tag.putInt("ticksLeft", ticksLeft);
        return tag;
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;
        ServerLevel level = server.overworld();
        Scp999Spawner data = level.getDataStorage().computeIfAbsent(FACTORY, "scp999_spawner");
        if (data.spawned) return;

        List<ServerPlayer> players = new ArrayList<>(level.players());
        players.removeIf(p -> p.isSpectator() || !p.isAlive());
        if (players.isEmpty()) return;

        // от 1 до 2 минут игры
        if (data.ticksLeft < 0) data.ticksLeft = 1200 + level.random.nextInt(1200);
        if (data.ticksLeft > 0) {
            data.ticksLeft = Math.max(0, data.ticksLeft - 20);
            data.setDirty();
            return;
        }

        // если места нет (пещера, океан), пробуем снова каждую секунду
        if (spawnNear(level, players.get(0))) {
            data.spawned = true;
            data.setDirty();
        }
    }

    private static boolean spawnNear(ServerLevel level, ServerPlayer player) {
        for (int attempt = 0; attempt < 40; attempt++) {
            // сначала прямо перед глазами, потом по сторонам
            float yaw = player.getYRot() + (attempt < 5 ? 0.0F : level.random.nextFloat() * 360.0F);
            double distance = 5 + attempt % 4;
            int x = (int) Math.floor(player.getX() - Math.sin(Math.toRadians(yaw)) * distance);
            int z = (int) Math.floor(player.getZ() + Math.cos(Math.toRadians(yaw)) * distance);
            for (int dy : new int[]{0, 1, -1, 2, -2, 3, -3}) {
                BlockPos center = new BlockPos(x, player.getBlockY() + dy, z);
                if (!canBuild(level, center)) continue;
                Direction front = Direction.getApproximateNearest(
                        player.getX() - (x + 0.5D), 0.0D, player.getZ() - (z + 0.5D));
                buildCage(level, center, front);
                Scp999Entity jelly = Scp999Mod.SCP999.spawn(level, center, EntitySpawnReason.EVENT);
                if (jelly == null) return false;
                jelly.setCage(center.relative(front, 2));
                level.playSound(null, center, Scp999Mod.VOICE, SoundSource.NEUTRAL, 2.0F, 1.0F);
                player.displayClientMessage(Component.translatable("message.scp999.appeared",
                        center.getX(), center.getY(), center.getZ()), false);
                return true;
            }
        }
        return false;
    }

    /** Строим только там, где не сломаем ничего из построенного игроком. */
    private static boolean canBuild(ServerLevel level, BlockPos center) {
        if (!level.getBlockState(center.below()).isFaceSturdy(level, center.below(), Direction.UP)) return false;
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                BlockPos floor = center.offset(x, -1, z);
                BlockState ground = level.getBlockState(floor);
                if (!level.getFluidState(floor).isEmpty()) return false;
                if (!ground.canBeReplaced() && !ground.isFaceSturdy(level, floor, Direction.UP)) return false;
                for (int y = 0; y <= 2; y++) {
                    BlockPos pos = center.offset(x, y, z);
                    if (!level.getBlockState(pos).canBeReplaced() || !level.getFluidState(pos).isEmpty()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static void buildCage(ServerLevel level, BlockPos center, Direction front) {
        BlockPos gate = center.relative(front, 2);
        List<BlockPos> bars = new ArrayList<>();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                BlockPos floor = center.offset(x, -1, z);
                if (level.getBlockState(floor).canBeReplaced()) {
                    level.setBlock(floor, Blocks.OAK_PLANKS.defaultBlockState(), 3);
                }
                boolean edge = Math.abs(x) == 2 || Math.abs(z) == 2;
                for (int y = 0; y <= 1; y++) {
                    BlockPos pos = center.offset(x, y, z);
                    if (edge && !(pos.getX() == gate.getX() && pos.getZ() == gate.getZ())) {
                        level.setBlock(pos, Blocks.IRON_BARS.defaultBlockState(), 3);
                        bars.add(pos);
                    } else {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                    }
                }
                level.setBlock(center.offset(x, 2, z), Blocks.OAK_SLAB.defaultBlockState(), 3);
            }
        }
        level.setBlock(gate, Blocks.OAK_FENCE_GATE.defaultBlockState()
                .setValue(FenceGateBlock.FACING, front), 3);
        // соединяем прутья между собой
        for (BlockPos pos : bars) {
            level.setBlock(pos, Block.updateFromNeighbourShapes(level.getBlockState(pos), level, pos), 3);
        }
    }
}
