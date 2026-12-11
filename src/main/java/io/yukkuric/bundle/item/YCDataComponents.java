package io.yukkuric.bundle.item;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static io.yukkuric.bundle.YukkuriCBundleMod.MOD_ID;

public class YCDataComponents {
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MOD_ID);

    /** 槽位编号 -> 记录的位置 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Map<String, AddressBook.Location>>> ADDRESS_BOOK_LOCATIONS =
            DATA_COMPONENTS.registerComponentType("address_book_locations", builder -> builder
                    .persistent(Codec.unboundedMap(Codec.STRING, AddressBook.Location.CODEC))
                    .networkSynchronized(ByteBufCodecs.map(
                            HashMap::newHashMap,
                            ByteBufCodecs.STRING_UTF8,
                            AddressBook.Location.STREAM_CODEC
                    )));

    /** 当前选中的槽位，shift+滚轮轮换 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> ADDRESS_BOOK_SLOT =
            DATA_COMPONENTS.registerComponentType("address_book_slot", builder -> builder
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT));

    /** 待确认的操作：无组件=没有待确认操作，空值=待确认清除，有值=待确认写入；切槽位或传送后重置 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Optional<AddressBook.Location>>> ADDRESS_BOOK_CONFIRM =
            DATA_COMPONENTS.registerComponentType("address_book_confirm", builder -> builder
                    .persistent(AddressBook.Location.CODEC.optionalFieldOf("location").codec())
                    .networkSynchronized(ByteBufCodecs.optional(AddressBook.Location.STREAM_CODEC)));

    /** 槽位编号 -> 该槽位对应的物品名称 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Map<String, Component>>> ADDRESS_BOOK_NAMES =
            DATA_COMPONENTS.registerComponentType("address_book_names", builder -> builder
                    .persistent(Codec.unboundedMap(Codec.STRING, ComponentSerialization.CODEC))
                    .networkSynchronized(ByteBufCodecs.map(
                            HashMap::newHashMap,
                            ByteBufCodecs.STRING_UTF8,
                            ComponentSerialization.STREAM_CODEC
                    )));

    public static void register(IEventBus bus) {
        DATA_COMPONENTS.register(bus);
    }
}
