package dev.features.characters;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import dev.boot.Ruhtles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * A downloaded character: its mesh skinned to the six parts of the player and its textures, read from the zip
 * that tools/characters/convert.py writes.
 * <p>
 * The mesh is in model units (pixels / 16) of the player model: Y down, the feet at 1.5, the front towards -Z, the
 * left side on +X. Every vertex follows one or two parts, the first with {@link #share} of the weight.
 */
public final class CharacterPack {
    public static final int HEAD = 0, BODY = 1, RIGHT_ARM = 2, LEFT_ARM = 3, RIGHT_LEG = 4, LEFT_LEG = 5;
    /** The lower halves of the limbs (version 2): they bend at the elbow and the knee. */
    public static final int RIGHT_FOREARM = 6, LEFT_FOREARM = 7, RIGHT_SHIN = 8, LEFT_SHIN = 9;
    public static final int PARTS = 10;
    public static final int OPAQUE = 0, CUTOUT = 1, TRANSLUCENT = 2;
    private static final int MAX_PIECES = 12;
    private static final int MIN_PIECE_TRIANGLES = 24;
    private static final float MIN_PIECE_SHARE = 0.01f;

    /** Where a part turns, in model units: the neck for the head, the shoulders, the hips, the elbows, the knees. */
    public final float[][] joints = new float[PARTS][3];
    public final Map<String, Attachment> attachments = new HashMap<>();
    public final List<Chunk> chunks = new ArrayList<>();
    public final float[] positions;
    public final float[] normals;
    public final float[] uvs;
    public final byte[] partA;
    public final byte[] partB;
    public final float[] share;
    public final int[] indices;
    /**
     * Triangles (as indices) that hang on one arm only, for the arm in first person: [right, left][chunk].
     */
    public final int[][][] armIndices = new int[2][][];
    public final List<Piece> pieces = new ArrayList<>();
    public final int[] chunkPieces;

    /**
     * Bones that swing (version 3): hair, skirts, coat tails, ribbons. Parents come before their children; a bone
     * without a parent hangs on {@code part}. Head and tail at rest, in model units.
     */
    public record SpringBone(String name, int parent, int part, float[] head, float[] tail) {
    }

    public final SpringBone[] springs;
    /** Four spring bones per vertex (0xFF for none) and the share of the whole vertex each carries. */
    public final byte @Nullable [] springIndex;
    public final float @Nullable [] springWeight;

    /** The simulation of the spring bones per entity (friends can share a pack), made the first time it is drawn. */
    final Map<Integer, SpringBones> physics = new HashMap<>();
    /** The hair sway of packs without spring bones, per entity. */
    final Map<Integer, HairSway> sway = new HashMap<>();
    final Map<Integer, SoftBody> soft = new HashMap<>();
    /** The outline the arms rest on, made the first time the pack is posed. */
    @Nullable ArmCollision arms;

    private final String id;
    private final Map<String, NativeImage> images = new HashMap<>();
    private final Map<String, Identifier> textures = new HashMap<>();

    /**
     * Where a cosmetic or an item goes on the character: a point of the vanilla part ({@code point}, in pixels of
     * the part) is put at {@code offset} from the joint, everything around it scaled by {@code scale}.
     */
    public record Attachment(int part, float ox, float oy, float oz, float scale, float px, float py, float pz) {
    }

    /** Triangles of one texture: indices [start, start + count). */
    public record Chunk(String texture, int mode, int start, int count) {
    }

    public record Piece(int chunk, String key, int start, int count) {
    }

    private CharacterPack(String id, DataInputStream in) throws IOException {
        this.id = id;
        byte[] magic = in.readNBytes(4);
        if (magic.length != 4 || magic[0] != 'R' || magic[1] != 'C' || magic[2] != 'H' || magic[3] != 'R') throw new IOException("not a character model");
        int version = in.readInt();
        if (version < 1 || version > 3) throw new IOException("character model version " + version + " is not supported");
        int parts = in.readInt();
        for (int p = 0; p < parts; p++) {
            for (int a = 0; a < 3; a++) {
                float v = in.readFloat() / 16;
                if (p < PARTS) joints[p][a] = v;
            }
        }
        // version 1 has no elbows and knees: they sit where the limbs start and nothing hangs on them
        for (int p = parts; p < PARTS; p++) joints[p] = joints[p - 4].clone();
        int attachCount = in.readInt();
        for (int i = 0; i < attachCount; i++) {
            String name = in.readUTF();
            attachments.put(name, new Attachment(in.readByte(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(),
                in.readFloat(), in.readFloat(), in.readFloat()));
        }
        int chunkCount = in.readInt();
        for (int i = 0; i < chunkCount; i++) {
            chunks.add(new Chunk(in.readUTF(), in.readByte(), in.readInt(), in.readInt()));
        }
        int n = in.readInt();
        positions = new float[n * 3];
        for (int i = 0; i < n * 3; i++) positions[i] = in.readFloat() / 16;
        byte[] packedNormals = in.readNBytes(n * 3);
        normals = new float[n * 3];
        for (int i = 0; i < n * 3; i++) normals[i] = packedNormals[i] / 127f;
        uvs = new float[n * 2];
        for (int i = 0; i < n * 2; i++) uvs[i] = in.readFloat();
        partA = in.readNBytes(n);
        partB = in.readNBytes(n);
        for (int i = 0; i < n; i++) {
            if (partA[i] < 0 || partA[i] >= PARTS || partB[i] < 0 || partB[i] >= PARTS) throw new IOException("part out of range");
        }
        byte[] shares = in.readNBytes(n);
        share = new float[n];
        for (int i = 0; i < n; i++) share[i] = (shares[i] & 0xFF) / 255f;
        int count = in.readInt();
        indices = new int[count];
        for (int i = 0; i < count; i++) {
            int index = in.readInt();
            if (index < 0 || index >= n) throw new IOException("index out of range");
            indices[i] = index;
        }
        if (version >= 3) {
            int boneCount = in.readInt();
            if (boneCount < 0 || boneCount > 254) throw new IOException("spring bones out of range");
            springs = new SpringBone[boneCount];
            for (int b = 0; b < boneCount; b++) {
                String name = in.readUTF();
                int parent = in.readShort();
                int part = in.readByte();
                if (parent >= b || parent < -1 || part < 0 || part >= PARTS) throw new IOException("bad spring bone " + name);
                float[] head = {in.readFloat() / 16, in.readFloat() / 16, in.readFloat() / 16};
                float[] tail = {in.readFloat() / 16, in.readFloat() / 16, in.readFloat() / 16};
                springs[b] = new SpringBone(name, parent, part, head, tail);
            }
            springIndex = in.readNBytes(n * 4);
            byte[] w = in.readNBytes(n * 4);
            if (springIndex.length != n * 4 || w.length != n * 4) throw new IOException("spring weights cut short");
            springWeight = new float[n * 4];
            for (int i = 0; i < n * 4; i++) {
                int b = springIndex[i] & 0xFF;
                if (b != 0xFF && b >= boneCount) throw new IOException("spring bone index out of range");
                springWeight[i] = b == 0xFF ? 0 : (w[i] & 0xFF) / 255f;
            }
        } else {
            springs = new SpringBone[0];
            springIndex = null;
            springWeight = null;
        }
        chunkPieces = splitPieces();
        armIndices[0] = armTriangles(RIGHT_ARM, RIGHT_FOREARM);
        armIndices[1] = armTriangles(LEFT_ARM, LEFT_FOREARM);
    }

    private int[] splitPieces() {
        int[] parent = new int[share.length];
        for (int v = 0; v < parent.length; v++) parent[v] = v;
        Map<Long, Integer> byPosition = new HashMap<>();
        for (int v = 0; v < parent.length; v++) {
            Integer same = byPosition.putIfAbsent(positionKey(v), v);
            if (same != null) union(parent, v, same);
        }
        for (int t = 0; t + 2 < indices.length; t += 3) {
            union(parent, indices[t], indices[t + 1]);
            union(parent, indices[t], indices[t + 2]);
        }
        int[] firstPiece = new int[chunks.size() + 1];
        for (int c = 0; c < chunks.size(); c++) {
            firstPiece[c] = pieces.size();
            splitChunk(c, parent);
        }
        firstPiece[chunks.size()] = pieces.size();
        return firstPiece;
    }

    private void splitChunk(int c, int[] parent) {
        Chunk chunk = chunks.get(c);
        int end = Math.min(indices.length, chunk.start() + chunk.count());
        Map<Integer, List<Integer>> islands = new HashMap<>();
        for (int t = chunk.start(); t + 2 < end; t += 3) islands.computeIfAbsent(find(parent, indices[t]), k -> new ArrayList<>()).add(t);
        List<List<Integer>> sorted = new ArrayList<>(islands.values());
        sorted.sort((a, b) -> b.size() - a.size());
        int total = (end - chunk.start()) / 3;
        int minimum = Math.max(MIN_PIECE_TRIANGLES, Math.round(total * MIN_PIECE_SHARE));
        List<List<Integer>> kept = new ArrayList<>();
        List<Integer> rest = new ArrayList<>();
        for (List<Integer> island : sorted) {
            if (kept.size() < MAX_PIECES - 1 && island.size() >= minimum) kept.add(island);
            else rest.addAll(island);
        }
        if (!rest.isEmpty()) kept.add(rest);
        int[] reordered = new int[end - chunk.start()];
        int at = 0;
        for (int i = 0; i < kept.size(); i++) {
            int start = chunk.start() + at;
            for (int t : kept.get(i)) {
                reordered[at++] = indices[t];
                reordered[at++] = indices[t + 1];
                reordered[at++] = indices[t + 2];
            }
            pieces.add(new Piece(c, chunk.texture() + "#" + (i + 1), start, chunk.start() + at - start));
        }
        System.arraycopy(reordered, 0, indices, chunk.start(), at);
    }

    private long positionKey(int v) {
        long x = Math.round(positions[v * 3] * 4096) + (1 << 20);
        long y = Math.round(positions[v * 3 + 1] * 4096) + (1 << 20);
        long z = Math.round(positions[v * 3 + 2] * 4096) + (1 << 20);
        return (x & 0x1FFFFF) << 42 | (y & 0x1FFFFF) << 21 | z & 0x1FFFFF;
    }

    private static int find(int[] parent, int v) {
        while (parent[v] != v) {
            parent[v] = parent[parent[v]];
            v = parent[v];
        }
        return v;
    }

    private static void union(int[] parent, int a, int b) {
        int ra = find(parent, a), rb = find(parent, b);
        if (ra != rb) parent[ra] = rb;
    }

    public int piecesOf(int chunk) {
        return chunkPieces[chunk + 1] - chunkPieces[chunk];
    }

    private int[][] armTriangles(int arm, int forearm) {
        int[][] perPiece = new int[pieces.size()][];
        for (int c = 0; c < pieces.size(); c++) {
            Piece chunk = pieces.get(c);
            int[] out = new int[chunk.count()];
            int size = 0;
            for (int t = chunk.start(); t + 2 < chunk.start() + chunk.count(); t += 3) {
                boolean all = true;
                for (int k = 0; k < 3 && all; k++) {
                    int v = indices[t + k];
                    all = (partA[v] == arm || partA[v] == forearm) && share[v] >= 0.5f
                        || (partA[v] == arm || partA[v] == forearm) && (partB[v] == arm || partB[v] == forearm);
                }
                if (all) {
                    out[size++] = indices[t];
                    out[size++] = indices[t + 1];
                    out[size++] = indices[t + 2];
                }
            }
            perPiece[c] = java.util.Arrays.copyOf(out, size);
        }
        return perPiece;
    }

    /**
     * Reads a pack from its zip. Safe off the render thread: the textures are decoded here and only put on the GPU
     * when {@link #texture} is first asked for one.
     */
    public static CharacterPack read(String id, Path zip) throws IOException {
        try (ZipFile file = new ZipFile(zip.toFile())) {
            ZipEntry model = file.getEntry("model.bin");
            if (model == null) throw new IOException("no model.bin in " + zip);
            CharacterPack pack;
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(file.getInputStream(model), 1 << 16))) {
                pack = new CharacterPack(id, in);
                pack.arms = ArmCollision.build(pack);
            }
            try {
                for (Chunk chunk : pack.chunks) {
                    if (pack.images.containsKey(chunk.texture())) continue;
                    ZipEntry entry = file.getEntry(chunk.texture());
                    if (entry == null) throw new IOException("no " + chunk.texture() + " in " + zip);
                    try (InputStream in = file.getInputStream(entry)) {
                        pack.images.put(chunk.texture(), NativeImage.read(in));
                    }
                }
            } catch (IOException | RuntimeException e) {
                pack.images.values().forEach(NativeImage::close);
                throw e;
            }
            return pack;
        }
    }

    /** The texture of a chunk, put on the GPU the first time. Render thread only. */
    public @Nullable Identifier texture(String name) {
        Identifier id = textures.get(name);
        if (id != null) return id;
        NativeImage image = images.remove(name);
        if (image == null) return null;
        String path = "characters/" + this.id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_") + "/" + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
        id = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, path);
        String label = "ruhtles character " + this.id + " " + name;
        // the textures are big for how small the model is on screen, linear filtering keeps them from shimmering
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> label, image) {
            @Override
            public GpuSampler getSampler() {
                return RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR);
            }
        });
        textures.put(name, id);
        return id;
    }

    /** Frees the textures. Render thread only. */
    public void close() {
        images.values().forEach(NativeImage::close);
        images.clear();
        for (Identifier id : textures.values()) Minecraft.getInstance().getTextureManager().release(id);
        textures.clear();
    }

    public String id() {
        return id;
    }
}
