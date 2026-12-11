package io.yukkuric.bundle.item;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public class AddressBook extends Item implements ShiftScrollable {
    public static final String ID = "address_book";
    public static final int MAX_SLOTS = 64;
    public static final Properties PROPS = new Properties()
            .stacksTo(1).rarity(Rarity.RARE);

    public AddressBook() {
        super(PROPS);
    }

    /** shift+右键：点中方块记录该方块；点空或实体时清除当前槽位 */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;

        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        ItemStack stack = context.getItemInHand();
        applySlotChange(level, player, stack, getSelectedSlot(stack),
                Optional.of(new Location(level.dimension(), pos, context.getClickedFace(), Optional.of(level.getBlockState(pos)))));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;
        clearSlot(player, stack);
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }

    /** 右键：按末影珍珠的方式传送到当前槽位记录的位置 */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // shift 右键用于记录/清除地址，未点中方块时清除当前槽位
        if (player.isShiftKeyDown()) {
            clearSlot(player, stack);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        Location location = getLocation(stack, getSelectedSlot(stack));
        if (location == null) {
            if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.displayClientMessage(
                        Component.translatable("tooltip.yukkuric_bundle.address_book.empty"), true);
            }
            return InteractionResultHolder.pass(stack);
        }

        if (player instanceof ServerPlayer serverPlayer) {
            var targetLevel = serverPlayer.server.getLevel(location.dimension());
            Vec3 target = Vec3.atBottomCenterOf(location.target());
            // 骑乘时传送载具，载具会带着玩家一起过去
            Entity toTeleport = serverPlayer.getRootVehicle();
            toTeleport.changeDimension(new DimensionTransition(targetLevel, target,
                    toTeleport.getDeltaMovement(), serverPlayer.getYRot(), serverPlayer.getXRot(),
                    DimensionTransition.DO_NOTHING));
            serverPlayer.resetFallDistance();
            serverPlayer.resetCurrentImpulseContext();
            targetLevel.playSound(null, target.x, target.y, target.z,
                    SoundEvents.PLAYER_TELEPORT, SoundSource.PLAYERS, 1f, 1f);
        }
        stack.remove(YCDataComponents.ADDRESS_BOOK_CONFIRM.get());
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** 附魔光效只反映“当前槽位是否存有坐标” */
    @Override
    public boolean isFoil(ItemStack stack) {
        return getLocation(stack, getSelectedSlot(stack)) != null;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        int slot = getSelectedSlot(stack);
        tooltip.add(Component.translatable("tooltip.yukkuric_bundle.address_book.slot", slot)
                .withStyle(ChatFormatting.GRAY));

        Location location = getLocation(stack, slot);
        if (location == null) {
            tooltip.add(Component.translatable("tooltip.yukkuric_bundle.address_book.empty")
                    .withStyle(ChatFormatting.DARK_GRAY));
        } else {
            BlockPos target = location.target();
            tooltip.add(Component.translatable("tooltip.yukkuric_bundle.address_book.location",
                            Component.translatable(location.dimension().location().toLanguageKey("dimension")),
                            target.getX(), target.getY(), target.getZ())
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    /** 像法术书一样：铁砧等途径改的名字记到当前槽位上，切槽时换回该槽位保存的名字 */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        String key = String.valueOf(getSelectedSlot(stack));

        var customName = stack.get(DataComponents.CUSTOM_NAME);
        var savedNames = stack.get(YCDataComponents.ADDRESS_BOOK_NAMES.get());

        if (customName != null) {
            if (savedNames != null) {
                if (!customName.equals(savedNames.get(key))) {
                    var mutNames = new HashMap<>(savedNames);
                    mutNames.put(key, customName);
                    stack.set(YCDataComponents.ADDRESS_BOOK_NAMES.get(), mutNames);
                }
            } else {
                var mutNames = new HashMap<String, Component>();
                mutNames.put(key, customName);
                stack.set(YCDataComponents.ADDRESS_BOOK_NAMES.get(), mutNames);
            }
        } else if (savedNames != null) {
            var mutNames = new HashMap<>(savedNames);
            mutNames.remove(key);
            if (mutNames.isEmpty()) {
                stack.remove(YCDataComponents.ADDRESS_BOOK_NAMES.get());
            } else {
                stack.set(YCDataComponents.ADDRESS_BOOK_NAMES.get(), mutNames);
            }
        }
    }

    public static int getSelectedSlot(ItemStack stack) {
        return Mth.clamp(stack.getOrDefault(YCDataComponents.ADDRESS_BOOK_SLOT.get(), 0), 0, MAX_SLOTS - 1);
    }

    public static Location getLocation(ItemStack stack, int slot) {
        var locations = stack.get(YCDataComponents.ADDRESS_BOOK_LOCATIONS.get());
        return locations == null ? null : locations.get(String.valueOf(slot));
    }

    /** 写入或清除指定槽位，location 为空表示清除 */
    public static void setLocation(ItemStack stack, int slot, Optional<Location> location) {
        var locations = stack.get(YCDataComponents.ADDRESS_BOOK_LOCATIONS.get());
        var mutLocations = locations != null ? new HashMap<>(locations) : new HashMap<String, Location>();
        if (location.isPresent()) {
            mutLocations.put(String.valueOf(slot), location.get());
        } else {
            mutLocations.remove(String.valueOf(slot));
        }
        if (mutLocations.isEmpty()) {
            stack.remove(YCDataComponents.ADDRESS_BOOK_LOCATIONS.get());
        } else {
            stack.set(YCDataComponents.ADDRESS_BOOK_LOCATIONS.get(), mutLocations);
        }
    }

    /** 清除当前槽位 */
    private static void clearSlot(Player player, ItemStack stack) {
        applySlotChange(player.level(), player, stack, getSelectedSlot(stack), Optional.empty());
    }

    /**
     * 写入或清除当前槽位：operation 为空表示清除。
     * 与槽位现有内容相同时不响应；槽位已有内容时需连续两次相同操作才真正执行。
     */
    private static void applySlotChange(Level level, Player player, ItemStack stack, int slot, Optional<Location> operation) {
        Location existing = getLocation(stack, slot);
        if (operation.equals(Optional.ofNullable(existing))) return;

        boolean confirmed = existing != null && operation.equals(stack.get(YCDataComponents.ADDRESS_BOOK_CONFIRM.get()));
        if (existing != null && !confirmed) {
            stack.set(YCDataComponents.ADDRESS_BOOK_CONFIRM.get(), operation);
            if (!level.isClientSide) player.displayClientMessage(confirmMessage(operation, slot), true);
            return;
        }

        setLocation(stack, slot, operation);
        stack.remove(YCDataComponents.ADDRESS_BOOK_CONFIRM.get());
        if (!level.isClientSide) {
            player.displayClientMessage(operation.isPresent()
                    ? Component.translatable("tooltip.yukkuric_bundle.address_book.saved", slot)
                    : Component.translatable("tooltip.yukkuric_bundle.address_book.cleared", slot), true);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    operation.isPresent() ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.PLAYERS, 1f, 1f);
        }
    }

    /** 待确认操作的提示文本 */
    private static Component confirmMessage(Optional<Location> operation, int slot) {
        if (operation.isEmpty()) {
            return Component.translatable("tooltip.yukkuric_bundle.address_book.confirm_clear", slot);
        }
        Location location = operation.get();
        BlockPos dest = location.target();
        return Component.translatable("tooltip.yukkuric_bundle.address_book.confirm",
                Component.translatable(location.dimension().location().toLanguageKey("dimension")),
                dest.getX(), dest.getY(), dest.getZ());
    }

    public static int rotateSlot(ItemStack stack, boolean increase) {
        int slot = Math.floorMod(getSelectedSlot(stack) + (increase ? 1 : -1), MAX_SLOTS);
        stack.set(YCDataComponents.ADDRESS_BOOK_SLOT.get(), slot);
        stack.remove(YCDataComponents.ADDRESS_BOOK_CONFIRM.get());

        var names = stack.getOrDefault(YCDataComponents.ADDRESS_BOOK_NAMES.get(),
                Collections.<String, Component>emptyMap());
        Component name = names.get(String.valueOf(slot));
        if (name != null) {
            stack.set(DataComponents.CUSTOM_NAME, name);
        } else {
            stack.remove(DataComponents.CUSTOM_NAME);
        }

        return slot;
    }

    /** shift+滚轮切换槽位并回显到动作栏 */
    @Override
    public void onShiftScroll(Player player, ItemStack stack, boolean increase) {
        int slot = rotateSlot(stack, increase);
        var text = Component.translatable("tooltip.yukkuric_bundle.address_book.slot", slot)
                .withStyle(ChatFormatting.GRAY);
        Component name = stack.get(DataComponents.CUSTOM_NAME);
        if (name != null) text.append(": ").append(name);
        player.displayClientMessage(text, true);
    }

    /**
     * 点选方块 + 法向量。传送目标为被点选方块沿法向量相邻的那一格。
     * blockState 为被点选方块的状态，供渲染使用；老记录没有该字段。
     */
    public record Location(ResourceKey<Level> dimension, BlockPos pos, Direction facing,
                           Optional<BlockState> blockState) {
        /** 方块被移除导致解析失败时回退为空，避免整个组件解析失败 */
        private static final Codec<Either<BlockState, Optional<BlockState>>> BLOCK_STATE_OR_EMPTY =
                Codec.<BlockState, Optional<BlockState>>either(BlockState.CODEC, Codec.unit(Optional.<BlockState>empty()));
        private static final Codec<Optional<BlockState>> LENIENT_BLOCK_STATE = BLOCK_STATE_OR_EMPTY.xmap(
                either -> either.map(Optional::of, empty -> empty),
                state -> state.isPresent() ? Either.left(state.get()) : Either.right(Optional.empty())
        );

        public static final Codec<Location> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Location::dimension),
                BlockPos.CODEC.fieldOf("pos").forGetter(Location::pos),
                Direction.CODEC.fieldOf("facing").forGetter(Location::facing),
                LENIENT_BLOCK_STATE.optionalFieldOf("block_state", Optional.empty()).forGetter(Location::blockState)
        ).apply(instance, Location::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, Location> STREAM_CODEC = StreamCodec.composite(
                ResourceKey.streamCodec(Registries.DIMENSION), Location::dimension,
                BlockPos.STREAM_CODEC, Location::pos,
                Direction.STREAM_CODEC, Location::facing,
                ByteBufCodecs.optional(ByteBufCodecs.idMapper(Block.BLOCK_STATE_REGISTRY)), Location::blockState,
                Location::new
        );

        public BlockPos target() {
            return this.pos.relative(this.facing);
        }
    }
}
