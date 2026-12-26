package dev.gfx.world;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

public final class StandIn {
    private static int nextId = -3_000_000;

    private StandIn() {
    }

    public static @Nullable PlayerSkin skinOf(@Nullable Entity victim) {
        return victim instanceof AbstractClientPlayer player ? player.getSkin() : null;
    }

    public static @Nullable Entity create(ClientLevel level, Entity victim, @Nullable PlayerSkin skin, Vec3 at, float yaw) {
        Entity copy;
        if (victim instanceof Player player) {
            GameProfile profile = new GameProfile(UUID.randomUUID(), player.getGameProfile().name());
            copy = new RemotePlayer(level, profile) {
                @Override
                public PlayerSkin getSkin() {
                    return skin != null ? skin : super.getSkin();
                }
            };
        } else {
            copy = victim.getType().create(level, EntitySpawnReason.LOAD);
        }
        if (copy == null) return null;
        copy.setId(nextId--);
        copy.setNoGravity(true);
        copy.noPhysics = true;
        copy.setSilent(true);
        face(copy, yaw);
        copy.setPos(at.x, at.y, at.z);
        copy.xo = at.x;
        copy.yo = at.y;
        copy.zo = at.z;
        return copy;
    }

    public static void face(Entity entity, float yaw) {
        entity.setYRot(yaw);
        entity.yRotO = yaw;
        if (entity instanceof LivingEntity living) {
            living.yBodyRot = yaw;
            living.yBodyRotO = yaw;
            living.yHeadRot = yaw;
            living.yHeadRotO = yaw;
        }
    }

    public static void moveTo(Entity entity, Vec3 to) {
        Vec3 from = entity.position();
        entity.xo = from.x;
        entity.yo = from.y;
        entity.zo = from.z;
        entity.setPos(to.x, to.y, to.z);
        entity.setDeltaMovement(Vec3.ZERO);
    }
}
