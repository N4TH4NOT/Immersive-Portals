package qouteall.imm_ptl.core.compat.mixin.iris;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.irisshaders.iris.samplers.VulkanHeapLayout;
import net.irisshaders.iris.vulkan.VulkanCommandBridge;
import net.irisshaders.iris.vulkan.VulkanSamplerHeap;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkDescriptorPoolCreateInfo;
import org.lwjgl.vulkan.VkDescriptorPoolSize;
import org.lwjgl.vulkan.VkDescriptorSetAllocateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisViewCounter;

import java.nio.LongBuffer;
import java.util.ArrayDeque;

/**
 * Iris has one descriptor set for each frame in flight. It contains the uniforms that are the same in the whole view.
 * The GPU reads the descriptor set when executing the commands, after the CPU has recorded all views of the frame.
 * If the views used the same descriptor set, all of them would be rendered with the uniforms of the last view.
 */
@Mixin(value = VulkanSamplerHeap.class, remap = false)
public class MixinIrisVulkanSamplerHeap {
    @Shadow
    @Final
    private VkDevice device;
    
    @Shadow
    @Final
    private VulkanHeapLayout layout;
    
    @Shadow
    private long setLayout;
    
    @Shadow
    private boolean closed;
    
    // the id of the view inside portal -> the descriptor set
    @Unique
    private final Long2ObjectOpenHashMap<VulkanSamplerHeap.Frame> ip_usedFrames = new Long2ObjectOpenHashMap<>();
    
    @Unique
    private final ArrayDeque<VulkanSamplerHeap.Frame> ip_availableFrames = new ArrayDeque<>();
    
    @Unique
    private final LongArrayList ip_descriptorPools = new LongArrayList();
    
    @Inject(method = "frame", at = @At("HEAD"), cancellable = true)
    private void onGetFrame(CallbackInfoReturnable<VulkanSamplerHeap.Frame> cir) {
        long viewId = IrisViewCounter.getCurrentViewId();
        if (viewId == 0) {
            return;
        }
        
        VulkanSamplerHeap.Frame frame = ip_usedFrames.get(viewId);
        if (frame == null) {
            frame = ip_availableFrames.pollFirst();
            if (frame == null) {
                frame = IEIrisVulkanDescriptorFrame.ip_create(
                    (VulkanSamplerHeap) (Object) this, ip_allocateDescriptorSet()
                );
            }
            ip_usedFrames.put(viewId, frame);
            
            VulkanSamplerHeap.Frame usedFrame = frame;
            VulkanCommandBridge.deleteWhenDone(() -> {
                ip_usedFrames.remove(viewId);
                ip_availableFrames.addLast(usedFrame);
            });
            
            ((IEIrisVulkanDescriptorFrame) (Object) frame).ip_begin(viewId);
        }
        
        cir.setReturnValue(frame);
    }
    
    // It has the same capacity as the descriptor sets that Iris creates in the constructor.
    @Unique
    private long ip_allocateDescriptorSet() {
        int[] typesAndCounts = {
            VK10.VK_DESCRIPTOR_TYPE_SAMPLER, layout.samplers(),
            VK10.VK_DESCRIPTOR_TYPE_SAMPLED_IMAGE, layout.images(),
            VK10.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, layout.buffers(),
            VK10.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, 15,
            // a count of 0 is not allowed
            VK10.VK_DESCRIPTOR_TYPE_STORAGE_IMAGE, Math.max(layout.storageImages(), 1)
        };
        
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkDescriptorPoolSize.Buffer sizes = VkDescriptorPoolSize.calloc(typesAndCounts.length / 2, stack);
            for (int i = 0; i < sizes.capacity(); i++) {
                sizes.get(i).type(typesAndCounts[i * 2]).descriptorCount(typesAndCounts[i * 2 + 1]);
            }
            
            LongBuffer handle = stack.mallocLong(1);
            ip_check(VK10.vkCreateDescriptorPool(
                device,
                VkDescriptorPoolCreateInfo.calloc(stack).sType$Default()
                    // UPDATE_AFTER_BIND
                    .flags(2).maxSets(1).pPoolSizes(sizes),
                null, handle
            ));
            long pool = handle.get(0);
            ip_descriptorPools.add(pool);
            
            ip_check(VK10.vkAllocateDescriptorSets(
                device,
                VkDescriptorSetAllocateInfo.calloc(stack).sType$Default()
                    .descriptorPool(pool).pSetLayouts(stack.longs(setLayout)),
                handle
            ));
            return handle.get(0);
        }
    }
    
    @Unique
    private static void ip_check(int result) {
        if (result != VK10.VK_SUCCESS) {
            throw new IllegalStateException(
                "Failed to create the descriptor set for the view inside portal. Vulkan error " + result
            );
        }
    }
    
    @Inject(method = "close", at = @At("HEAD"))
    private void onClose(CallbackInfo ci) {
        if (!closed) {
            for (long pool : ip_descriptorPools) {
                VK10.vkDestroyDescriptorPool(device, pool, null);
            }
            ip_descriptorPools.clear();
            ip_availableFrames.clear();
        }
    }
}
