package com.example.shatteredislands.entity;

import com.example.shatteredislands.ModEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.level.Level;

/**
 * A sheep native to the Shattered Islands: never takes fall damage, and its lambs are sky sheep too,
 * with wool colour mixed from the parents as in vanilla.
 */
public class ShatteredSheep extends Sheep {
    public ShatteredSheep(EntityType<? extends Sheep> type, Level level) {
        super(type, level);
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public Sheep getBreedOffspring(ServerLevel level, AgeableMob otherParent) {
        // Vanilla works out the lamb's colour; copy it onto a sky sheep. The vanilla lamb is never added.
        Sheep vanillaLamb = super.getBreedOffspring(level, otherParent);
        ShatteredSheep lamb = ModEntities.SHATTERED_SHEEP.get().create(level);
        if (lamb != null && vanillaLamb != null) {
            lamb.setColor(vanillaLamb.getColor());
        }
        return lamb;
    }

    /** Spreads its metal wings and glides down instead of falling. */
    @Override
    public void aiStep() {
        super.aiStep();
        Glide.apply(this);
    }
}
