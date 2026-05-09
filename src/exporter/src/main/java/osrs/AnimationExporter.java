package osrs;

import net.runelite.cache.definitions.FrameDefinition;
import net.runelite.cache.definitions.FramemapDefinition;
import net.runelite.cache.definitions.ModelDefinition;
import net.runelite.cache.definitions.SequenceDefinition;
import net.runelite.cache.definitions.loaders.FrameLoader;
import net.runelite.cache.definitions.loaders.FramemapLoader;
import net.runelite.cache.definitions.loaders.ModelLoader;
import net.runelite.cache.definitions.loaders.SequenceLoader;
import net.runelite.cache.fs.*;
import net.runelite.cache.index.ArchiveData;
import net.runelite.cache.index.FileData;
import net.runelite.cache.index.IndexData;
import net.runelite.cache.util.BZip2;
import net.runelite.cache.util.GZip;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.*;

public class AnimationExporter {

    private static final int[] MALE_KIT_IDS = {0, 10, 18, 26, 33, 36, 42};
    private static final int WALK_SEQ_ID = 819;

    public static void main(String[] args) throws Exception {
        File cacheDir = new File("../../../extracted_files/cache");
        
        System.out.println("Loading Cache...");
        IndexData index2 = loadIndex(cacheDir, 2);
        IndexData index1 = loadIndex(cacheDir, 1);

        System.out.println("Building base player...");
        ModelLoader modelLoader = new ModelLoader();
        List<ModelDefinition> parts = new ArrayList<>();
        parts.add(loadModel(cacheDir, modelLoader, 215)); // Head
        
        ArchiveData ad3 = findArchive(index2, 3);
        byte[] kitData = Files.readAllBytes(new File(cacheDir, "2/3.dat").toPath());
        ArchiveFiles kitFiles = loadArchiveFiles(kitData, ad3);
        Map<Integer, byte[]> kitContents = new HashMap<>();
        for (FSFile f : kitFiles.getFiles()) kitContents.put(f.getFileId(), f.getContents());
        
        for (int kitId : MALE_KIT_IDS) {
            byte[] data = kitContents.get(kitId);
            if (data == null) continue;
            ByteBuffer buf = ByteBuffer.wrap(data);
            while (buf.hasRemaining()) {
                int op = buf.get() & 0xFF;
                if (op == 0) break;
                if (op == 1) buf.get();
                else if (op == 2) {
                    int count = buf.get() & 0xFF;
                    for (int i=0; i<count; i++) parts.add(loadModel(cacheDir, modelLoader, buf.getShort() & 0xFFFF));
                }
                else if (op == 3) {}
                else if (op >= 40 && op < 50) buf.getInt();
                else if (op >= 50 && op < 60) buf.getInt();
                else if (op == 60) buf.getShort();
            }
        }
        
        ModelDefinition baseModel = mergeModels(parts);
        System.out.println("Base model merged: " + baseModel.vertexCount + " vertices");

        System.out.println("Loading Sequence " + WALK_SEQ_ID + "...");
        ArchiveData ad12 = findArchive(index2, 12);
        byte[] seqData = Files.readAllBytes(new File(cacheDir, "2/12.dat").toPath());
        ArchiveFiles seqFiles = loadArchiveFiles(seqData, ad12);
        SequenceLoader seqLoader = new SequenceLoader();
        SequenceDefinition walkSeq = null;
        for (FSFile f : seqFiles.getFiles()) if (f.getFileId() == WALK_SEQ_ID) walkSeq = seqLoader.load(WALK_SEQ_ID, f.getContents());

        FrameLoader frameLoader = new FrameLoader();
        FramemapLoader mapLoader = new FramemapLoader();
        List<float[]> frameVertices = new ArrayList<>();

        for (int frameId : walkSeq.getFrameIDs()) {
            int archId = frameId >> 16;
            int fileId = frameId & 0xFFFF;
            byte[] aData = Files.readAllBytes(new File(cacheDir, "1/" + archId + ".dat").toPath());
            ArchiveFiles aFiles = loadArchiveFiles(aData, findArchive(index1, archId));
            byte[] fData = null;
            for (FSFile f : aFiles.getFiles()) if (f.getFileId() == fileId) fData = f.getContents();
            
            int mapId = ((fData[0] & 0xFF) << 8) | (fData[1] & 0xFF);
            byte[] mData = Files.readAllBytes(new File(cacheDir, "0/" + mapId + ".dat").toPath());
            FramemapDefinition framemap = mapLoader.load(mapId, decompress(mData));
            FrameDefinition frame = frameLoader.load(framemap, fileId, fData);
            
            frameVertices.add(animateModel(baseModel, frame, framemap));
        }

        exportGltfWithMorphs(baseModel, frameVertices, new File("../../../player_animated.gltf"));
        System.out.println("Exported player_animated.gltf");
    }

    private static float[] animateModel(ModelDefinition model, FrameDefinition frame, FramemapDefinition map) {
        int[] vx = model.vertexX.clone();
        int[] vy = model.vertexY.clone();
        int[] vz = model.vertexZ.clone();
        for (int i = 0; i < frame.translator_x.length; i++) {
            int group = frame.indexFrameIds[i];
            int type = map.types[group];
            if (type == 0) { // Translate
                for (int v = 0; v < model.vertexCount; v++) {
                    if (model.packedVertexGroups[v] == group) {
                        vx[v] += frame.translator_x[i];
                        vy[v] += frame.translator_y[i];
                        vz[v] += frame.translator_z[i];
                    }
                }
            }
        }
        float[] result = new float[model.vertexCount * 3];
        for (int i=0; i<model.vertexCount; i++) {
            result[i*3] = vx[i] / 128f;
            result[i*3+1] = -vy[i] / 128f;
            result[i*3+2] = vz[i] / 128f;
        }
        return result;
    }

    private static ModelDefinition mergeModels(List<ModelDefinition> models) {
        ModelDefinition m = new ModelDefinition();
        int totalV = 0, totalF = 0;
        for (ModelDefinition sub : models) { if(sub==null)continue; totalV += sub.vertexCount; totalF += sub.faceCount; }
        m.vertexCount = totalV; m.faceCount = totalF;
        m.vertexX = new int[totalV]; m.vertexY = new int[totalV]; m.vertexZ = new int[totalV];
        m.packedVertexGroups = new int[totalV];
        m.faceIndices1 = new int[totalF]; m.faceIndices2 = new int[totalF]; m.faceIndices3 = new int[totalF];
        m.faceColors = new short[totalF];
        int vOff = 0, fOff = 0;
        for (ModelDefinition sub : models) {
            if (sub == null) continue;
            for (int i=0; i<sub.vertexCount; i++) {
                m.vertexX[vOff+i] = sub.vertexX[i]; m.vertexY[vOff+i] = sub.vertexY[i]; m.vertexZ[vOff+i] = sub.vertexZ[i];
                if (sub.packedVertexGroups != null) m.packedVertexGroups[vOff+i] = sub.packedVertexGroups[i];
            }
            for (int i=0; i<sub.faceCount; i++) {
                m.faceIndices1[fOff+i] = sub.faceIndices1[i] + vOff;
                m.faceIndices2[fOff+i] = sub.faceIndices2[i] + vOff;
                m.faceIndices3[fOff+i] = sub.faceIndices3[i] + vOff;
                m.faceColors[fOff+i] = sub.faceColors[i];
            }
            vOff += sub.vertexCount; fOff += sub.faceCount;
        }
        return m;
    }

    private static ModelDefinition loadModel(File dir, ModelLoader loader, int id) throws Exception {
        File f = new File(dir, "7/" + id + ".dat");
        if (!f.exists()) return null;
        return loader.load(id, decompress(Files.readAllBytes(f.toPath())));
    }

    private static IndexData loadIndex(File dir, int id) throws Exception {
        IndexData d = new IndexData();
        d.load(decompress(Files.readAllBytes(new File(dir, "255/" + id + ".dat").toPath())));
        return d;
    }

    private static ArchiveData findArchive(IndexData d, int id) {
        for (ArchiveData a : d.getArchives()) if (a.getId() == id) return a;
        return null;
    }

    private static ArchiveFiles loadArchiveFiles(byte[] data, ArchiveData ad) throws Exception {
        byte[] decomp = decompress(data);
        ArchiveFiles files = new ArchiveFiles();
        for (FileData fd : ad.getFiles()) files.addFile(new FSFile(fd.getId()));
        files.loadContents(decomp);
        return files;
    }

    private static byte[] decompress(byte[] data) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(data);
        int c = b.get() & 0xFF;
        int cl = b.getInt();
        if (c == 0) { byte[] o = new byte[cl]; b.get(o); return o; }
        int dl = b.getInt();
        byte[] cd = new byte[data.length - 9];
        System.arraycopy(data, 9, cd, 0, cd.length);
        if (c == 1) return BZip2.decompress(cd, cd.length);
        return GZip.decompress(cd, dl);
    }

    private static void exportGltfWithMorphs(ModelDefinition base, List<float[]> frames, File out) throws Exception {
        int vCount = base.vertexCount;
        int fCount = base.faceCount;
        
        // Base vertices, colors, and indices
        float[] baseVerts = new float[vCount * 3];
        float[] colors = new float[vCount * 3];
        for (int i=0; i<vCount; i++) {
            baseVerts[i*3] = base.vertexX[i]/128f;
            baseVerts[i*3+1] = -base.vertexY[i]/128f;
            baseVerts[i*3+2] = base.vertexZ[i]/128f;
            colors[i*3]=0.7f; colors[i*3+1]=0.7f; colors[i*3+2]=0.75f;
        }
        for (int f=0; f<fCount; f++) {
            float[] rgb = OsrsModelExporter.rsHslToRgb(base.faceColors[f] & 0xFFFF);
            applyColor(colors, base.faceIndices1[f], rgb);
            applyColor(colors, base.faceIndices2[f], rgb);
            applyColor(colors, base.faceIndices3[f], rgb);
        }

        // Binary Data
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);
        // We need Little Endian!
        writeLEFloats(dos, baseVerts);
        writeLEFloats(dos, colors);
        writeLEInts(dos, base.faceIndices1, base.faceIndices2, base.faceIndices3);
        
        // Morph targets (deltas from base)
        for (float[] frame : frames) {
            float[] deltas = new float[vCount * 3];
            for (int i=0; i<vCount*3; i++) deltas[i] = frame[i] - baseVerts[i];
            writeLEFloats(dos, deltas);
        }
        
        String b64 = Base64.getEncoder().encodeToString(baos.toByteArray());
        
        // GLTF JSON
        StringBuilder sb = new StringBuilder();
        sb.append("{\"asset\":{\"version\":\"2.0\"},\"scene\":0,\"scenes\":[{\"nodes\":[0]}],\"nodes\":[{\"mesh\":0}],\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"COLOR_0\":1},\"indices\":2,\"targets\":[");
        for (int i=0; i<frames.size(); i++) {
            sb.append("{\"POSITION\":").append(3+i).append("}");
            if (i < frames.size()-1) sb.append(",");
        }
        sb.append("]}]}],\"accessors\":[");
        sb.append("{\"bufferView\":0,\"componentType\":5126,\"count\":").append(vCount).append(",\"type\":\"VEC3\"},");
        sb.append("{\"bufferView\":1,\"componentType\":5126,\"count\":").append(vCount).append(",\"type\":\"VEC3\"},");
        sb.append("{\"bufferView\":2,\"componentType\":5125,\"count\":").append(fCount*3).append(",\"type\":\"SCALAR\"}");
        for (int i=0; i<frames.size(); i++) {
            sb.append(",{\"bufferView\":").append(3+i).append(",\"componentType\":5126,\"count\":").append(vCount).append(",\"type\":\"VEC3\"}");
        }
        sb.append("],\"bufferViews\":[");
        int off = 0;
        sb.append("{\"buffer\":0,\"byteOffset\":").append(off).append(",\"byteLength\":").append(vCount*12).append("}"); off += vCount*12;
        sb.append(",{\"buffer\":0,\"byteOffset\":").append(off).append(",\"byteLength\":").append(vCount*12).append("}"); off += vCount*12;
        sb.append(",{\"buffer\":0,\"byteOffset\":").append(off).append(",\"byteLength\":").append(fCount*12).append("}"); off += fCount*12;
        for (int i=0; i<frames.size(); i++) {
            sb.append(",{\"buffer\":0,\"byteOffset\":").append(off).append(",\"byteLength\":").append(vCount*12).append("}"); off += vCount*12;
        }
        sb.append("],\"buffers\":[{\"byteLength\":").append(off).append(",\"uri\":\"data:application/octet-stream;base64,").append(b64).append("\"}]}");
        
        Files.write(out.toPath(), sb.toString().getBytes());
    }

    private static void applyColor(float[] colors, int v, float[] rgb) {
        colors[v*3]=rgb[0]; colors[v*3+1]=rgb[1]; colors[v*3+2]=rgb[2];
    }
    private static void writeLEFloats(DataOutputStream dos, float[] fs) throws IOException {
        for (float f : fs) {
            int i = Float.floatToRawIntBits(f);
            dos.write(i & 0xFF); dos.write((i >> 8) & 0xFF); dos.write((i >> 16) & 0xFF); dos.write((i >> 24) & 0xFF);
        }
    }
    private static void writeLEInts(DataOutputStream dos, int[] a, int[] b, int[] c) throws IOException {
        for (int i=0; i<a.length; i++) {
            writeLEInt(dos, a[i]); writeLEInt(dos, b[i]); writeLEInt(dos, c[i]);
        }
    }
    private static void writeLEInt(DataOutputStream dos, int v) throws IOException {
        dos.write(v & 0xFF); dos.write((v >> 8) & 0xFF); dos.write((v >> 16) & 0xFF); dos.write((v >> 24) & 0xFF);
    }
}
