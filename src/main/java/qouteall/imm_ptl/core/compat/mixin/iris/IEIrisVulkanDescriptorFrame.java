package qouteall.imm_ptl.core.compat.mixin.iris;

import net.irisshaders.iris.vulkan.VulkanSamplerHeap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = VulkanSamplerHeap.Frame.class, remap = false)
public interface IEIrisVulkanDescriptorFrame {
    @Invoker("<init>")
    static VulkanSamplerHeap.Frame ip_create(VulkanSamplerHeap heap, long descriptorSet) {
        throw new AssertionError();
    }
    
    /**
     * @param submission If it's different to the last time, the descriptors that are the same
     *                   for all shader programs will be written.
     */
    @Invoker("begin")
    void ip_begin(long submission);
}
