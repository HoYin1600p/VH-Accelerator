package dev.hoyin1600p.vhaccelerator.worldgen;

import java.util.Arrays;
import net.minecraft.world.phys.AABB;

/**
 * Spatial octree representing the exact remaining free volume
 * {@code Boundary \ Union(OccupiedBoxes)} for Minecraft's {@code JigsawPlacement},
 * replacing vanilla's O(N^3) {@code VoxelShape} boolean-difference carving with O(log N)
 * primitive double AABB intersection tests.
 *
 * <p>Boxes are stored in flat primitive {@code double[6 * n]} arrays per node. Boxes that
 * straddle child octant boundaries stay in the parent node so each box is stored at most
 * once with zero duplication.
 */
public final class BoxOctree {
    private static final int SUBDIVIDE_THRESHOLD = 8;
    private static final int MAX_DEPTH = 6;
    private static final double MIN_NODE_SPAN = 4.0;
    private static final double UNBOUNDED_ROOT_HALF_EXTENT = 512.0;

    private final boolean unbounded;
    private final double boundMinX;
    private final double boundMinY;
    private final double boundMinZ;
    private final double boundMaxX;
    private final double boundMaxY;
    private final double boundMaxZ;
    private final Node root;

    public BoxOctree(AABB boundary) {
        this.unbounded = false;
        this.boundMinX = boundary.minX;
        this.boundMinY = boundary.minY;
        this.boundMinZ = boundary.minZ;
        this.boundMaxX = boundary.maxX;
        this.boundMaxY = boundary.maxY;
        this.boundMaxZ = boundary.maxZ;
        this.root = new Node(
                boundary.minX,
                boundary.minY,
                boundary.minZ,
                boundary.maxX,
                boundary.maxY,
                boundary.maxZ,
                0
        );
    }

    private BoxOctree() {
        this.unbounded = true;
        this.boundMinX = Double.NEGATIVE_INFINITY;
        this.boundMinY = Double.NEGATIVE_INFINITY;
        this.boundMinZ = Double.NEGATIVE_INFINITY;
        this.boundMaxX = Double.POSITIVE_INFINITY;
        this.boundMaxY = Double.POSITIVE_INFINITY;
        this.boundMaxZ = Double.POSITIVE_INFINITY;
        this.root = new Node(
                -UNBOUNDED_ROOT_HALF_EXTENT,
                -UNBOUNDED_ROOT_HALF_EXTENT,
                -UNBOUNDED_ROOT_HALF_EXTENT,
                UNBOUNDED_ROOT_HALF_EXTENT,
                UNBOUNDED_ROOT_HALF_EXTENT,
                UNBOUNDED_ROOT_HALF_EXTENT,
                0
        );
    }

    public static BoxOctree unbounded() {
        return new BoxOctree();
    }

    public void addBox(AABB box) {
        double x0 = box.minX;
        double y0 = box.minY;
        double z0 = box.minZ;
        double x1 = box.maxX;
        double y1 = box.maxY;
        double z1 = box.maxZ;
        if (x0 >= x1 || y0 >= y1 || z0 >= z1) {
            return;
        }
        this.root.insert(x0, y0, z0, x1, y1, z1);
    }

    /**
     * Exact equivalent of
     * {@code Shapes.joinIsNotEmpty(freeShape, Shapes.create(candidate), BooleanOp.ONLY_SECOND)}:
     * returns {@code true} iff any positive-volume part of {@code candidate} lies outside
     * the outer boundary OR strictly overlaps any previously added occupied box.
     */
    public boolean isOutsideOrIntersects(AABB candidate) {
        double x0 = candidate.minX;
        double y0 = candidate.minY;
        double z0 = candidate.minZ;
        double x1 = candidate.maxX;
        double y1 = candidate.maxY;
        double z1 = candidate.maxZ;
        if (x0 >= x1 || y0 >= y1 || z0 >= z1) {
            return false;
        }
        if (!this.unbounded) {
            if (x0 < this.boundMinX || y0 < this.boundMinY || z0 < this.boundMinZ
                    || x1 > this.boundMaxX || y1 > this.boundMaxY || z1 > this.boundMaxZ) {
                return true;
            }
        }
        return this.root.intersects(x0, y0, z0, x1, y1, z1, this.unbounded);
    }

    private static final class Node {
        final double minX, minY, minZ;
        final double maxX, maxY, maxZ;
        final double midX, midY, midZ;
        final int depth;

        double[] boxes = new double[6 * 4];
        int count;
        Node[] children;

        Node(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, int depth) {
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
            this.midX = 0.5 * (minX + maxX);
            this.midY = 0.5 * (minY + maxY);
            this.midZ = 0.5 * (minZ + maxZ);
            this.depth = depth;
        }

        void insert(double x0, double y0, double z0, double x1, double y1, double z1) {
            if (this.children != null) {
                int octant = fitSingleOctant(x0, y0, z0, x1, y1, z1);
                if (octant >= 0) {
                    getOrCreateChild(octant).insert(x0, y0, z0, x1, y1, z1);
                    return;
                }
            }
            appendBox(x0, y0, z0, x1, y1, z1);
            if (this.children == null
                    && this.count > SUBDIVIDE_THRESHOLD
                    && this.depth < MAX_DEPTH
                    && (this.maxX - this.minX) > MIN_NODE_SPAN
                    && (this.maxY - this.minY) > MIN_NODE_SPAN
                    && (this.maxZ - this.minZ) > MIN_NODE_SPAN) {
                subdivide();
            }
        }

        boolean intersects(
                double x0,
                double y0,
                double z0,
                double x1,
                double y1,
                double z1,
                boolean skipSelfBounds
        ) {
            if (!skipSelfBounds) {
                if (x1 <= this.minX || x0 >= this.maxX
                        || y1 <= this.minY || y0 >= this.maxY
                        || z1 <= this.minZ || z0 >= this.maxZ) {
                    return false;
                }
            }
            double[] arr = this.boxes;
            int limit = this.count * 6;
            for (int i = 0; i < limit; i += 6) {
                if (x0 < arr[i + 3] && x1 > arr[i]
                        && y0 < arr[i + 4] && y1 > arr[i + 1]
                        && z0 < arr[i + 5] && z1 > arr[i + 2]) {
                    return true;
                }
            }
            Node[] kids = this.children;
            if (kids == null) {
                return false;
            }
            int xMask = (x0 < this.midX ? 1 : 0) | (x1 > this.midX ? 2 : 0);
            int yMask = (y0 < this.midY ? 1 : 0) | (y1 > this.midY ? 2 : 0);
            int zMask = (z0 < this.midZ ? 1 : 0) | (z1 > this.midZ ? 2 : 0);
            for (int xi = 0; xi < 2; xi++) {
                if ((xMask & (1 << xi)) == 0) {
                    continue;
                }
                for (int yi = 0; yi < 2; yi++) {
                    if ((yMask & (1 << yi)) == 0) {
                        continue;
                    }
                    for (int zi = 0; zi < 2; zi++) {
                        if ((zMask & (1 << zi)) == 0) {
                            continue;
                        }
                        Node child = kids[(xi << 2) | (yi << 1) | zi];
                        if (child != null && child.intersects(x0, y0, z0, x1, y1, z1, false)) {
                            return true;
                        }
                    }
                }
            }
            return false;
        }

        private void appendBox(double x0, double y0, double z0, double x1, double y1, double z1) {
            int offset = this.count * 6;
            if (offset + 6 > this.boxes.length) {
                this.boxes = Arrays.copyOf(this.boxes, this.boxes.length * 2);
            }
            this.boxes[offset] = x0;
            this.boxes[offset + 1] = y0;
            this.boxes[offset + 2] = z0;
            this.boxes[offset + 3] = x1;
            this.boxes[offset + 4] = y1;
            this.boxes[offset + 5] = z1;
            this.count++;
        }

        private void subdivide() {
            this.children = new Node[8];
            int oldCount = this.count;
            this.count = 0;
            double[] arr = this.boxes;
            for (int i = 0; i < oldCount; i++) {
                int off = i * 6;
                double x0 = arr[off];
                double y0 = arr[off + 1];
                double z0 = arr[off + 2];
                double x1 = arr[off + 3];
                double y1 = arr[off + 4];
                double z1 = arr[off + 5];
                int octant = fitSingleOctant(x0, y0, z0, x1, y1, z1);
                if (octant >= 0) {
                    getOrCreateChild(octant).insert(x0, y0, z0, x1, y1, z1);
                } else {
                    int dst = this.count * 6;
                    if (dst != off) {
                        arr[dst] = x0;
                        arr[dst + 1] = y0;
                        arr[dst + 2] = z0;
                        arr[dst + 3] = x1;
                        arr[dst + 4] = y1;
                        arr[dst + 5] = z1;
                    }
                    this.count++;
                }
            }
        }

        private int fitSingleOctant(double x0, double y0, double z0, double x1, double y1, double z1) {
            if (x0 < this.minX || x1 > this.maxX
                    || y0 < this.minY || y1 > this.maxY
                    || z0 < this.minZ || z1 > this.maxZ) {
                return -1;
            }
            int xi;
            if (x1 <= this.midX) {
                xi = 0;
            } else if (x0 >= this.midX) {
                xi = 1;
            } else {
                return -1;
            }
            int yi;
            if (y1 <= this.midY) {
                yi = 0;
            } else if (y0 >= this.midY) {
                yi = 1;
            } else {
                return -1;
            }
            int zi;
            if (z1 <= this.midZ) {
                zi = 0;
            } else if (z0 >= this.midZ) {
                zi = 1;
            } else {
                return -1;
            }
            return (xi << 2) | (yi << 1) | zi;
        }

        private Node getOrCreateChild(int octant) {
            Node child = this.children[octant];
            if (child == null) {
                double cMinX = (octant & 4) == 0 ? this.minX : this.midX;
                double cMaxX = (octant & 4) == 0 ? this.midX : this.maxX;
                double cMinY = (octant & 2) == 0 ? this.minY : this.midY;
                double cMaxY = (octant & 2) == 0 ? this.midY : this.maxY;
                double cMinZ = (octant & 1) == 0 ? this.minZ : this.midZ;
                double cMaxZ = (octant & 1) == 0 ? this.midZ : this.maxZ;
                child = new Node(cMinX, cMinY, cMinZ, cMaxX, cMaxY, cMaxZ, this.depth + 1);
                this.children[octant] = child;
            }
            return child;
        }
    }
}
