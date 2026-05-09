package osrs;

import net.runelite.cache.definitions.KitDefinition;
import net.runelite.cache.definitions.ModelDefinition;
import net.runelite.cache.definitions.loaders.KitLoader;
import net.runelite.cache.definitions.loaders.ModelLoader;
import net.runelite.cache.fs.*;
import net.runelite.cache.util.BZip2;
import net.runelite.cache.util.GZip;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.util.*;

public class OsrsModelExporter {

    private static final int[] MALE_KIT_IDS = {0, 10, 18, 26, 33, 36, 42};

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.out.println("Usage: java -jar osrs-exporter.jar <cache-dir> [output-dir]");
            return;
        }
        String cacheDirPath = args[0];
        String outDir = args.length > 1 ? args[1] : ".";

        File cacheDir = new File(cacheDirPath);
        System.out.println("Loading cache from: " + cacheDir.getAbsolutePath());
        
        MergedMesh mesh = new MergedMesh();
        ModelLoader modelLoader = new ModelLoader();
        KitLoader kitLoader = new KitLoader();

        System.out.println("Loading kit definitions...");
        Map<Integer, KitDefinition> kits = new HashMap<>();
        byte[] kitContainer = Files.readAllBytes(new File(cacheDir, "2/3.dat").toPath());
        byte[] kitRaw = decompress(kitContainer);
        
        kits = parseKitsManually(kitRaw);
        System.out.println("Loaded " + kits.size() + " kit definitions");

        System.out.println("Assembling player mesh...");
        // 1. ADD HEAD MALE (ID 215)
        System.out.println("  Loading base head (215)");
        loadAndAppendModel(mesh, modelLoader, cacheDir, 215);

        // 2. ADD KITS
        for (int kitId : MALE_KIT_IDS) {
            KitDefinition kit = kits.get(kitId);
            if (kit == null || kit.getModels() == null) continue;

            for (int modelId : kit.getModels()) {
                System.out.println("  Loading model " + modelId + " for kit " + kitId);
                loadAndAppendModel(mesh, modelLoader, cacheDir, modelId);
            }
        }
        System.out.println("Mesh: " + mesh.vertices.size()/3 + " vertices, " + mesh.faces.size()/3 + " faces");

        Path outPath = Paths.get(outDir, "player.gltf");
        System.out.println("Exporting to " + outPath + "...");
        exportGltf(mesh, outPath);
        System.out.println("Done.");
    }

    private static void loadAndAppendModel(MergedMesh mesh, ModelLoader loader, File cacheDir, int modelId) throws Exception {
        File modelFile = new File(cacheDir, "7/" + modelId + ".dat");
        if (!modelFile.exists()) return;
        byte[] container = Files.readAllBytes(modelFile.toPath());
        byte[] raw = decompress(container);
        ModelDefinition def = loader.load(modelId, raw);
        appendModel(mesh, def);
    }

    private static Map<Integer, KitDefinition> parseKitsManually(byte[] raw) {
        Map<Integer, KitDefinition> kits = new HashMap<>();
        int pos = 0;
        int kitId = 0;
        while (pos < raw.length - 2) {
            KitDefinition def = new KitDefinition(kitId);
            boolean found = false;
            while (pos < raw.length) {
                int opcode = raw[pos++] & 0xFF;
                if (opcode == 0) break;
                found = true;
                if (opcode == 1) pos++;
                else if (opcode == 2) {
                    int count = raw[pos++] & 0xFF;
                    int[] models = new int[count];
                    for (int i = 0; i < count; i++) {
                        models[i] = ((raw[pos++] & 0xFF) << 8) | (raw[pos++] & 0xFF);
                    }
                    def.setModels(models);
                }
                else if (opcode == 3) {}
                else if (opcode >= 40 && opcode < 50) pos += 4;
                else if (opcode >= 50 && opcode < 60) pos += 4;
                else if (opcode == 60) {
                    int count = raw[pos++] & 0xFF;
                    pos += count * 2;
                }
            }
            if (found) kits.put(kitId, def);
            kitId++;
        }
        return kits;
    }

    private static byte[] decompress(byte[] data) throws IOException {
        if (data.length < 5) return data;
        ByteBuffer buf = ByteBuffer.wrap(data);
        int compression = buf.get() & 0xFF;
        int compressedLen = buf.getInt();
        if (compression == 0) {
            byte[] out = new byte[compressedLen];
            buf.get(out);
            return out;
        }
        int decompressedLen = buf.getInt();
        byte[] compData = new byte[data.length - 9];
        System.arraycopy(data, 9, compData, 0, data.length - 9);
        if (compression == 1) return BZip2.decompress(compData, compData.length);
        else if (compression == 2) return GZip.decompress(compData, decompressedLen);
        throw new IOException("Unknown compression: " + compression);
    }

    private static void appendModel(MergedMesh merged, ModelDefinition def) {
        if (def.getVertexX() == null) return;
        int baseIndex = merged.vertices.size() / 3;
        final float SCALE = 1.0f / 128.0f;
        for (int i = 0; i < def.getVertexX().length; i++) {
            merged.vertices.add(def.getVertexX()[i] * SCALE);
            merged.vertices.add(-def.getVertexY()[i] * SCALE);
            merged.vertices.add(def.getVertexZ()[i] * SCALE);
            merged.colors.add(0.7f); merged.colors.add(0.7f); merged.colors.add(0.75f); 
        }
        if (def.getFaceIndices1() == null) return;
        for (int f = 0; f < def.getFaceCount(); f++) {
            int a = def.getFaceIndices1()[f] + baseIndex;
            int b = def.getFaceIndices2()[f] + baseIndex;
            int c = def.getFaceIndices3()[f] + baseIndex;
            merged.faces.add(a);
            merged.faces.add(b);
            merged.faces.add(c);
            if (def.getFaceColors() != null && f < def.getFaceColors().length) {
                float[] rgb = rsHslToRgb(def.getFaceColors()[f] & 0xFFFF);
                applyVertexColor(merged.colors, a, rgb);
                applyVertexColor(merged.colors, b, rgb);
                applyVertexColor(merged.colors, c, rgb);
            }
        }
    }

    private static void applyVertexColor(List<Float> colors, int vidx, float[] rgb) {
        int i = vidx * 3;
        colors.set(i, rgb[0]);
        colors.set(i + 1, rgb[1]);
        colors.set(i + 2, rgb[2]);
    }

    static float[] rsHslToRgb(int hsl) {
        int h = (hsl >> 10) & 0x3f; int s = (hsl >> 7) & 0x7; int l = hsl & 0x7f;
        float hf = h / 64.0f; float sf = s / 8.0f; float lf = l / 128.0f;
        if (sf == 0) return new float[]{lf, lf, lf};
        float q = lf < 0.5f ? lf * (1 + sf) : lf + sf - lf * sf;
        float p = 2 * lf - q;
        return new float[]{ hue(p,q,hf+1/3f), hue(p,q,hf), hue(p,q,hf-1/3f) };
    }
    private static float hue(float p, float q, float t) {
        if (t < 0) t += 1; if (t > 1) t -= 1;
        if (t < 1/6f) return p + (q - p) * 6 * t;
        if (t < 1/2f) return q;
        if (t < 2/3f) return p + (q - p) * (2/3f - t) * 6;
        return p;
    }

    static class MergedMesh {
        List<Float> vertices = new ArrayList<>();
        List<Integer> faces  = new ArrayList<>();
        List<Float> colors   = new ArrayList<>();
    }

    private static void exportGltf(MergedMesh mesh, Path outPath) throws Exception {
        float[] verts = toFloatArray(mesh.vertices);
        int[] inds = toIntArray(mesh.faces);
        float[] cols = toFloatArray(mesh.colors);
        ByteBuffer vbuf = ByteBuffer.allocate(verts.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : verts) vbuf.putFloat(f);
        ByteBuffer cbuf = ByteBuffer.allocate(cols.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : cols) cbuf.putFloat(f);
        ByteBuffer ibuf = ByteBuffer.allocate(inds.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int i : inds) ibuf.putInt(i);
        byte[] allData = new byte[vbuf.array().length + cbuf.array().length + ibuf.array().length];
        System.arraycopy(vbuf.array(), 0, allData, 0, vbuf.array().length);
        System.arraycopy(cbuf.array(), 0, allData, vbuf.array().length, cbuf.array().length);
        System.arraycopy(ibuf.array(), 0, allData, vbuf.array().length + cbuf.array().length, ibuf.array().length);
        String totalB64 = Base64.getEncoder().encodeToString(allData);
        float minX=1e9f,minY=1e9f,minZ=1e9f,maxX=-1e9f,maxY=-1e9f,maxZ=-1e9f;
        for(int i=0;i<verts.length;i+=3){
            minX=Math.min(minX,verts[i]); maxX=Math.max(maxX,verts[i]);
            minY=Math.min(minY,verts[i+1]); maxY=Math.max(maxY,verts[i+1]);
            minZ=Math.min(minZ,verts[i+2]); maxZ=Math.max(maxZ,verts[i+2]);
        }
        String gltf = "{\"asset\":{\"version\":\"2.0\"},\"scene\":0,\"scenes\":[{\"nodes\":[0]}],\"nodes\":[{\"mesh\":0}],\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"COLOR_0\":1},\"indices\":2}]}],\"accessors\":[" +
            "{\"bufferView\":0,\"componentType\":5126,\"count\":"+(verts.length/3)+",\"type\":\"VEC3\",\"min\":["+minX+","+minY+","+minZ+"],\"max\":["+maxX+","+maxY+","+maxZ+"]}," +
            "{\"bufferView\":1,\"componentType\":5126,\"count\":"+(verts.length/3)+",\"type\":\"VEC3\"}," +
            "{\"bufferView\":2,\"componentType\":5125,\"count\":"+inds.length+",\"type\":\"SCALAR\"}],\"bufferViews\":[" +
            "{\"buffer\":0,\"byteOffset\":0,\"byteLength\":"+vbuf.array().length+"}," +
            "{\"buffer\":0,\"byteOffset\":"+vbuf.array().length+",\"byteLength\":"+cbuf.array().length+"}," +
            "{\"buffer\":0,\"byteOffset\":"+(vbuf.array().length+cbuf.array().length)+",\"byteLength\":"+ibuf.array().length+"}],\"buffers\":[" +
            "{\"byteLength\":"+allData.length+",\"uri\":\"data:application/octet-stream;base64,"+totalB64+"\"}]}";
        Files.write(outPath, gltf.getBytes());
    }

    private static float[] toFloatArray(List<Float> list) {
        float[] a = new float[list.size()];
        for (int i = 0; i < a.length; i++) a[i] = list.get(i);
        return a;
    }
    private static int[] toIntArray(List<Integer> list) {
        int[] a = new int[list.size()];
        for (int i = 0; i < a.length; i++) a[i] = list.get(i);
        return a;
    }
}
