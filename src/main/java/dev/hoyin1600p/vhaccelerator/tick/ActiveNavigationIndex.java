package dev.hoyin1600p.vhaccelerator.tick;

import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArraySet;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Set;

/**
 * Tracked mobs that own at least one active navigation. Membership is keyed by mob
 * because a mob can swap navigations (Drowned) and {@code Mob.getNavigation()}
 * returns the vehicle's while mounted, so a mob may stay listed longer than needed
 * but is never dropped while one of its own navigations is still active.
 *
 * @param <M> mob type
 * @param <N> navigation type
 */
public final class ActiveNavigationIndex<M, N> {
    private final ReferenceOpenHashSet<M> tracked = new ReferenceOpenHashSet<>();
    private final Reference2ObjectOpenHashMap<M, ReferenceArraySet<N>> active =
            new Reference2ObjectOpenHashMap<>();

    public void track(M mob) {
        this.tracked.add(mob);
    }

    public void untrack(M mob) {
        this.tracked.remove(mob);
        this.active.remove(mob);
    }

    /** Returns whether the navigation is now held as active. */
    public boolean report(M mob, N navigation, boolean isActive) {
        if (!this.tracked.contains(mob)) {
            return false;
        }
        ReferenceArraySet<N> navigations = this.active.get(mob);
        if (isActive) {
            if (navigations == null) {
                navigations = new ReferenceArraySet<>(1);
                this.active.put(mob, navigations);
            }
            navigations.add(navigation);
        } else if (navigations != null && navigations.remove(navigation) && navigations.isEmpty()) {
            this.active.remove(mob);
        }
        return isActive;
    }

    public Set<M> activeMobs() {
        return this.active.keySet();
    }
}
