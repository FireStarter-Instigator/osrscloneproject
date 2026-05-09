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
import java.nio.file.Files;
import java.util.*;

public class FrameExtractor {

    private static final int[] SIN = new int[2048];
    private static final int[] COS = new int[2048];
    static {
        for (int i = 0; i < 2048; i++) {
            SIN[i] = (int)(65536.0 * Math.sin(i * Math.PI * 2.0 / 2048.0));
            COS[i] = (int)(65536.0 * Math.cos(i * Math.PI * 2.0 / 2048.0));
        }
    }

    private static final int[] MALE_KIT_IDS = {0, 10, 18, 26, 33, 36, 42};

    public static void main(String[] args) throws Exception {
        File cacheDir = args.length > 0 ? new File(args[0]) : new File("../../../extracted_files/cache");
        File outFile  = args.length > 1 ? new File(args[1]) : new File("../../../player_walk.gltf");
        System.out.println("Cache: " + cacheDir.getAbsolutePath());

        IndexData index0 = loadIndex(cacheDir, 0);
        IndexData index1 = loadIndex(cacheDir, 1);
        IndexData index2 = loadIndex(cacheDir, 2);

        System.out.println("Building base player...");
        ModelLoader modelLoader = new ModelLoader();
        List<ModelDefinition> parts = new ArrayList<>();
        loadModelWithGroups(parts, modelLoader, cacheDir, 215);

        ArchiveData ad3 = findArchive(index2, 3);
        byte[] kitData = Files.readAllBytes(new File(cacheDir, "2/3.dat").toPath());
        ArchiveFiles kitFiles = loadArchiveFiles(kitData, ad3);
        for (int kitId : MALE_KIT_IDS) {
            FSFile f = kitFiles.findFile(kitId);
            if (f == null) continue;
            ByteBuffer buf = ByteBuffer.wrap(f.getContents());
            while (buf.hasRemaining()) {
                int op = buf.get() & 0xFF;
                if (op == 0) break;
                if (op == 1) buf.get();
                else if (op == 2) {
                    int count = buf.get() & 0xFF;
                    for (int i = 0; i < count; i++) {
                        int mid = buf.getShort() & 0xFFFF;
                        loadModelWithGroups(parts, modelLoader, cacheDir, mid);
                    }
                } else if (op == 3) {
                } else if ((op >= 40 && op < 60)) { buf.getInt(); }
                else if (op == 60) { int n = buf.get() & 0xFF; for (int i=0;i<n;i++) buf.getShort(); }
            }
        }

        int[][] merged = mergeModels(parts);
        int[] vX=merged[0], vY=merged[1], vZ=merged[2], vGrp=merged[3];
        int totalVerts=vX.length;
        int[][] vertexGroups = buildVertexGroups(vGrp, totalVerts);
        System.out.println("Vertex groups: " + vertexGroups.length);

        float[] basePose = new float[totalVerts * 3];
        for (int i = 0; i < totalVerts; i++) {
            basePose[i*3]   =  vX[i] / 128f;
            basePose[i*3+1] = -vY[i] / 128f;
            basePose[i*3+2] =  vZ[i] / 128f;
        }

        ArchiveData ad12 = findArchive(index2, 12);
        byte[] seqData = Files.readAllBytes(new File(cacheDir, "2/12.dat").toPath());
        ArchiveFiles seqFiles = loadArchiveFiles(seqData, ad12);

        int[] sequences = {
            808, // Idle
            819, // Walk
            824, // Run
            422, // Punch
            424, // Block
            836, // Death
            866, // Dance
            862  // Cheer
        };

        FrameLoader frameLoader = new FrameLoader();
        FramemapLoader mapLoader = new FramemapLoader();

        for (int seqId : sequences) {
            FSFile seqFile = seqFiles.findFile(seqId);
            if (seqFile == null) {
                System.out.println("Sequence " + seqId + " not found, skipping.");
                continue;
            }
            SequenceDefinition seq = new SequenceLoader().load(seqId, seqFile.getContents());
            System.out.println("\nProcessing Sequence " + seqId + " (" + seq.getFrameIDs().length + " frames)");

            List<float[]> morphTargets = new ArrayList<>();

            for (int frameId : seq.getFrameIDs()) {
                int archId = frameId >> 16;
                int fileId = frameId & 0xFFFF;
                
                ArchiveData frameArch = findArchive(index0, archId);
                if (frameArch == null) { morphTargets.add(basePose.clone()); continue; }

                byte[] aData = Files.readAllBytes(new File(cacheDir, "0/" + archId + ".dat").toPath());
                ArchiveFiles aFiles = loadArchiveFiles(aData, frameArch);
                FSFile fFile = aFiles.findFile(fileId);
                if (fFile == null) { morphTargets.add(basePose.clone()); continue; }
                byte[] fData = fFile.getContents();

                int mapId = ((fData[0] & 0xFF) << 8) | (fData[1] & 0xFF);
                byte[] mData = Files.readAllBytes(new File(cacheDir, "1/" + mapId + ".dat").toPath());
                FramemapDefinition map = mapLoader.load(mapId, decompress(mData));
                FrameDefinition frame = frameLoader.load(map, fileId, fData);
                
                int[] wx = vX.clone(), wy = vY.clone(), wz = vZ.clone();
                
                int pivotX = 0, pivotY = 0, pivotZ = 0;

                for (int i = 0; i < frame.translator_x.length; i++) {
                    int label = frame.indexFrameIds[i];
                    if (label >= map.types.length || label >= map.frameMaps.length) continue;
                    
                    int type = map.types[label];
                    int dx = frame.translator_x[i];
                    int dy = frame.translator_y[i];
                    int dz = frame.translator_z[i];

                    if (type == 0) {
                        pivotX = dx;
                        pivotY = dy;
                        pivotZ = dz;
                        continue; 
                    }

                    int[] labelGroups = map.frameMaps[label];
                    if (labelGroups == null) continue;

                    List<Integer> labelVerts = new ArrayList<>();
                    for (int grp : labelGroups) {
                        if (grp < vertexGroups.length && vertexGroups[grp] != null) {
                            for (int vi : vertexGroups[grp]) labelVerts.add(vi);
                        }
                    }
                    
                    if (!labelVerts.isEmpty()) {
                        // Pass vX/vY/vZ as base reference for rotation math
                        animateDirect(wx, wy, wz, vX, vY, vZ, labelVerts, type, dx, dy, dz, pivotX, pivotY, pivotZ);
                    }
                }

                float[] morph = new float[totalVerts * 3];
                for (int i = 0; i < totalVerts; i++) {
                    float frameX = wx[i] / 128f;
                    float frameY = -wy[i] / 128f;
                    float frameZ = wz[i] / 128f;

                    // GLTF morph targets must be relative DISPLACEMENTS (deltas) from the base pose,
                    // not absolute world coordinates.
                    morph[i*3]   = frameX - basePose[i*3];
                    morph[i*3+1] = frameY - basePose[i*3+1];
                    morph[i*3+2] = frameZ - basePose[i*3+2];
                }
                morphTargets.add(morph);
            }

            File seqOutFile = new File("../../../assets/races/humans/anim_" + seqId + ".gltf");
            exportGltf(basePose, totalVerts, merged[4], merged[5], merged[6], merged[4].length, merged[7], morphTargets, seqOutFile);
            System.out.println("Saved: " + seqOutFile.getAbsolutePath());
        }
    }

    private static void loadModelWithGroups(List<ModelDefinition> parts, ModelLoader loader, File cacheDir, int id) throws Exception {
        ModelDefinition m = loadModel(cacheDir, loader, id);
        if (m != null) {
            if (m.packedVertexGroups == null && m.getVertexGroups() != null) {
                int[] packed = new int[m.vertexCount];
                int[][] groups = m.getVertexGroups();
                for (int g = 0; g < groups.length; g++) {
                    if (groups[g] != null) for (int vi : groups[g]) if (vi < packed.length) packed[vi] = g;
                }
                m.packedVertexGroups = packed;
            }
            parts.add(m);
        }
    }

    private static void animateDirect(int[] wx, int[] wy, int[] wz, 
                                      int[] baseVX, int[] baseVY, int[] baseVZ,
                                      List<Integer> verts, int type, 
                                      int dx, int dy, int dz,
                                      int pivotX, int pivotY, int pivotZ) {
        
        // In OSRS, rotations wrap around the base pose pivot, but we must apply the rotation 
        // to the CURRENT working vertex (wx) because multiple bones can affect a vertex.
        // Wait, OSRS actually applies the rotation to the BASE vertex, and adds the delta.
        // Let's look at the AI's exact code again:
        
        if (type == 1) { // Type 1: Translation
            for (int vi : verts) { 
                wx[vi] += dx; 
                wy[vi] += dy; 
                wz[vi] += dz; 
            }
        } else if (type == 2) { // Type 2: Rotation
            int pitch = dx & 2047;
            int yaw   = dy & 2047;
            int roll  = dz & 2047;

            for (int vi : verts) {
                // The AI said: "1. Get the BASE coordinate relative to the pivot"
                // But pivotX/Y/Z provided by the cache is usually relative to the base pose anyway.
                int x = baseVX[vi] - pivotX;
                int y = baseVY[vi] - pivotY;
                int z = baseVZ[vi] - pivotZ;

                if (pitch != 0) {
                    int ny = (y * COS[pitch] - z * SIN[pitch]) >> 16;
                    int nz = (y * SIN[pitch] + z * COS[pitch]) >> 16;
                    y = ny; z = nz;
                }
                if (yaw != 0) {
                    int nx = (x * COS[yaw] + z * SIN[yaw]) >> 16;
                    int nz = (-x * SIN[yaw] + z * COS[yaw]) >> 16;
                    x = nx; z = nz;
                }
                if (roll != 0) {
                    int nx = (x * COS[roll] - y * SIN[roll]) >> 16;
                    int ny = (x * SIN[roll] + y * COS[roll]) >> 16;
                    x = nx; y = ny;
                }

                // AI said: "3. Calculate the difference (delta) from the original base position"
                int deltaX = (x + pivotX) - baseVX[vi];
                int deltaY = (y + pivotY) - baseVY[vi];
                int deltaZ = (z + pivotZ) - baseVZ[vi];

                // 4. Add the delta to the working frame array
                // BUT WAIT! If a vertex is in two groups, it will get moved twice.
                // This is actually how OSRS does skinning!
                wx[vi] += deltaX;
                wy[vi] += deltaY;
                wz[vi] += deltaZ;
            }
        } else if (type == 3) { // Type 3: Scaling
            int sx = (dx == 0) ? 128 : dx;
            int sy = (dy == 0) ? 128 : dy;
            int sz = (dz == 0) ? 128 : dz;

            for (int vi : verts) {
                int x = baseVX[vi] - pivotX;
                int y = baseVY[vi] - pivotY;
                int z = baseVZ[vi] - pivotZ;
                
                x = (x * sx) / 128;
                y = (y * sy) / 128;
                z = (z * sz) / 128;

                int deltaX = (x + pivotX) - baseVX[vi];
                int deltaY = (y + pivotY) - baseVY[vi];
                int deltaZ = (z + pivotZ) - baseVZ[vi];

                wx[vi] += deltaX;
                wy[vi] += deltaY;
                wz[vi] += deltaZ;
            }
        }
    }

    private static int[][] buildVertexGroups(int[] packed, int n) {
        int max=-1; for (int i=0;i<n;i++) if (packed[i]>max) max=packed[i];
        if (max<0) return new int[0][];
        int[] sizes=new int[max+1]; for (int i=0;i<n;i++) sizes[packed[i]]++;
        int[][] g=new int[max+1][]; int[] pos=new int[max+1];
        for (int i=0;i<=max;i++) if (sizes[i]>0) g[i]=new int[sizes[i]];
        for (int i=0;i<n;i++) { int gi=packed[i]; if (g[gi]!=null) g[gi][pos[gi]++]=i; }
        return g;
    }

    private static int[][] mergeModels(List<ModelDefinition> models) {
        int vt=0, ft=0; for (ModelDefinition m : models) { if (m==null||m.vertexX==null) continue; vt+=m.vertexCount; ft+=m.faceCount; }
        int[] vX=new int[vt],vY=new int[vt],vZ=new int[vt],vG=new int[vt];
        int[] fI1=new int[ft],fI2=new int[ft],fI3=new int[ft],fC=new int[ft];
        int vo=0,fo=0;
        for (ModelDefinition m : models) {
            if (m==null||m.vertexX==null) continue;
            for (int i=0;i<m.vertexCount;i++) {
                vX[vo+i]=m.vertexX[i]; vY[vo+i]=m.vertexY[i]; vZ[vo+i]=m.vertexZ[i];
                vG[vo+i]=(m.packedVertexGroups!=null)?m.packedVertexGroups[i]:0;
            }
            if (m.faceIndices1 != null) {
                for (int i=0;i<m.faceCount;i++) {
                    fI1[fo+i]=m.faceIndices1[i]+vo; fI2[fo+i]=m.faceIndices2[i]+vo; fI3[fo+i]=m.faceIndices3[i]+vo;
                    fC[fo+i]=(m.faceColors!=null&&i<m.faceColors.length)?(m.faceColors[i]&0xFFFF):0;
                }
                fo+=m.faceCount;
            }
            vo+=m.vertexCount;
        }
        return new int[][]{vX,vY,vZ,vG,fI1,fI2,fI3,fC};
    }

    private static void exportGltf(float[] base, int vC, int[] fI1, int[] fI2, int[] fI3, int fC, int[] fCol, List<float[]> frames, File out) throws Exception {
        float[] cols = new float[vC*3]; Arrays.fill(cols, 0.7f);
        for (int f=0;f<fC;f++) {
            float[] rgb = OsrsModelExporter.rsHslToRgb(fCol[f]);
            for (int vi : new int[]{fI1[f],fI2[f],fI3[f]}) { cols[vi*3]=rgb[0];cols[vi*3+1]=rgb[1];cols[vi*3+2]=rgb[2]; }
        }
        float bmnX=1e9f,bmnY=1e9f,bmnZ=1e9f,bmxX=-1e9f,bmxY=-1e9f,bmxZ=-1e9f;
        for (int i=0;i<vC;i++) {
            bmnX=Math.min(bmnX,base[i*3]);bmxX=Math.max(bmxX,base[i*3]);
            bmnY=Math.min(bmnY,base[i*3+1]);bmxY=Math.max(bmxY,base[i*3+1]);
            bmnZ=Math.min(bmnZ,base[i*3+2]);bmxZ=Math.max(bmxZ,base[i*3+2]);
        }
        List<float[]> mins = new ArrayList<>(), maxs = new ArrayList<>();
        for (float[] fr : frames) {
            float mX=1e9f, mY=1e9f, mZ=1e9f, XX=-1e9f, XY=-1e9f, XZ=-1e9f;
            for(int i=0; i<vC; i++) {
                // fr[i] now contains the DELTA, not the absolute position
                float dx=fr[i*3], dy=fr[i*3+1], dz=fr[i*3+2];
                mX=Math.min(mX,dx); XX=Math.max(XX,dx); mY=Math.min(mY,dy); XY=Math.max(XY,dy); mZ=Math.min(mZ,dz); XZ=Math.max(XZ,dz);
            }
            mins.add(new float[]{mX,mY,mZ}); maxs.add(new float[]{XX,XY,XZ});
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);
        writeLEFloats(dos, base); writeLEFloats(dos, cols);
        for (int i=0;i<fC;i++) { writeLEInt(dos,fI1[i]); writeLEInt(dos,fI2[i]); writeLEInt(dos,fI3[i]); }
        for (float[] fr : frames) { float[] d=new float[vC*3]; for(int i=0;i<vC*3;i++)d[i]=fr[i]; writeLEFloats(dos,d); }
        String b64 = Base64.getEncoder().encodeToString(baos.toByteArray());
        StringBuilder sb = new StringBuilder("{\"asset\":{\"version\":\"2.0\"},\"scene\":0,\"scenes\":[{\"nodes\":[0]}],\"nodes\":[{\"mesh\":0}],\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"COLOR_0\":1},\"indices\":2,\"targets\":[");
        for (int i=0;i<frames.size();i++) sb.append("{\"POSITION\":").append(3+i).append("}").append(i<frames.size()-1?",":"");
        sb.append("]}]}],\"accessors\":[{\"bufferView\":0,\"componentType\":5126,\"count\":").append(vC).append(",\"type\":\"VEC3\",\"min\":[").append(bmnX).append(",").append(bmnY).append(",").append(bmnZ).append("],\"max\":[").append(bmxX).append(",").append(bmxY).append(",").append(bmxZ).append("]},{\"bufferView\":1,\"componentType\":5126,\"count\":").append(vC).append(",\"type\":\"VEC3\"},{\"bufferView\":2,\"componentType\":5125,\"count\":").append(fC*3).append(",\"type\":\"SCALAR\"}");
        for (int i=0; i<frames.size(); i++) {
            float[] mn=mins.get(i), mx=maxs.get(i);
            sb.append(",{\"bufferView\":").append(3+i).append(",\"componentType\":5126,\"count\":").append(vC).append(",\"type\":\"VEC3\",\"min\":[").append(mn[0]).append(",").append(mn[1]).append(",").append(mn[2]).append("],\"max\":[").append(mx[0]).append(",").append(mx[1]).append(",").append(mx[2]).append("]}");
        }
        sb.append("],\"bufferViews\":[");
        int o=0; sb.append("{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(vC*12).append(",\"target\":34962}"); o+=vC*12;
        sb.append(",{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(vC*12).append(",\"target\":34962}"); o+=vC*12;
        sb.append(",{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(fC*12).append(",\"target\":34963}"); o+=fC*12;
        for (int i=0;i<frames.size();i++) { sb.append(",{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(vC*12).append("}"); o+=vC*12; }
        sb.append("],\"buffers\":[{\"byteLength\":").append(o).append(",\"uri\":\"data:application/octet-stream;base64,").append(b64).append("\"}]}");
        Files.write(out.toPath(), sb.toString().getBytes());
    }

    private static ModelDefinition loadModel(File dir, ModelLoader loader, int id) throws Exception {
        File f = new File(dir, "7/" + id + ".dat"); if (!f.exists()) return null;
        return loader.load(id, decompress(Files.readAllBytes(f.toPath())));
    }
    private static IndexData loadIndex(File dir, int id) throws Exception {
        IndexData d = new IndexData(); d.load(decompress(Files.readAllBytes(new File(dir, "255/" + id + ".dat").toPath()))); return d;
    }
    private static ArchiveFiles loadArchiveFiles(byte[] data, ArchiveData ad) throws Exception {
        byte[] decomp = decompress(data); ArchiveFiles files = new ArchiveFiles();
        for (FileData fd : ad.getFiles()) files.addFile(new FSFile(fd.getId()));
        files.loadContents(decomp); return files;
    }
    private static ArchiveData findArchive(IndexData index, int id) {
        for (ArchiveData ad : index.getArchives()) if (ad.getId()==id) return ad; return null;
    }
    private static byte[] decompress(byte[] data) throws IOException {
        if (data.length<5) return data; ByteBuffer b=ByteBuffer.wrap(data); int c=b.get()&0xFF; int cl=b.getInt();
        if (c==0) { byte[] o=new byte[cl]; b.get(o); return o; }
        int dl=b.getInt(); byte[] cd=new byte[data.length-9]; System.arraycopy(data,9,cd,0,cd.length);
        if (c==1) return BZip2.decompress(cd,cd.length); if (c==2) return GZip.decompress(cd,dl); return data;
    }
    private static void writeLEFloats(DataOutputStream d, float[] fs) throws IOException {
        for (float f : fs) { int i=Float.floatToRawIntBits(f); d.write(i&0xFF);d.write((i>>8)&0xFF);d.write((i>>16)&0xFF);d.write((i>>24)&0xFF); }
    }
    private static void writeLEInt(DataOutputStream d, int v) throws IOException {
        d.write(v&0xFF);d.write((v>>8)&0xFF);d.write((v>>16)&0xFF);d.write((v>>24)&0xFF);
    }
}