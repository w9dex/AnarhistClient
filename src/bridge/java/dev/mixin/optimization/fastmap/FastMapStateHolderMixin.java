package dev.mixin.optimization.fastmap;

import dev.optimization.ducks.FastMapStateHolder;
import dev.optimization.fastmap.FastMap;
import dev.optimization.impl.FastMapStateHolderImpl;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = StateHolder.class, priority = 900)
public abstract class FastMapStateHolderMixin<O, S> implements FastMapStateHolder<S> {
    @Shadow
    @Final
    @Mutable
    private Comparable<?>[] propertyValues;
    @Shadow
    @Final
    protected O owner;

    @Shadow
    public abstract boolean isSingletonState();

    @Unique
    private int ruhtles$globalTableIndex;
    @Unique
    private FastMap<S> ruhtles$globalTable;

    @Overwrite
    private <T extends Comparable<T>, V extends T> S setValueInternal(Property<T> property, int propertyIndex, V value) {
        int valueIndex = property.getInternalIndex(value);
        if (valueIndex < 0) {
            throw new IllegalArgumentException("Cannot set property " + property + " to " + value + " on " + this.owner + ", it is not an allowed value");
        } else {
            return ruhtles$globalTable.with(this.ruhtles$globalTableIndex, propertyIndex, valueIndex);
        }
    }

    @Overwrite
    void initializeNeighbors(S[][] neighbors) {
        if (!this.isSingletonState()) {
            throw new UnsupportedOperationException("Neighbor arrays are replaced, this is only called for singleton states");
        }
    }

    @Redirect(
            method = {"getNullableValue", "lambda$getValues$0"},
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/level/block/state/StateHolder;propertyValues:[Ljava/lang/Comparable;",
                    opcode = Opcodes.GETFIELD,
                    args = "array=get"
            )
    )
    private Comparable<?> redirectPropertyValueAccess(Comparable<?>[] values, int index) {
        return FastMapStateHolderImpl.getPropertyValue(
                values, ruhtles$globalTable, ruhtles$globalTableIndex, index
        );
    }

    @Override
    public void ruhtles$setStateMap(FastMap<S> stateMap, int tableIndex) {
        ruhtles$globalTable = stateMap;
        ruhtles$globalTableIndex = tableIndex;
        this.propertyValues = null;
    }
}
