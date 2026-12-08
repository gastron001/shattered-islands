package com.example.shatteredislands.compat;

import dev.egg.dimensionalsable.SubLevelWarper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.level.ServerLevel;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Moves ships to another dimension with Dimensional Sable 1.1 or newer (mod id
 * {@code dimensional_sable}), which shares Sable's storage slots across dimensions, so a ship
 * never finds its slot taken on the other side. Ships tied to it (ropes, hinges) go along, keeping
 * their place; so do contraptions, players and other entities on board, seated ones staying seated.
 *
 * <p>Only loaded when that version is installed (see {@link SableRiftShips#WARPER}).
 */
final class DimensionalSableWarp {
    private DimensionalSableWarp() {}

    /** Ids of the ship and every ship tied to it: all of them go through together. */
    static List<UUID> group(ServerSubLevel ship) {
        List<UUID> ids = new ArrayList<>();
        for (ServerSubLevel s : SubLevelWarper.getSubLevelGroup(ship)) {
            ids.add(s.getUniqueId());
        }
        return ids;
    }

    /**
     * Moves the ship (and those tied to it) to {@code to}, its pose position ending up at
     * {@code position}, turned the same way, keeping its speed and spin.
     *
     * @return how many ships were moved (0: nothing changed)
     * @throws RuntimeException if Dimensional Sable could not move it, for example because it does
     *                          not fit in the other dimension's height
     */
    static int warp(ServerSubLevel ship, ServerLevel to, Vector3d position) {
        return SubLevelWarper.warpConnectedSubLevels(ship, to, position, new Quaterniond());
    }
}
