package dev.hoyin1600p.vhaccelerator.advancement;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class VisibilityWorklistTest {
    private static final class Node {
        final Node parent;
        final List<Node> children = new ArrayList<>();
        final boolean shown;

        Node(Node parent, boolean shown) {
            this.parent = parent;
            this.shown = shown;
            if (parent != null) {
                parent.children.add(this);
            }
        }
    }

    /** Mirrors the shape of vanilla's recursion and the mixin's interception of it. */
    private static final class Tree {
        final Set<Node> visible = new HashSet<>();
        VisibilityWorklist<Node> pass;
        int evaluations;

        void ensureVisibility(Node node) {
            if (pass != null && !pass.claim(node)) {
                pass.offer(node);
                return;
            }
            evaluations++;
            boolean changed = node.shown ? visible.add(node) : visible.remove(node);
            if (changed && node.parent != null) {
                ensureVisibility(node.parent);
            }
            node.children.forEach(this::ensureVisibility);
        }
    }

    @Test
    void reachesTheSameStateEvaluatingEachNodeOnce() {
        List<Node> nodes = new ArrayList<>();
        nodes.add(new Node(null, true));
        for (int i = 1; i < 200; i++) {
            nodes.add(new Node(nodes.get((i - 1) / 2), i % 3 != 0));
        }
        List<Node> completed = List.of(nodes.get(150), nodes.get(3), nodes.get(0));

        Tree recursive = new Tree();
        completed.forEach(recursive::ensureVisibility);

        Tree queued = new Tree();
        queued.pass = new VisibilityWorklist<>();
        completed.forEach(queued::ensureVisibility);
        for (Node next = queued.pass.poll(); next != null; next = queued.pass.poll()) {
            queued.ensureVisibility(next);
        }

        assertEquals(recursive.visible, queued.visible);
        assertEquals(nodes.size(), queued.evaluations);
    }
}
