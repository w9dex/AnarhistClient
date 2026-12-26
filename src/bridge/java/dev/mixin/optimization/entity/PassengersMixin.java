package dev.mixin.optimization.entity;

import com.google.common.collect.ImmutableList;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Entity.class)
public abstract class PassengersMixin {
    @Shadow
    private ImmutableList<Entity> passengers;

    @Overwrite
    private Stream<Entity> getIndirectPassengersStream() {
        return passengers.isEmpty() ? Stream.empty() : ruhtles$riders(false).stream();
    }

    @Overwrite
    public Stream<Entity> getSelfAndPassengers() {
        return passengers.isEmpty() ? Stream.of((Entity) (Object) this) : ruhtles$riders(true).stream();
    }

    @Overwrite
    public Stream<Entity> getPassengersAndSelf() {
        if (passengers.isEmpty()) {
            return Stream.of((Entity) (Object) this);
        }
        List<Entity> out = new ArrayList<>();
        ruhtles$collectRidersFirst(out);
        return out.stream();
    }

    @Overwrite
    public Iterable<Entity> getIndirectPassengers() {
        return passengers.isEmpty() ? List.of() : ruhtles$riders(false);
    }

    @Unique
    private List<Entity> ruhtles$riders(boolean withSelf) {
        List<Entity> out = new ArrayList<>();
        if (withSelf) {
            out.add((Entity) (Object) this);
        }
        ruhtles$collect(out);
        return out;
    }

    @Unique
    private void ruhtles$collect(List<Entity> out) {
        for (Entity passenger : passengers) {
            out.add(passenger);
            ((PassengersMixin) (Object) passenger).ruhtles$collect(out);
        }
    }

    @Unique
    private void ruhtles$collectRidersFirst(List<Entity> out) {
        for (Entity passenger : passengers) {
            ((PassengersMixin) (Object) passenger).ruhtles$collectRidersFirst(out);
        }
        out.add((Entity) (Object) this);
    }
}
