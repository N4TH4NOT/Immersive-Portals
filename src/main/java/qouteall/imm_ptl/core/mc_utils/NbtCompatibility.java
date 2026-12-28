package qouteall.imm_ptl.core.mc_utils;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.stream.Stream;

/**
 * Vanilla entities use {@link ValueInput} and {@link ValueOutput} instead of {@link CompoundTag}.
 * The portals still use {@link CompoundTag}, so the format of the saved portals does not change.
 */
public class NbtCompatibility {
    // the exact version of the old data is unknown.
    // applying the changes of more versions than necessary does not affect the result
    private static final int DATA_VERSION_OF_1_20_1 = 3465;
    
    /**
     * Reads or writes all the fields of a {@link ValueInput} or {@link ValueOutput} as one tag.
     */
    public static final MapCodec<CompoundTag> ROOT = new MapCodec<>() {
        @Override
        public <T> Stream<T> keys(DynamicOps<T> ops) {
            return Stream.empty();
        }
        
        @Override
        public <T> DataResult<CompoundTag> decode(DynamicOps<T> ops, MapLike<T> input) {
            CompoundTag tag = new CompoundTag();
            input.entries().forEach(entry -> {
                ops.getStringValue(entry.getFirst()).result().ifPresent(key -> {
                    tag.put(key, ops.convertTo(NbtOps.INSTANCE, entry.getSecond()));
                });
            });
            return DataResult.success(tag);
        }
        
        @Override
        public <T> RecordBuilder<T> encode(
            CompoundTag input, DynamicOps<T> ops, RecordBuilder<T> prefix
        ) {
            input.forEach((key, value) -> {
                prefix.add(key, NbtOps.INSTANCE.convertTo(ops, value));
            });
            return prefix;
        }
    };
    
    /**
     * The format of block state tags was changed after 1.21.
     * Minecraft does not upgrade the block states in the data of the portals.
     */
    public static BlockState readBlockState(HolderGetter<Block> blocks, CompoundTag tag) {
        if (tag.contains("Name")) {
            tag = (CompoundTag) DataFixers.getDataFixer().update(
                References.BLOCK_STATE,
                new Dynamic<Tag>(NbtOps.INSTANCE, tag),
                DATA_VERSION_OF_1_20_1,
                SharedConstants.getCurrentVersion().dataVersion().version()
            ).getValue();
        }
        return NbtUtils.readBlockState(blocks, tag);
    }
    
    public static CompoundTag save(Entity entity) {
        TagValueOutput output = TagValueOutput.createWithContext(
            ProblemReporter.DISCARDING, entity.registryAccess()
        );
        entity.saveWithoutId(output);
        return output.buildResult();
    }
    
    public static void load(Entity entity, CompoundTag tag) {
        entity.load(TagValueInput.create(
            ProblemReporter.DISCARDING, entity.registryAccess(), tag
        ));
    }
}
