package io.github.genichimaruo.singulo.platform;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** NeoForge holder expressions scoped to a component ingredient's items field. */
final class ComponentItemSet extends HolderSet.ListBacked<Item> {
    private enum Operation implements StringRepresentable {
        ANY, AND, OR, NOT;

        @Override public String getSerializedName() { return "neoforge:" + name().toLowerCase(Locale.ROOT); }
    }

    static final Codec<HolderSet<Item>> CODEC = Codec.recursive("Singulo component items", ComponentItemSet::codec);
    private final Operation operation;
    private final List<HolderSet<Item>> operands;

    private ComponentItemSet(Operation operation, List<HolderSet<Item>> operands) {
        this.operation = operation;
        this.operands = operands;
    }

    private static Codec<HolderSet<Item>> codec(Codec<HolderSet<Item>> child) {
        Codec<ComponentItemSet> expression = StringRepresentable.fromEnum(Operation::values)
                .dispatch("type", set -> set.operation, op -> switch (op) {
                    case ANY -> MapCodec.unit(new ComponentItemSet(op, List.of()));
                    case NOT -> child.fieldOf("value").xmap(value -> new ComponentItemSet(op, List.of(value)),
                            set -> set.operands.getFirst());
                    case AND, OR -> child.listOf().fieldOf("values").xmap(values -> new ComponentItemSet(op, values),
                            set -> set.operands);
                });
        return Codec.either(RegistryCodecs.homogeneousList(Registries.ITEM), expression)
                .xmap(value -> value.map(plain -> plain, set -> set),
                        value -> value instanceof ComponentItemSet set ? Either.right(set) : Either.left(value));
    }

    @Override public boolean contains(Holder<Item> item) {
        return switch (operation) {
            case ANY -> true;
            case AND -> !operands.isEmpty() && operands.stream().allMatch(set -> set.contains(item));
            case OR -> operands.stream().anyMatch(set -> set.contains(item));
            case NOT -> !operands.getFirst().contains(item);
        };
    }

    // Keep named children until tags are bound. Vanilla sync uses the resolved list, including an empty result.
    @Override protected List<Holder<Item>> contents() {
        return switch (operation) {
            case AND -> operands.isEmpty() ? List.of() : operands.getFirst().stream().filter(this::contains).distinct().toList();
            case OR -> operands.stream().flatMap(HolderSet::stream).distinct().toList();
            case ANY, NOT -> BuiltInRegistries.ITEM.holders().filter(item -> item.value() != Items.AIR && contains(item))
                    .<Holder<Item>>map(item -> item).toList();
        };
    }

    @Override public Optional<TagKey<Item>> unwrapKey() { return Optional.empty(); }
    @Override public Either<TagKey<Item>, List<Holder<Item>>> unwrap() { return Either.right(contents()); }
}
