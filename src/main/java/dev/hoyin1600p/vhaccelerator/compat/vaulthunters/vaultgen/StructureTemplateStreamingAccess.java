package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import java.io.IOException;

/**
 * Duck interface added to Vault Hunters {@code StructureTemplate} when
 * {@code compatibility.optimizeVaultStreamingNbtLoad} is enabled.
 *
 * <p>Allows both {@code StructureTemplate.initializeIfNot()} and
 * {@code StructureTemplatePrefetchMixin} to invoke the streaming binary {@code .nbt} decoder
 * cleanly while still allowing either feature to be toggled off independently.</p>
 */
public interface StructureTemplateStreamingAccess {
    /**
     * Attempts to decode {@code templatePath} directly into this template without building
     * intermediate per-block {@code CompoundTag}/{@code ListTag} trees.
     *
     * @return {@code true} if the template was completely populated; {@code false} if an
     *     unexpected NBT layout was encountered and the caller should fall back to vanilla
     *     {@code NbtIo.readCompressed} + {@code deserializeNBT}.
     */
    boolean vha$loadStreamingFromDisk(String templatePath) throws IOException;

    /**
     * Attempts to decode pre-read compressed {@code .nbt} bytes directly into this template without
     * building intermediate per-block {@code CompoundTag}/{@code ListTag} trees.
     */
    boolean vha$loadStreamingFromBytes(String templatePath, byte[] compressedBytes) throws IOException;
}
