package com.example.shatteredislands.entity;

import com.example.shatteredislands.ModEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.Level;

/** A cow native to the Shattered Islands: never takes fall damage, and its calves are sky cows too. */
public class ShatteredCow extends Cow {
    public ShatteredCow(EntityType<? extends Cow> type, Level level) {
        super(type, level);
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public Cow getBreedOffspring(ServerLevel level, AgeableMob otherParent) {
        return ModEntities.SHATTERED_COW.get().create(level);
    }

    /** Spreads its metal wings and glides down instead of falling. */
    @Override
    public void aiStep() {
        super.aiStep();
        Glide.apply(this);
    }
}
