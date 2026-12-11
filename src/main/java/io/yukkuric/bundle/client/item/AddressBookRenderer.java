package io.yukkuric.bundle.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.yukkuric.bundle.item.AddressBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ShulkerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** 物品模型：潜影贝外壳，记录地址后打开上半壳并在底座上显示目标方块的缩小模型 */
public class AddressBookRenderer extends BlockEntityWithoutLevelRenderer {
    /** 目标方块模型相对整格的比例 */
    private static final float TARGET_SCALE = 0.65F;

    private final ShulkerModel<?> model;

    public AddressBookRenderer(BlockEntityRenderDispatcher dispatcher, EntityModelSet modelSet) {
        super(dispatcher, modelSet);
        this.model = new ShulkerModel<>(modelSet.bakeLayer(ModelLayers.SHULKER));
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext displayContext, PoseStack pose,
                             MultiBufferSource buffer, int light, int overlay) {
        AddressBook.Location location = AddressBook.getLocation(stack, AddressBook.getSelectedSlot(stack));
        BlockState target = location == null ? null
                : location.blockState().filter(state -> !state.isAir()).orElse(null);

        // 与潜影盒方块实体一致：翻转模型使其落在方块空间 0..1 内
        VertexConsumer consumer = Sheets.DEFAULT_SHULKER_TEXTURE_LOCATION.buffer(buffer, RenderType::entityCutoutNoCull);
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        pose.scale(1F, -1F, -1F);
        pose.translate(0F, -1F, 0F);
        // head 不在 parts() 内，只渲染 base；已记录地址时不渲染上半壳 lid
        model.getLid().visible = location == null;
        model.renderToBuffer(pose, consumer, light, overlay);
        pose.popPose();

        if (target != null) {
            // 缩小版目标方块下沉嵌入底座
            pose.pushPose();
            pose.translate(0.5F, 0.5F, 0.5F);
            pose.scale(TARGET_SCALE, TARGET_SCALE, TARGET_SCALE);
            pose.translate(-0.5F, -0.4F, -0.5F);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(target, pose, buffer, light, overlay);
            pose.popPose();
        }
    }
}
