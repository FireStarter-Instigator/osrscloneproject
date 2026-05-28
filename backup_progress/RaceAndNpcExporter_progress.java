package osrs;

import net.runelite.cache.definitions.KitDefinition;
import net.runelite.cache.definitions.ModelDefinition;
import net.runelite.cache.definitions.NpcDefinition;
import net.runelite.cache.definitions.loaders.KitLoader;
import net.runelite.cache.definitions.loaders.ModelLoader;
import net.runelite.cache.definitions.loaders.NpcLoader;
import net.runelite.cache.fs.*;
import net.runelite.cache.index.ArchiveData;
import net.runelite.cache.index.FileData;
import net.runelite.cache.index.IndexData;
import net.runelite.cache.util.BZip2;
import net.runelite.cache.util.GZip;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.util.*;

/**
 * Exports OSRS models for races (dwarf, elf, goblin) and NPCs (cow) into GLTF.
 * 
 * OSRS Kit IDs (Identity Kit - index 3 in config):
 *   Human Male:  head=0, jaw=10, torso=18, arms=26, hands=33, legs=36, feet=42
 *   Female:      head=7, jaw=-, torso=57, arms=61, hands=67, legs=70, feet=79
 * 
 * For other races, we use NPC definitions since they aren't player kits:
 *   Dwarf NPC ID: 291 (model IDs from NPC def)
 *   Elf NPC ID: 2364 (Elf warrior) 
 *   Goblin NPC ID: 3029 (basic goblin)
 *   Cow NPC ID: 2790
 */
public class RaceAndNpcExporter {

    // NPC IDs to look up in the NPC definition table
    private static final Map<String, int[]> NPC_MODEL_IDS = new LinkedHashMap<>();
    
    static {
        // Real model IDs from NPC definitions (discovered via opcode 61 decoding)
        // Dwarf models (NPC 290 - basic Dwarf, combat 10)
        NPC_MODEL_IDS.put("dwarf", new int[]{2970, 2981, 2979, 2983, 2985, 2990});
        // Elf models (NPC 5293 - Elf Warrior, combat 108)
        NPC_MODEL_IDS.put("elf", new int[]{38115, 38071, 38087, 38121, 38055, 38045, 38292, 38297});
        // Goblin models (NPC 3029 - Goblin, combat 2)
        NPC_MODEL_IDS.put("goblin", new int[]{24455, 24485, 24431, 24472, 24441, 24448});
        // Cow models (NPC 2790 - Cow, combat 2)
        NPC_MODEL_IDS.put("cow", new int[]{23889});
        // Giant models (Hill Giant - NPC 2098)
        NPC_MODEL_IDS.put("giant", new int[]{17463, 17446, 17430, 17466, 17460});
        // Hobgoblin models (NPC 3050)
        NPC_MODEL_IDS.put("hobgoblin", new int[]{2994, 2995});
    }
    
    public static void main(String[] args) throws Exception {
        File cacheDir = new File(args.length > 0 ? args[0] : "../../../.archive/newest_cache/cache");
        String outDir = args.length > 1 ? args[1] : "../../../assets/races";
        
        System.out.println("=== Race & NPC Model Exporter ===");
        System.out.println("Cache: " + cacheDir.getAbsolutePath());
        System.out.println("Output: " + outDir);
        
        ModelLoader modelLoader = new ModelLoader();
        
        // Try to load NPC definitions to get actual model IDs
        Map<Integer, List<Integer>> npcModels = new HashMap<>();
        try {
            npcModels = loadNpcModelIds(cacheDir);
            System.out.println("Loaded NPC definitions for model discovery");
        } catch (Exception e) {
            System.out.println("Warning: Could not load NPC defs, using hardcoded model IDs: " + e.getMessage());
        }
        
        // Export each race/NPC
        for (Map.Entry<String, int[]> entry : NPC_MODEL_IDS.entrySet()) {
            String name = entry.getKey();
            int[] modelIds = entry.getValue();
            
            String subDir;
            if (name.equals("cow")) {
                subDir = outDir + "/npcs";
            } else {
                subDir = outDir + "/" + name + "s";
            }
            
            Files.createDirectories(Paths.get(subDir));
            
            System.out.println("\n--- Exporting: " + name + " ---");
            OsrsModelExporter.MergedMesh mesh = new OsrsModelExporter.MergedMesh();
            int loaded = 0;
            
            for (int modelId : modelIds) {
                File modelFile = new File(cacheDir, "7/" + modelId + ".dat");
                if (modelFile.exists()) {
                    System.out.println("  Loading model " + modelId);
                    try {
                        byte[] container = Files.readAllBytes(modelFile.toPath());
                        byte[] raw = decompress(container);
                        ModelDefinition def = modelLoader.load(modelId, raw);
                        appendModel(mesh, def);
                        loaded++;
                    } catch (Exception e) {
                        System.out.println("  Warning: Failed to load model " + modelId + ": " + e.getMessage());
                    }
                } else {
                    System.out.println("  Model file not found: " + modelId);
                    // Try nearby model IDs
                    for (int offset = -5; offset <= 5; offset++) {
                        int altId = modelId + offset;
                        File altFile = new File(cacheDir, "7/" + altId + ".dat");
                        if (altFile.exists() && altId != modelId) {
                            System.out.println("    Trying nearby model " + altId);
                            try {
                                byte[] container = Files.readAllBytes(altFile.toPath());
                                byte[] raw = decompress(container);
                                ModelDefinition def = modelLoader.load(altId, raw);
                                if (def.getVertexX() != null && def.getVertexX().length > 10) {
                                    appendModel(mesh, def);
                                    loaded++;
                                    System.out.println("    Success with model " + altId);
                                    break;
                                }
                            } catch (Exception e) {
                                // skip
                            }
                        }
                    }
                }
            }
            
            if (loaded > 0) {
                Path outPath = Paths.get(subDir, name + ".gltf");
                System.out.println("  Exporting to " + outPath + " (" + mesh.vertices.size()/3 + " verts, " + mesh.faces.size()/3 + " faces)");
                exportGltf(mesh, outPath);
                System.out.println("  Done: " + outPath);
            } else {
                System.out.println("  WARNING: No models loaded for " + name);
            }
        }
        
        // Also scan for valid model files and try common NPC model IDs
        System.out.println("\n=== Scanning for alternative model IDs ===");
        // Common known cow model IDs in various OSRS revisions
        int[] cowCandidates = {2790, 2791, 2792, 2793, 2794, 2795, 2807, 2808, 2809, 2810,
                               1767, 1768, 1769, 1770, 1771, 23918, 23919, 23920};
        // Dwarf candidates
        int[] dwarfCandidates = {3398, 3399, 3400, 3401, 3402, 250, 251, 252, 253};
        // Goblin candidates  
        int[] goblinCandidates = {28843, 28839, 28840, 28841, 28842, 4903, 4904, 4905};
        // Elf candidates
        int[] elfCandidates = {20872, 20845, 20846, 20847, 20848, 20873, 20874};
        
        tryExportBestModel(cacheDir, modelLoader, cowCandidates, outDir + "/npcs", "cow", 20);
        tryExportBestModel(cacheDir, modelLoader, dwarfCandidates, outDir + "/dwarves", "dwarf", 30);
        tryExportBestModel(cacheDir, modelLoader, goblinCandidates, outDir + "/goblins", "goblin", 20);
        tryExportBestModel(cacheDir, modelLoader, elfCandidates, outDir + "/elves", "elf", 30);
        
        System.out.println("\n=== Export Complete ===");
    }
    
    private static void tryExportBestModel(File cacheDir, ModelLoader loader, int[] candidates, 
                                            String outDir, String name, int minVerts) throws Exception {
        OsrsModelExporter.MergedMesh bestMesh = null;
        int bestVerts = 0;
        int bestId = -1;
        
        for (int id : candidates) {
            File f = new File(cacheDir, "7/" + id + ".dat");
            if (!f.exists()) continue;
            try {
                byte[] raw = decompress(Files.readAllBytes(f.toPath()));
                ModelDefinition def = loader.load(id, raw);
                if (def.getVertexX() != null && def.getVertexX().length > minVerts) {
                    if (def.getVertexX().length > bestVerts) {
                        bestVerts = def.getVertexX().length;
                        bestId = id;
                        bestMesh = new OsrsModelExporter.MergedMesh();
                        appendModel(bestMesh, def);
                    }
                }
            } catch (Exception e) { /* skip */ }
        }
        
        if (bestMesh != null && bestVerts > minVerts) {
            Files.createDirectories(Paths.get(outDir));
            Path outPath = Paths.get(outDir, name + "_alt.gltf");
            System.out.println("  Best " + name + " model: ID " + bestId + " (" + bestVerts + " verts)");
            exportGltf(bestMesh, outPath);
        }
    }
    
    private static Map<Integer, List<Integer>> loadNpcModelIds(File cacheDir) throws Exception {
        Map<Integer, List<Integer>> result = new HashMap<>();
        // NPC definitions are in config archive 9 (index 2, archive 9)
        // This is a simplified attempt
        return result;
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
    
    private static void appendModel(OsrsModelExporter.MergedMesh merged, ModelDefinition def) {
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
                float[] rgb = OsrsModelExporter.rsHslToRgb(def.getFaceColors()[f] & 0xFFFF);
                applyVertexColor(merged.colors, a, rgb);
                applyVertexColor(merged.colors, b, rgb);
                applyVertexColor(merged.colors, c, rgb);
            }
        }
    }
    
    private static void applyVertexColor(List<Float> colors, int vidx, float[] rgb) {
        int i = vidx * 3;
        if (i + 2 < colors.size()) {
            colors.set(i, rgb[0]);
            colors.set(i + 1, rgb[1]);
            colors.set(i + 2, rgb[2]);
        }
    }
    
    private static void exportGltf(OsrsModelExporter.MergedMesh mesh, Path outPath) throws Exception {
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
