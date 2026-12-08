package com.example.shatteredislands.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets a player hovering on a Cloudstep Charm (see CloudCharm) not count as floating, which servers kick for. */
@Mixin(ServerGamePacketListenerImpl.class)
public interface ServerGamePacketListenerAccessor {
    @Accessor("aboveGroundTickCount")
    void shatteredislands$setAboveGroundTickCount(int ticks);
}
