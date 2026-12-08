package com.example.shatteredislands.client.rift;

import com.example.shatteredislands.rift.SwordPedestalBlock;
import com.example.shatteredislands.rift.SwordPedestalBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.Direction;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * A sword pedestal's sword, standing blade down in the slot on its top, and the name engraved on
 * the plaque leaning on its front, inside the frame, in up to three lines.
 */
public class SwordPedestalRenderer implements BlockEntityRenderer<SwordPedestalBlockEntity> {
    /** The top of the pedestal, in blocks. */
    private static final float TOP = 8 / 16f;
    /**
     * The plaque (as in tools/make_sword_rifts.py): its front's foot, out from the middle; how far it leans
     * back, in degrees; and within the frame, its middle up the slope from the foot and its width, in blocks.
     */
    private static final float FACE = 7 / 16f, LEAN = 22.5f, FACE_MIDDLE = 4.33f / 16, FACE_WIDTH = 6.5f / 16;
    /** Font units across the face. */
    private static final int TEXT_WIDTH = 48;
    /** The engraving's colour on every stone: a bright, pale violet, the colour of the rift's magic. */
    private static final int ENGRAVING = 0xFFD6B4FF;
    /** How far off the plaque the letters are drawn, in blocks. */
    private static final float TEXT_LIFT = 0.003f;
    private final Font font;
    private final ItemRenderer items;

    public SwordPedestalRenderer(BlockEntityRendererProvider.Context context) {
        font = context.getFont();
        items = context.getItemRenderer();
    }

    @Override
    public void render(SwordPedestalBlockEntity pedestal, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        Direction facing = pedestal.getBlockState().getValue(SwordPedestalBlock.FACING);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        ItemStack sword = pedestal.sword();
        if (!sword.isEmpty()) {
            pose.pushPose();
            pose.translate(0, TOP + 0.36, 0);
            // The fixed display turns the sprite round, so its tip is top left here: turned to point down.
            pose.mulPose(Axis.ZP.rotationDegrees(135));
            pose.scale(0.8f, 0.8f, 0.8f);
            items.renderStatic(sword, ItemDisplayContext.FIXED, light, overlay, pose, buffers, pedestal.getLevel(), 0);
            pose.popPose();
        }
        engraving(pedestal, pose, buffers, light);
        pose.popPose();
    }

    private void engraving(SwordPedestalBlockEntity pedestal, PoseStack pose, MultiBufferSource buffers, int light) {
        List<FormattedCharSequence> lines = font.split(pedestal.name(), TEXT_WIDTH);
        if (lines.isEmpty()) {
            return;
        }
        lines = lines.subList(0, Math.min(3, lines.size()));
        float scale = FACE_WIDTH / TEXT_WIDTH;
        pose.pushPose();
        pose.translate(0, 0, FACE);
        pose.mulPose(Axis.XP.rotationDegrees(-LEAN));   // up the plaque's slope
        pose.translate(0, FACE_MIDDLE, TEXT_LIFT);
        pose.scale(scale, -scale, scale);
        float top = -lines.size() * font.lineHeight / 2f;
        for (int i = 0; i < lines.size(); i++) {
            FormattedCharSequence line = lines.get(i);
            font.drawInBatch(line, -font.width(line) / 2f, top + i * font.lineHeight, ENGRAVING, false,
                    pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, light);
        }
        pose.popPose();
    }
}
