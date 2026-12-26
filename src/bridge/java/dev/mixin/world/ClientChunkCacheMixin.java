package dev.mixin.world;

import dev.boot.Ruhtles;
import dev.core.event.world.ChunkDataEvent;
import dev.core.event.world.ChunkUnloadEvent;
import dev.gfx.world.ClientChunkColumns;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.spongepowered.asm.mixin.Unique;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheMixin implements ClientChunkColumns {
    @Unique
    private final LongOpenHashSet ruhtles$loadedColumns = new LongOpenHashSet();

    @Override
    public void ruhtles$appendLoadedColumns(LongSet target) {
        var source = (ClientChunkCache) (Object) this;
        ruhtles$loadedColumns.removeIf(key -> !source.hasChunk(ChunkPos.getX(key), ChunkPos.getZ(key)));
        target.addAll(ruhtles$loadedColumns);
    }
    @Inject(method = "replaceWithPacketData", at = @At("RETURN"))
    private void onReplaceWithPacketData(int chunkX, int chunkZ, ClientboundLevelChunkPacketData chunkData, CallbackInfoReturnable<LevelChunk> cir) {
        LevelChunk chunk = cir.getReturnValue();
        if (chunk != null) {
            ruhtles$loadedColumns.add(ChunkPos.pack(chunkX, chunkZ));
            Ruhtles.EVENT_BUS.post(ChunkDataEvent.get(chunk));
        }
    }

    @Inject(method = "drop", at = @At("HEAD"))
    private void onDrop(ChunkPos pos, CallbackInfo ci) {
        ruhtles$loadedColumns.remove(pos.pack());
        Ruhtles.EVENT_BUS.post(ChunkUnloadEvent.get(pos));
    }
}
