package com.example.shatteredislands.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;

/** Client-only lookups for common code, reached only when running on a client. */
public final class ClientAccess {
    private ClientAccess() {}

    public static Level level() {
        return Minecraft.getInstance().level;
    }
}
