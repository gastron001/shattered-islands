package com.example.shatteredislands.rift;

import com.example.shatteredislands.ModSounds;
import com.example.shatteredislands.SharedAdvancements;
import com.example.shatteredislands.ShatteredIslands;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.ColumnPosArgument;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.ChatFormatting;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Rift commands, for operators only (permission level 2); their replies go only to the operator
 * who ran them (and other operators, as with vanilla commands). One exception: the player
 * {@link #GUEST} may start one rift event ({@code /shatteredislands rift <x> <z>}) without being an
 * operator, once per world (kept with the player):
 * <ul>
 *   <li>{@code /shatteredislands rift <x> <z>}: a rift opening in the overworld sky, with the
 *       sequence below.</li>
 *   <li>{@code /shatteredislands rift open <x> <z>}: a rift there that is open at once.</li>
 *   <li>{@code /shatteredislands rift remove}: removes the world's rift (for testing).</li>
 * </ul>
 * There can be only one rift per world, and only in the overworld: the commands refuse otherwise.
 * Messages of the sequence appear just below the crosshair, not in chat, for every player.
 *
 * <ol>
 *   <li>0 s: every player in the overworld hears of a faint crackling, with its direction from them.</li>
 *   <li>5 s: crackling starts for every player in the overworld and gets louder for 10 s, then holds.</li>
 *   <li>15 s: players in range see cracks spreading across the sky; those right under it have their
 *       eyes drawn up to it and are held still (see RiftSpectacle).</li>
 *   <li>35 s: a breaking sound for everyone in the overworld, and players in range learn a strange rift has opened. The crackling stops.
 *       {@link #SWORD_DELAY} ticks later a giant sword pierces out through the rift, falls and blasts
 *       a crater where it lands (entity/RiftSword); the eyes held follow it down.</li>
 * </ol>
 * From the start until the sword shatters, no hostile mob comes near (RiftSpectacle).
 */
public final class RiftEvents {
    /** Players within this many blocks (horizontally) get the later messages. Everyone in the overworld hears the sounds. */
    public static final int RANGE = 500;

    private static final int CRACKLE_START = 5 * 20;
    private static final int CRACKLE_FULL = 15 * 20;
    private static final int CRACKS_MESSAGE = CRACKLE_FULL;
    private static final int BREAK = CRACKS_MESSAGE + 20 * 20;
    /** Ticks from the rift breaking open to the sword piercing out of it. */
    private static final int SWORD_DELAY = 40;
    private static final float QUIETEST = 0.15f;
    /** Players within this many blocks (horizontally) of the rift are told it is right above them. */
    private static final int ABOVE_RADIUS = 100;
    /** Sounds are played this far from the player, towards the rift, so they come from its direction. */
    private static final double SOUND_DISTANCE = 6;

    private static final List<Rift> ACTIVE = new ArrayList<>();

    /** How long each message stays on screen, fades included. */
    private static final int MESSAGE_TICKS = 110;

    /**
     * With Do U Know De Y installed, which needs the sky above y=249 kept free, rifts keep below it
     * (y=220-249); without it they open where they used to, higher up (y=285-315).
     */
    public static final boolean LOW_SKY = net.neoforged.fml.ModList.get().isLoaded("douknowdey");
    /** The highest a rift may be, with Do U Know De Y and without. */
    public static final int LOW_CEILING = 249, HIGH_CEILING = 315;
    public static final int CEILING = LOW_SKY ? LOW_CEILING : HIGH_CEILING;
    /**
     * How far below the ceiling a rift may open, at random. A rift's saved height is moved between the
     * two ranges by the difference of the ceilings as the mod comes and goes (RiftData#all).
     */
    public static final int HEIGHT_SPREAD = LOW_SKY ? 29 : 30;
    /** The middle of that, for rifts saved before their heights were kept. */
    public static final int HEIGHT = CEILING - HEIGHT_SPREAD / 2;

    private static final class Rift {
        final int x;
        final int y;
        final int z;
        int age;
        int nextCrackle = CRACKLE_START;
        /** Set once it has broken open; from then on clients draw the rift sky near it. */
        boolean opened;

        Rift(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private RiftEvents() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(RiftEvents::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(RiftEvents::onServerTick);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                PacketDistributor.sendToPlayer(player, skyPayload(player.server));
                for (Rift rift : ACTIVE) {
                    if (!rift.opened) {
                        PacketDistributor.sendToPlayer(player, new RiftEventPayload(rift.x, rift.y, rift.z, rift.age, BREAK));
                    }
                }
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> ACTIVE.clear());
    }

    /**
     * The one player who may start a rift event without being an operator: once, and only while the world has
     * never had a rift (RiftData.hadRift), so not after the event, whoever started it.
     */
    private static final String GUEST = "gastron001";
    /** Kept with that player once they have used it. */
    private static final String GUEST_USED_TAG = "shatteredislands_rift_start_used";

    private static boolean operator(CommandSourceStack source) {
        return source.hasPermission(2);
    }

    /** The guest, who has not started their one event yet, in a world that has had no rift yet. */
    private static boolean guestMayStart(CommandSourceStack source) {
        return source.getEntity() instanceof ServerPlayer player && GUEST.equals(player.getGameProfile().getName())
                && !kept(player).getBoolean(GUEST_USED_TAG)
                && !RiftData.get(source.getServer().overworld()).hadRift();
    }

    /** Player data that survives death (the rest is dropped on respawn). */
    private static net.minecraft.nbt.CompoundTag kept(ServerPlayer player) {
        net.minecraft.nbt.CompoundTag data = player.getPersistentData();
        if (!data.contains(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG)) {
            data.put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, new net.minecraft.nbt.CompoundTag());
        }
        return data.getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal(ShatteredIslands.MOD_ID)
                .requires(source -> operator(source) || guestMayStart(source))
                .then(Commands.literal("rift")
                        .then(Commands.literal("open")
                                .requires(RiftEvents::operator)
                                .then(Commands.argument("position", ColumnPosArgument.columnPos())
                                        .executes(context -> create(context, true))))
                        .then(Commands.literal("remove")
                                .requires(RiftEvents::operator)
                                .executes(RiftEvents::remove))
                        .then(Commands.argument("position", ColumnPosArgument.columnPos())
                                .executes(context -> create(context, false)))));
    }

    /** A new rift, with the opening sequence or ({@code instant}) open at once. */
    private static int create(com.mojang.brigadier.context.CommandContext<CommandSourceStack> context, boolean instant)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        if (source.getLevel().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            source.sendFailure(Component.translatable("shatteredislands.rift.overworld_only"));
            return 0;
        }
        ColumnPos pos = ColumnPosArgument.getColumnPos(context, "position");
        MinecraftServer server = source.getServer();
        RiftData data = RiftData.get(server.overworld());
        int[] all = data.all();
        if (all.length >= 3) {
            int n = all.length - 3;
            source.sendFailure(Component.translatable("shatteredislands.rift.exists", all[n], all[n + 1], all[n + 2]));
            return 0;
        }
        int y = CEILING - server.overworld().getRandom().nextInt(HEIGHT_SPREAD + 1);
        data.add(pos.x(), y, pos.z());
        // The world has had its rift now: a non-operator's way to start one goes from every list.
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            server.getCommands().sendCommands(player);
        }
        if (instant) {
            // Open right away: clients draw it and its sky (fading in), ships and players can go through.
            PacketDistributor.sendToAllPlayers(skyPayload(server));
            SharedAdvancements.grant(server, "rift_opened");
            com.example.shatteredislands.entity.RiftSword.spawn(server.overworld(), pos.x(), y, pos.z());
            source.sendSuccess(() -> Component.translatable("shatteredislands.rift.opened_now", pos.x(), y, pos.z()), true);
        } else {
            start(server, pos.x(), y, pos.z());
            source.sendSuccess(() -> Component.translatable("shatteredislands.rift.started", pos.x(), y, pos.z()), true);
            if (!operator(source) && source.getEntity() instanceof ServerPlayer guest) {
                // Their one use is spent too (their list was sent again above).
                kept(guest).putBoolean(GUEST_USED_TAG, true);
            }
        }
        return 1;
    }

    /** Removes the world's rift (all of them, for worlds from before the one-rift limit), opening or open. */
    private static int remove(com.mojang.brigadier.context.CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        MinecraftServer server = source.getServer();
        RiftData data = RiftData.get(server.overworld());
        int[] all = data.all();
        if (all.length < 3) {
            source.sendFailure(Component.translatable("shatteredislands.rift.none"));
            return 0;
        }
        int n = all.length - 3;
        int x = all[n], y = all[n + 1], z = all[n + 2];
        data.clear();
        ACTIVE.clear();
        RiftSpectacle.end(server.overworld());
        // A negative break time tells clients to drop rifts that are still opening.
        PacketDistributor.sendToAllPlayers(new RiftEventPayload(0, 0, 0, 0, -1));
        PacketDistributor.sendToAllPlayers(skyPayload(server));
        source.sendSuccess(() -> Component.translatable("shatteredislands.rift.removed", x, y, z), true);
        return 1;
    }

    /**
     * A rift event at x, z, as the command starts one, at a random height; for the legend's prophecy
     * (lore/Legend). Nothing if the world has a rift already.
     *
     * @return whether it started
     */
    public static boolean startAt(MinecraftServer server, int x, int z) {
        RiftData data = RiftData.get(server.overworld());
        if (data.all().length >= 3) {
            return false;
        }
        int y = CEILING - server.overworld().getRandom().nextInt(HEIGHT_SPREAD + 1);
        data.add(x, y, z);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            server.getCommands().sendCommands(player);
        }
        start(server, x, y, z);
        return true;
    }

    public static void start(MinecraftServer server, int x, int y, int z) {
        Rift rift = new Rift(x, y, z);
        ACTIVE.add(rift);
        RiftSpectacle.begin(x, y, z);
        PacketDistributor.sendToAllPlayers(new RiftEventPayload(x, y, z, 0, BREAK));
        for (ServerPlayer player : server.overworld().players()) {
            show(player, 1, message("shatteredislands.rift.distant", player, rift)
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty()) {
            return;
        }
        ServerLevel overworld = event.getServer().overworld();
        ACTIVE.removeIf(rift -> tick(overworld, rift));
    }

    /** @return true when the event is over */
    private static boolean tick(ServerLevel level, Rift rift) {
        rift.age++;
        RandomSource random = level.getRandom();

        if (rift.age >= rift.nextCrackle && rift.age < BREAK) {
            float ramp = Mth.clamp((rift.age - CRACKLE_START) / (float) (CRACKLE_FULL - CRACKLE_START), 0, 1);
            float volume = Mth.lerp(ramp, QUIETEST, 1);
            // Overlapping crackle clips at random pitches; heavier crackling, electric bursts and
            // (once the cracks spread) a strange signal join in more often as it builds up.
            float crackPitch = 0.85f + random.nextFloat() * 0.3f;
            boolean bass = random.nextFloat() < 0.15f + 0.35f * ramp;
            float bassPitch = 0.8f + random.nextFloat() * 0.3f;
            boolean spark = random.nextFloat() < 0.1f + 0.3f * ramp;
            float sparkPitch = 0.75f + random.nextFloat() * 0.5f;
            boolean signal = rift.age > CRACKS_MESSAGE && random.nextInt(8) == 0;
            for (ServerPlayer player : level.players()) {
                play(player, rift, ModSounds.RIFT_CRACKLE.get(), volume, crackPitch);
                if (bass) {
                    play(player, rift, ModSounds.RIFT_CRACKLE_BASS.get(), volume * 0.9f, bassPitch);
                }
                if (spark) {
                    play(player, rift, ModSounds.RIFT_STATIC.get(), volume * 0.8f, sparkPitch);
                }
                if (signal) {
                    play(player, rift, ModSounds.RIFT_SIGNAL.get(), volume * 0.6f, 0.9f + random.nextFloat() * 0.2f);
                }
            }
            // Clips are about 2 seconds, so they overlap into a continuous, changing crackle.
            rift.nextCrackle = rift.age + 16 + random.nextInt(20);
        }

        if (rift.age == CRACKS_MESSAGE) {
            RiftSpectacle.watch();
            for (ServerPlayer player : level.players()) {
                play(player, rift, ModSounds.RIFT_SIGNAL.get(), 1f, 1f);
            }
            for (ServerPlayer player : inRange(level, rift)) {
                show(player, 2, message("shatteredislands.rift.cracks", player, rift)
                        .withStyle(ChatFormatting.AQUA));
            }
        }

        if (rift.age == BREAK) {
            for (ServerPlayer player : level.players()) {
                play(player, rift, ModSounds.RIFT_SHATTER.get(), 2f, 0.9f);
                play(player, rift, ModSounds.RIFT_SHATTER.get(), 2f, 0.65f);
                play(player, rift, ModSounds.RIFT_CRACKLE_BASS.get(), 1.5f, 0.6f);
                play(player, rift, SoundEvents.END_PORTAL_SPAWN, 0.8f, 0.7f);
            }
            for (ServerPlayer player : inRange(level, rift)) {
                show(player, 3, message("shatteredislands.rift.opened", player, rift)
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
            }
            rift.opened = true;
            PacketDistributor.sendToAllPlayers(skyPayload(level.getServer()));
            SharedAdvancements.grant(level.getServer(), "rift_opened");  // for the whole server
        }

        if (rift.age == BREAK + SWORD_DELAY) {
            RiftSpectacle.follow(level, com.example.shatteredislands.entity.RiftSword.spawn(level, rift.x, rift.y, rift.z));
            return true;
        }
        return false;
    }

    /**
     * Shows the message just below the player's crosshair. The stage (1 to 3) only makes the last
     * message tremble. Drawn by the client, so it follows the GUI scale.
     */
    private static void show(ServerPlayer player, int stage, Component message) {
        PacketDistributor.sendToPlayer(player, new RiftMessagePayload(message, stage, MESSAGE_TICKS));
    }

    /** Every recorded rift except those still building up (not open yet). */
    private static RiftSkyPayload skyPayload(MinecraftServer server) {
        List<Integer> open = new ArrayList<>();
        for (int[] rift : openRifts(server)) {
            open.add(rift[0]);
            open.add(rift[1]);
            open.add(rift[2]);
        }
        return new RiftSkyPayload(open);
    }

    /** Every rift in the overworld that has broken open, oldest first, as {x, y, z}. */
    public static List<int[]> openRifts(MinecraftServer server) {
        int[] all = RiftData.get(server.overworld()).all();
        List<int[]> open = new ArrayList<>();
        for (int i = 0; i + 2 < all.length; i += 3) {
            int x = all[i];
            int z = all[i + 2];
            boolean pending = ACTIVE.stream().anyMatch(r -> !r.opened && r.x == x && r.z == z);
            if (!pending) {
                open.add(new int[]{x, all[i + 1], z});
            }
        }
        return open;
    }

    private static List<ServerPlayer> inRange(ServerLevel level, Rift rift) {
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            double dx = player.getX() - rift.x;
            double dz = player.getZ() - rift.z;
            if (dx * dx + dz * dz <= (double) RANGE * RANGE) {
                players.add(player);
            }
        }
        return players;
    }

    /**
     * Plays a sound to one player only, a few blocks away from them in the direction of the rift,
     * up and down included: from below it the sound comes from overhead.
     */
    private static void play(ServerPlayer player, Rift rift, SoundEvent sound, float volume, float pitch) {
        double dx = rift.x + 0.5 - player.getX();
        double dy = rift.y + 0.5 - player.getEyeY();
        double dz = rift.z + 0.5 - player.getZ();
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double scale = distance > SOUND_DISTANCE ? SOUND_DISTANCE / distance : 1;
        Holder<SoundEvent> holder = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound);
        player.connection.send(new ClientboundSoundPacket(holder, SoundSource.AMBIENT,
                player.getX() + dx * scale, player.getEyeY() + dy * scale, player.getZ() + dz * scale,
                volume, pitch, player.getRandom().nextLong()));
    }

    private static net.minecraft.network.chat.MutableComponent message(String key, ServerPlayer player, Rift rift) {
        return Component.translatable(key, Component.translatable(direction(player, rift)));
    }

    /** Compass direction from the player to the rift, in eight steps. North is -Z. */
    private static String direction(ServerPlayer player, Rift rift) {
        double dx = rift.x + 0.5 - player.getX();
        double dz = rift.z + 0.5 - player.getZ();
        if (dx * dx + dz * dz <= (double) ABOVE_RADIUS * ABOVE_RADIUS) {
            return "shatteredislands.direction.above";
        }
        // 0 = north, going clockwise.
        double degrees = Math.toDegrees(Math.atan2(dx, -dz));
        int sector = Math.floorMod((int) Math.round(degrees / 45), 8);
        String[] names = {"north", "north_east", "east", "south_east", "south", "south_west", "west", "north_west"};
        return "shatteredislands.direction." + names[sector];
    }
}
