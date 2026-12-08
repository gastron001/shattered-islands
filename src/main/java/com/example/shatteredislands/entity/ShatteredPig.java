package com.example.shatteredislands.entity;

import com.example.shatteredislands.ModEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.Level;

/** A pig native to the Shattered Islands: never takes fall damage, and its piglets are sky pigs too. */
public class ShatteredPig extends Pig {
    public ShatteredPig(EntityType<? extends Pig> type, Level level) {
        super(type, level);
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public Pig getBreedOffspring(ServerLevel level, AgeableMob otherParent) {
        return ModEntities.SHATTERED_PIG.get().create(level);
    }

    /** Spreads its metal wings and glides down instead of falling. */
    @Override
    public void aiStep() {
        super.aiStep();
        Glide.apply(this);
    }
}
