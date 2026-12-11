package io.yukkuric.bundle.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.yukkuric.bundle.YukkuriCBundleMod;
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
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 物品模型：潜影贝外壳，记录地址后打开上半壳并在底座上显示目标方块的缩小模型 */
public class AddressBookRenderer extends BlockEntityWithoutLevelRenderer {
    /** 目标方块模型相对整格的比例 */
    private static final float TARGET_SCALE = 0.65F;
    /** 方块 -> 方块实体类型，一个方块最多对应一种 */
    private static final Map<Block, Optional<BlockEntityType<?>>> BLOCK_ENTITY_TYPES = new HashMap<>();
    /** 缓存的 dummy 方块实体，避免逐帧创建 */
    private static final Map<BlockState, BlockEntity> DUMMY_BLOCK_ENTITIES = new HashMap<>();
    /** 渲染失败的方块状态，后续直接回退默认模型，避免逐帧重试 */
    private static final Set<BlockState> FAILED_RENDER_STATES = new HashSet<>();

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
            renderBlock(target, pose, buffer, light, overlay);
            pose.popPose();
        }
    }

    /** 按方块自身的渲染方式绘制：ENTITYBLOCK_ANIMATED 走方块实体渲染器，其余走默认模型 */
    private static void renderBlock(BlockState state, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
        Minecraft minecraft = Minecraft.getInstance();
        if (state.getRenderShape() == RenderShape.ENTITYBLOCK_ANIMATED && !FAILED_RENDER_STATES.contains(state)) {
            BlockEntity be = dummyBlockEntity(state);
            var dispatcher = minecraft.getBlockEntityRenderDispatcher();
            if (be != null && dispatcher.getRenderer(be) != null) {
                try {
                    // 用独立 PoseStack 渲染，渲染器中途抛异常也不会污染外层栈
                    dispatcher.renderItem(be, isolatedPose(pose), buffer, light, overlay);
                    return;
                } catch (RuntimeException e) {
                    FAILED_RENDER_STATES.add(state);
                    YukkuriCBundleMod.LOGGER.warn("Failed to render block entity for {}, falling back to block model", state, e);
                }
            }
        }
        minecraft.getBlockRenderer().renderSingleBlock(state, pose, buffer, light, overlay);
    }

    private static PoseStack isolatedPose(PoseStack source) {
        PoseStack isolated = new PoseStack();
        isolated.last().pose().set(source.last().pose());
        isolated.last().normal().set(source.last().normal());
        return isolated;
    }

    private static BlockEntity dummyBlockEntity(BlockState state) {
        BlockEntity cached = DUMMY_BLOCK_ENTITIES.get(state);
        if (cached != null) return cached;

        BlockEntityType<?> type = BLOCK_ENTITY_TYPES.computeIfAbsent(state.getBlock(), block -> {
            for (BlockEntityType<?> candidate : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
                if (candidate.isValid(state)) return Optional.of(candidate);
            }
            return Optional.empty();
        }).orElse(null);
        if (type == null) return null;

        BlockEntity be = type.create(BlockPos.ZERO, state);
        if (be != null) DUMMY_BLOCK_ENTITIES.put(state, be);
        return be;
    }
}
