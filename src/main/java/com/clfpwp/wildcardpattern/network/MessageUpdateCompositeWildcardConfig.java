package com.clfpwp.wildcardpattern.network;

import java.io.IOException;

import com.clfpwp.wildcardpattern.ModItems;
import com.clfpwp.wildcardpattern.compat.FixedFluidSupport;
import com.clfpwp.wildcardpattern.crafting.CompositeWildcardPatternGenerator;
import com.clfpwp.wildcardpattern.crafting.CompositeRecipeExclusions;
import com.clfpwp.wildcardpattern.item.CompositeWildcardPatternState;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;

public class MessageUpdateCompositeWildcardConfig implements IMessage {

    private int slot;
    private NBTTagCompound config;

    public MessageUpdateCompositeWildcardConfig() {}

    public MessageUpdateCompositeWildcardConfig(int slot, NBTTagCompound config) {
        this.slot = slot;
        this.config = config;
    }

    @Override
    public void fromBytes(ByteBuf buffer) {
        this.slot = buffer.readInt();
        this.config = ByteBufUtils.readTag(buffer);
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        buffer.writeInt(this.slot);
        ByteBufUtils.writeTag(buffer, this.config);
    }

    static ItemStack prepareUpdate(ItemStack stack, NBTTagCompound config) {
        if (stack == null || config == null || !fitsMessage(config)) return null;
        ItemStack payload = stack.copy();
        payload.setTagCompound((NBTTagCompound) config.copy());
        if (!CompositeWildcardPatternState.isCurrentConfiguration(payload)) return null;
        ItemStack updated = stack.copy();
        CompositeWildcardPatternGenerator.markAsCompositeWildcard(updated);
        CompositeWildcardPatternState.applyConfig(updated, config);
        if (!CompositeWildcardPatternState.isCurrentConfiguration(updated)
            || CompositeWildcardPatternState.hasInvalidFixedFluidInputs(updated)
            || !FixedFluidSupport.areValidInputs(CompositeWildcardPatternState.getFixedInputs(updated))) return null;
        boolean fluidInput = CompositeWildcardPatternState.hasMoltenInput(updated);
        boolean fluidOutput = CompositeWildcardPatternState.hasMoltenOutput(updated);
        if (fluidInput && !CompositeWildcardPatternState.getMoltenInput(updated).isValid()
            || fluidOutput && !CompositeWildcardPatternState.getMoltenOutput(updated).isValid()
            || fluidInput && fluidOutput) return null;
        // Counts and exact exclusions are authoritative on the server for both directions.
        CompositeWildcardPatternState.setExpandedPatternCount(updated,
            CompositeWildcardPatternGenerator.countPreviewPatterns(updated));
        return updated;
    }

    public static boolean fitsMessage(NBTTagCompound config) {
        if (config == null || !CompositeRecipeExclusions.validateSize(config)) return false;
        try {
            // Forge 1.7.10 writes the compressed length as a signed short.
            byte[] bytes = CompressedStreamTools.compress(config);
            if (bytes.length > Short.MAX_VALUE) return false;
            // Match the actual receiver's allocation budget, not just serialized byte count.
            CompressedStreamTools.func_152457_a(bytes, new NBTSizeTracker(2 * 1024 * 1024));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    public static class Handler implements IMessageHandler<MessageUpdateCompositeWildcardConfig, IMessage> {

        @Override
        public IMessage onMessage(MessageUpdateCompositeWildcardConfig message, MessageContext context) {
            EntityPlayerMP player = context.getServerHandler().playerEntity;
            if (message.slot < 0 || message.slot >= player.inventory.mainInventory.length) {
                return null;
            }

            ItemStack stack = player.inventory.getStackInSlot(message.slot);
            if (stack == null || stack.getItem() != ModItems.compositeWildcardPattern) {
                return null;
            }

            ItemStack updated = prepareUpdate(stack, message.config);
            if (updated == null) return null;
            stack.setTagCompound(updated.getTagCompound());
            player.inventory.markDirty();
            return null;
        }
    }
}
