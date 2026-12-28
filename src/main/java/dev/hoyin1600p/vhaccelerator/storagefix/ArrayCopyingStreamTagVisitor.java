package dev.hoyin1600p.vhaccelerator.storagefix;

import net.minecraft.nbt.StreamTagVisitor;
import net.minecraft.nbt.TagType;

/**
 * Forwards {@link StreamTagVisitor} callbacks while cloning mutable primitive
 * array payloads so visitors reading pending-write tags cannot mutate queued
 * save data in place.
 */
final class ArrayCopyingStreamTagVisitor implements StreamTagVisitor {
    private final StreamTagVisitor delegate;

    ArrayCopyingStreamTagVisitor(StreamTagVisitor delegate) {
        this.delegate = delegate;
    }

    @Override
    public ValueResult visitEnd() {
        return this.delegate.visitEnd();
    }

    @Override
    public ValueResult visit(String value) {
        return this.delegate.visit(value);
    }

    @Override
    public ValueResult visit(byte value) {
        return this.delegate.visit(value);
    }

    @Override
    public ValueResult visit(short value) {
        return this.delegate.visit(value);
    }

    @Override
    public ValueResult visit(int value) {
        return this.delegate.visit(value);
    }

    @Override
    public ValueResult visit(long value) {
        return this.delegate.visit(value);
    }

    @Override
    public ValueResult visit(float value) {
        return this.delegate.visit(value);
    }

    @Override
    public ValueResult visit(double value) {
        return this.delegate.visit(value);
    }

    @Override
    public ValueResult visit(byte[] value) {
        return this.delegate.visit(value == null ? null : value.clone());
    }

    @Override
    public ValueResult visit(int[] value) {
        return this.delegate.visit(value == null ? null : value.clone());
    }

    @Override
    public ValueResult visit(long[] value) {
        return this.delegate.visit(value == null ? null : value.clone());
    }

    @Override
    public ValueResult visitList(TagType<?> type, int size) {
        return this.delegate.visitList(type, size);
    }

    @Override
    public EntryResult visitEntry(TagType<?> type) {
        return this.delegate.visitEntry(type);
    }

    @Override
    public EntryResult visitEntry(TagType<?> type, String id) {
        return this.delegate.visitEntry(type, id);
    }

    @Override
    public EntryResult visitElement(TagType<?> type, int index) {
        return this.delegate.visitElement(type, index);
    }

    @Override
    public ValueResult visitContainerEnd() {
        return this.delegate.visitContainerEnd();
    }

    @Override
    public ValueResult visitRootEntry(TagType<?> type) {
        return this.delegate.visitRootEntry(type);
    }
}
