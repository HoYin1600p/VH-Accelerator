package dev.hoyin1600p.vhaccelerator.compat.refinedstorage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

final class RsCraftingTaskPreserverTest {
    private static final class FakePattern {
        private final ResourceLocation factoryId;

        FakePattern(ResourceLocation factoryId) {
            this.factoryId = factoryId;
        }

        public ResourceLocation getCraftingTaskFactoryId() {
            return factoryId;
        }
    }

    private static final class FakeTask {
        private final UUID id;
        private final FakePattern pattern;
        private final String marker;
        private final boolean throwOnWrite;
        private final boolean omitGetId;

        FakeTask(UUID id, FakePattern pattern, String marker, boolean throwOnWrite, boolean omitGetId) {
            this.id = id;
            this.pattern = pattern;
            this.marker = marker;
            this.throwOnWrite = throwOnWrite;
            this.omitGetId = omitGetId;
        }

        public UUID getId() {
            return omitGetId ? null : id;
        }

        public FakePattern getPattern() {
            return pattern;
        }

        public CompoundTag writeToNbt(CompoundTag tag) {
            if (throwOnWrite) {
                throw new IllegalStateException("simulated serialization failure");
            }
            if (id != null) {
                tag.putUUID(RsCraftingTaskPreserver.NBT_TASK_ID, id);
            }
            tag.putString("Marker", marker);
            return tag;
        }
    }

    private static final class FakeCraftingManager {
        @SuppressWarnings("unused")
        private ListTag tasksToRead;
        @SuppressWarnings("unused")
        private final List<Object> tasksToAdd = new ArrayList<>();
    }

    @Test
    void preservesUnreadTasksToReadAndQueuedTasksToAddWithDefensiveCopy() {
        UUID activeId = UUID.randomUUID();
        UUID unreadId = UUID.randomUUID();
        UUID queuedId = UUID.randomUUID();

        FakeCraftingManager manager = new FakeCraftingManager();
        manager.tasksToRead = new ListTag();
        CompoundTag unreadEntry = taskEntry("refinedstorage:v6", unreadId, "unread");
        manager.tasksToRead.add(unreadEntry);

        manager.tasksToAdd.add(new FakeTask(
                queuedId,
                new FakePattern(new ResourceLocation("refinedstorage", "v6")),
                "queued",
                false,
                false
        ));

        CompoundTag saved = new CompoundTag();
        ListTag existing = new ListTag();
        existing.add(taskEntry("refinedstorage:v6", activeId, "active"));
        saved.put(RsCraftingTaskPreserver.NBT_TASKS, existing);

        RsCraftingTaskPreserver.appendPendingTasks(manager, saved);

        ListTag result = saved.getList(RsCraftingTaskPreserver.NBT_TASKS, Tag.TAG_COMPOUND);
        assertEquals(3, result.size());
        assertEquals(activeId, result.getCompound(0).getCompound(RsCraftingTaskPreserver.NBT_TASK_DATA).getUUID("Id"));
        assertEquals(unreadId, result.getCompound(1).getCompound(RsCraftingTaskPreserver.NBT_TASK_DATA).getUUID("Id"));
        assertEquals("refinedstorage:v6", result.getCompound(1).getString(RsCraftingTaskPreserver.NBT_TASK_TYPE));
        assertEquals(queuedId, result.getCompound(2).getCompound(RsCraftingTaskPreserver.NBT_TASK_DATA).getUUID("Id"));
        assertEquals("refinedstorage:v6", result.getCompound(2).getString(RsCraftingTaskPreserver.NBT_TASK_TYPE));
        assertEquals("queued", result.getCompound(2).getCompound(RsCraftingTaskPreserver.NBT_TASK_DATA).getString("Marker"));

        // Defensively copied so mutating saved NBT does not mutate live tasksToRead.
        assertNotSame(unreadEntry, result.getCompound(1));
        result.getCompound(1).putString("Mutated", "yes");
        assertFalse(unreadEntry.contains("Mutated"));
    }

    @Test
    void deduplicatesAcrossActiveUnreadAndQueuedTasks() {
        UUID activeId = UUID.randomUUID();
        UUID unreadId = UUID.randomUUID();
        UUID queuedId = UUID.randomUUID();
        FakePattern pattern = new FakePattern(new ResourceLocation("refinedstorage", "v6"));

        FakeCraftingManager manager = new FakeCraftingManager();
        manager.tasksToRead = new ListTag();
        manager.tasksToRead.add(taskEntry("refinedstorage:v6", activeId, "dup-active-in-unread"));
        manager.tasksToRead.add(taskEntry("refinedstorage:v6", unreadId, "unique-unread"));
        manager.tasksToRead.add(taskEntry("refinedstorage:v6", unreadId, "dup-unread"));

        manager.tasksToAdd.add(new FakeTask(activeId, pattern, "dup-active-in-queued", false, false));
        manager.tasksToAdd.add(new FakeTask(unreadId, pattern, "dup-unread-in-queued", false, false));
        manager.tasksToAdd.add(new FakeTask(queuedId, pattern, "first-queued", false, false));
        manager.tasksToAdd.add(new FakeTask(queuedId, pattern, "dup-queued", false, false));
        manager.tasksToAdd.add(new FakeTask(queuedId, pattern, "dup-queued-via-nbt-id", false, true));

        CompoundTag saved = new CompoundTag();
        ListTag existing = new ListTag();
        existing.add(taskEntry("refinedstorage:v6", activeId, "active"));
        saved.put(RsCraftingTaskPreserver.NBT_TASKS, existing);

        RsCraftingTaskPreserver.appendPendingTasks(manager, saved);

        ListTag result = saved.getList(RsCraftingTaskPreserver.NBT_TASKS, Tag.TAG_COMPOUND);
        assertEquals(3, result.size());
        assertEquals("active", result.getCompound(0).getCompound("Task").getString("Marker"));
        assertEquals("unique-unread", result.getCompound(1).getCompound("Task").getString("Marker"));
        assertEquals("first-queued", result.getCompound(2).getCompound("Task").getString("Marker"));
    }

    @Test
    void handlesEmptyNullMissingTasksKeyAndBrokenTasksGracefully() {
        // Null inputs are safe no-ops.
        RsCraftingTaskPreserver.appendPendingTasks(null, new CompoundTag());
        RsCraftingTaskPreserver.appendPendingTasks(new FakeCraftingManager(), null);

        // Empty manager leaves tag untouched.
        CompoundTag untouched = new CompoundTag();
        RsCraftingTaskPreserver.appendPendingTasks(new FakeCraftingManager(), untouched);
        assertFalse(untouched.contains(RsCraftingTaskPreserver.NBT_TASKS));

        // Missing Tasks key gets created when pending tasks exist; broken entries are skipped safely.
        UUID healthyId = UUID.randomUUID();
        FakePattern pattern = new FakePattern(new ResourceLocation("refinedstorage", "v6"));
        FakeCraftingManager manager = new FakeCraftingManager();
        manager.tasksToRead = new ListTag();
        manager.tasksToRead.add(StringTag.valueOf("not-a-compound"));

        manager.tasksToAdd.add(null);
        manager.tasksToAdd.add(new FakeTask(UUID.randomUUID(), null, "null-pattern", false, false));
        manager.tasksToAdd.add(new FakeTask(UUID.randomUUID(), new FakePattern(null), "null-factory", false, false));
        manager.tasksToAdd.add(new FakeTask(UUID.randomUUID(), pattern, "throws", true, false));
        manager.tasksToAdd.add(new FakeTask(healthyId, pattern, "healthy", false, false));

        CompoundTag freshTag = new CompoundTag();
        RsCraftingTaskPreserver.appendPendingTasks(manager, freshTag);

        assertTrue(freshTag.contains(RsCraftingTaskPreserver.NBT_TASKS, Tag.TAG_LIST));
        ListTag result = freshTag.getList(RsCraftingTaskPreserver.NBT_TASKS, Tag.TAG_COMPOUND);
        assertEquals(1, result.size());
        assertEquals(healthyId, result.getCompound(0).getCompound("Task").getUUID("Id"));
    }

    private static CompoundTag taskEntry(String type, UUID id, String marker) {
        CompoundTag taskData = new CompoundTag();
        taskData.putUUID(RsCraftingTaskPreserver.NBT_TASK_ID, id);
        taskData.putString("Marker", marker);
        CompoundTag entry = new CompoundTag();
        entry.putString(RsCraftingTaskPreserver.NBT_TASK_TYPE, type);
        entry.put(RsCraftingTaskPreserver.NBT_TASK_DATA, taskData);
        return entry;
    }
}
