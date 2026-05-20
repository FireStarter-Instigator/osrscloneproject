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

/**
 * OSRS Animation Extractor — Improved with Arrow Removal and Pivot Fixes
 */
public class FrameExtractor {

    // OSRS fixed-point SIN/COS: 2048 units = 360°, values scaled by 65536
    private static final int[] SIN = new int[2048];
    private static final int[] COS = new int[2048];
    static {
        for (int i = 0; i < 2048; i++) {
            SIN[i] = (int)(65536.0 * Math.sin(i * Math.PI * 2.0 / 2048.0));
            COS[i] = (int)(65536.0 * Math.cos(i * Math.PI * 2.0 / 2048.0));
        }
    }

    // Default male kit IDs: hair, jaw, torso, arms, hands, legs, feet
    private static final int[] MALE_KIT_IDS = {0, 10, 18, 26, 33, 36, 42};

    public static void main(String[] args) throws Exception {
        // Paths relative to src/exporter where mvn exec:java runs
        File cacheDir = args.length > 0 ? new File(args[0]) : new File("../../cache");
        System.out.println("Cache: " + cacheDir.getAbsolutePath());

        // 2013 cache index layout: 0=Frames, 1=Framemaps(skeletons), 2=Configs
        IndexData index0 = loadIndex(cacheDir, 0);
        IndexData index1 = loadIndex(cacheDir, 1);
        IndexData index2 = loadIndex(cacheDir, 2);

        // ── Build merged player mesh ──────────────────────────────────────────
        System.out.println("Building player mesh...");
        ModelLoader modelLoader = new ModelLoader();
        List<ModelDefinition> parts = new ArrayList<>();

        // Head / direction arrow (Re-enabled after verifying culprit was in feet)
        loadModelWithGroups(parts, modelLoader, cacheDir, 215);

        // Body kit models
        ArchiveData ad3 = findArchive(index2, 3);
        byte[] kitData = Files.readAllBytes(new File(cacheDir, "2/3.dat").toPath());
        ArchiveFiles kitFiles = loadArchiveFiles(kitData, ad3);

        for (int kitId : MALE_KIT_IDS) {
            FSFile f = kitFiles.findFile(kitId);
            if (f == null) { System.out.println("  Kit " + kitId + " not found"); continue; }
            ByteBuffer buf = ByteBuffer.wrap(f.getContents());
            while (buf.hasRemaining()) {
                int op = buf.get() & 0xFF;
                if (op == 0) break;
                else if (op == 1) buf.get();
                else if (op == 2) {
                    int count = buf.get() & 0xFF;
                    for (int i = 0; i < count; i++) {
                        int mid = buf.getShort() & 0xFFFF;
                        System.out.println("  Kit " + kitId + " -> model " + mid);
                        loadModelWithGroups(parts, modelLoader, cacheDir, mid);
                    }
                } else if (op == 3) { /* skip */ }
                else if (op >= 40 && op < 60) { buf.getInt(); }
                else if (op == 60) { int n = buf.get()&0xFF; for(int i=0;i<n;i++) buf.getShort(); }
            }
        }

        int[][] merged  = mergeModels(parts);
        int[] vX=merged[0], vY=merged[1], vZ=merged[2], vGrp=merged[3];
        int[] fI1=merged[4], fI2=merged[5], fI3=merged[6], fCol=merged[7];
        int totalVerts = vX.length, totalFaces = fI1.length;
        System.out.println("Merged: " + totalVerts + " verts, " + totalFaces + " faces");

        // Remove the embedded directional arrow triangle
        System.out.println("Removing arrow...");
        removeArrowFace(vX, vY, vZ, vGrp, fI1, fI2, fI3, fCol, totalFaces);

        // Diagnostics: print group distribution
        int[][] vertexGroups = buildVertexGroups(vGrp, totalVerts);
        System.out.println("Vertex groups: " + vertexGroups.length);

        // FIX 2: Bake full coordinate transform at export time.
        // OSRS native character forward is +Z. 
        // We flip Y for standard engine convention (Up is positive Y).
        // Standard OSRS scale is 128 units = 1 tile.
        float[] basePose = new float[totalVerts * 3];
        for (int i = 0; i < totalVerts; i++) {
            basePose[i*3]   =  vX[i] / 128f;
            basePose[i*3+1] = -vY[i] / 128f;
            basePose[i*3+2] =  vZ[i] / 128f;
        }

        // ── Load sequences ────────────────────────────────────────────────────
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

        ArchiveData ad12 = findArchive(index2, 12);
        byte[] seqDataBytes = Files.readAllBytes(new File(cacheDir, "2/12.dat").toPath());
        ArchiveFiles seqFiles = loadArchiveFiles(seqDataBytes, ad12);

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
                FrameDefinition frame  = frameLoader.load(map, fileId, fData);

                int[] wx = vX.clone(), wy = vY.clone(), wz = vZ.clone();

                for (int i = 0; i < frame.translator_x.length; i++) {
                    int label = frame.indexFrameIds[i];
                    if (label >= map.types.length || label >= map.frameMaps.length) continue;

                    int type       = map.types[label];
                    int[] labelGrps = map.frameMaps[label];
                    if (labelGrps == null || labelGrps.length == 0) continue;

                    // FIX 1: Collect ALL vertices for ALL groups of this label FIRST
                    List<Integer> allLabelVerts = new ArrayList<>();
                    for (int grp : labelGrps) {
                        if (grp < vertexGroups.length && vertexGroups[grp] != null) {
                            for (int vi : vertexGroups[grp]) allLabelVerts.add(vi);
                        }
                    }
                    if (allLabelVerts.isEmpty()) continue;

                    animateDirect(wx, wy, wz, allLabelVerts, type,
                        frame.translator_x[i], frame.translator_y[i], frame.translator_z[i]);
                }

                // FIX 2: Apply same baked transform to morph frame
                float[] morph = new float[totalVerts * 3];
                for (int i = 0; i < totalVerts; i++) {
                    morph[i*3]   =  wx[i] / 128f;
                    morph[i*3+1] = -wy[i] / 128f;
                    morph[i*3+2] =  wz[i] / 128f;
                }
                morphTargets.add(morph);
            }

            File seqOutFile = new File("../../assets/races/humans/anim_" + seqId + ".gltf");
            seqOutFile.getParentFile().mkdirs();
            exportGltf(basePose, totalVerts, fI1, fI2, fI3, totalFaces, fCol, morphTargets, seqOutFile);
            System.out.println("Saved: " + seqOutFile.getAbsolutePath());
        }
    }

    private static void animateDirect(int[] wx, int[] wy, int[] wz,
                                       List<Integer> verts,
                                       int type, int dx, int dy, int dz) {
        if (verts.isEmpty()) return;

        if (type == 0) {
            for (int vi : verts) { wx[vi] += dx; wy[vi] += dy; wz[vi] += dz; }
        } else if (type == 1) {
            // Rotation around the LIMB centroid
            long cx = 0, cy = 0, cz = 0;
            for (int vi : verts) { cx += wx[vi]; cy += wy[vi]; cz += wz[vi]; }
            cx /= verts.size(); cy /= verts.size(); cz /= verts.size();

            int pitch = dx & 2047;
            int yaw   = dy & 2047;
            int roll  = dz & 2047;

            for (int vi : verts) {
                int x = wx[vi] - (int)cx;
                int y = wy[vi] - (int)cy;
                int z = wz[vi] - (int)cz;

                if (pitch != 0) {
                    int ny = (y * COS[pitch] - z * SIN[pitch]) >> 16;
                    int nz = (y * SIN[pitch] + z * COS[pitch]) >> 16;
                    y = ny; z = nz;
                }
                if (yaw != 0) {
                    int nx = ( x * COS[yaw] + z * SIN[yaw]) >> 16;
                    int nz = (-x * SIN[yaw] + z * COS[yaw]) >> 16;
                    x = nx; z = nz;
                }
                if (roll != 0) {
                    int nx = (x * COS[roll] - y * SIN[roll]) >> 16;
                    int ny = (x * SIN[roll] + y * COS[roll]) >> 16;
                    x = nx; y = ny;
                }

                wx[vi] = x + (int)cx;
                wy[vi] = y + (int)cy;
                wz[vi] = z + (int)cz;
            }
        } else if (type == 2) {
            // Scale around centroid
            long cx = 0, cy = 0, cz = 0;
            for (int vi : verts) { cx += wx[vi]; cy += wy[vi]; cz += wz[vi]; }
            cx /= verts.size(); cy /= verts.size(); cz /= verts.size();
            for (int vi : verts) {
                wx[vi] = (int)(cx + (long)(wx[vi] - cx) * dx / 128);
                wy[vi] = (int)(cy + (long)(wy[vi] - cy) * dy / 128);
                wz[vi] = (int)(cz + (long)(wz[vi] - cz) * dz / 128);
            }
        }
    }

    private static void loadModelWithGroups(List<ModelDefinition> parts,
                                             ModelLoader loader,
                                             File cacheDir, int id) throws Exception {
        ModelDefinition m = loadModel(cacheDir, loader, id);
        if (m == null) return;

        int[][] groups2d = m.getVertexGroups();
        if (groups2d != null && groups2d.length > 0) {
            int[] packed = new int[m.vertexCount];
            for (int g = 0; g < groups2d.length; g++) {
                if (groups2d[g] == null) continue;
                for (int vi : groups2d[g]) {
                    if (vi >= 0 && vi < packed.length) packed[vi] = g;
                }
            }
            m.packedVertexGroups = packed;
        } else if (m.packedVertexGroups == null) {
            m.packedVertexGroups = new int[m.vertexCount];
        }

        parts.add(m);
    }

    private static int[][] buildVertexGroups(int[] packed, int n) {
        int max = -1;
        for (int i = 0; i < n; i++) if (packed[i] > max) max = packed[i];
        if (max < 0) return new int[0][];

        int[] sizes = new int[max + 1];
        for (int i = 0; i < n; i++) sizes[packed[i]]++;

        int[][] g = new int[max + 1][];
        int[] pos = new int[max + 1];
        for (int i = 0; i <= max; i++) if (sizes[i] > 0) g[i] = new int[sizes[i]];
        for (int i = 0; i < n; i++) {
            int gi = packed[i];
            if (g[gi] != null) g[gi][pos[gi]++] = i;
        }
        return g;
    }

    private static int[][] mergeModels(List<ModelDefinition> models) {
        int vt = 0, ft = 0;
        for (ModelDefinition m : models) {
            if (m == null || m.vertexX == null) continue;
            vt += m.vertexCount;
            if (m.faceIndices1 != null) ft += m.faceCount;
        }

        int[] vX=new int[vt], vY=new int[vt], vZ=new int[vt], vG=new int[vt];
        int[] fI1=new int[ft], fI2=new int[ft], fI3=new int[ft], fC=new int[ft];
        int vo = 0, fo = 0;

        for (ModelDefinition m : models) {
            if (m == null || m.vertexX == null) continue;
            for (int i = 0; i < m.vertexCount; i++) {
                vX[vo+i] = m.vertexX[i];
                vY[vo+i] = m.vertexY[i];
                vZ[vo+i] = m.vertexZ[i];
                vG[vo+i] = (m.packedVertexGroups != null) ? m.packedVertexGroups[i] : 0;
            }
            if (m.faceIndices1 != null) {
                for (int i = 0; i < m.faceCount; i++) {
                    fI1[fo+i] = m.faceIndices1[i] + vo;
                    fI2[fo+i] = m.faceIndices2[i] + vo;
                    fI3[fo+i] = m.faceIndices3[i] + vo;
                    fC[fo+i]  = (m.faceColors != null && i < m.faceColors.length)
                        ? (m.faceColors[i] & 0xFFFF) : 0;
                }
                fo += m.faceCount;
            }
            vo += m.vertexCount;
        }
        return new int[][]{vX, vY, vZ, vG, fI1, fI2, fI3, fC};
    }

    private static void exportGltf(float[] base, int vC,
                                    int[] fI1, int[] fI2, int[] fI3, int fC,
                                    int[] fCol, List<float[]> frames, File out) throws Exception {
        int nF = frames.size();

        float[] cols = new float[vC * 3];
        Arrays.fill(cols, 0.7f);
        for (int f = 0; f < fC; f++) {
            float[] rgb = OsrsModelExporter.rsHslToRgb(fCol[f]);
            for (int vi : new int[]{fI1[f], fI2[f], fI3[f]}) {
                if (vi < vC) { cols[vi*3]=rgb[0]; cols[vi*3+1]=rgb[1]; cols[vi*3+2]=rgb[2]; }
            }
        }

        float bmnX=1e9f, bmnY=1e9f, bmnZ=1e9f, bmxX=-1e9f, bmxY=-1e9f, bmxZ=-1e9f;
        for (int i = 0; i < vC; i++) {
            bmnX=Math.min(bmnX,base[i*3]); bmxX=Math.max(bmxX,base[i*3]);
            bmnY=Math.min(bmnY,base[i*3+1]); bmxY=Math.max(bmxY,base[i*3+1]);
            bmnZ=Math.min(bmnZ,base[i*3+2]); bmxZ=Math.max(bmxZ,base[i*3+2]);
        }

        List<float[]> mins = new ArrayList<>(), maxs = new ArrayList<>();
        for (float[] fr : frames) {
            float mX=1e9f,mY=1e9f,mZ=1e9f, xX=-1e9f,xY=-1e9f,xZ=-1e9f;
            for (int i = 0; i < vC; i++) {
                float dx=fr[i*3]-base[i*3], dy=fr[i*3+1]-base[i*3+1], dz=fr[i*3+2]-base[i*3+2];
                mX=Math.min(mX,dx); xX=Math.max(xX,dx);
                mY=Math.min(mY,dy); xY=Math.max(xY,dy);
                mZ=Math.min(mZ,dz); xZ=Math.max(xZ,dz);
            }
            mins.add(new float[]{mX,mY,mZ}); maxs.add(new float[]{xX,xY,xZ});
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);
        writeLEFloats(dos, base);
        writeLEFloats(dos, cols);
        for (int i = 0; i < fC; i++) { writeLEInt(dos,fI1[i]); writeLEInt(dos,fI2[i]); writeLEInt(dos,fI3[i]); }
        for (float[] fr : frames) {
            float[] d = new float[vC * 3];
            for (int i = 0; i < vC*3; i++) d[i] = fr[i] - base[i];
            writeLEFloats(dos, d);
        }
        String b64 = Base64.getEncoder().encodeToString(baos.toByteArray());

        StringBuilder sb = new StringBuilder();
        sb.append("{\"asset\":{\"version\":\"2.0\"},\"scene\":0,");
        sb.append("\"scenes\":[{\"nodes\":[0]}],\"nodes\":[{\"mesh\":0}],");
        sb.append("\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"COLOR_0\":1},\"indices\":2,\"targets\":[");
        for (int i = 0; i < nF; i++) sb.append("{\"POSITION\":").append(3+i).append("}").append(i<nF-1?",":"");
        sb.append("]}]}],\"accessors\":[");
        sb.append("{\"bufferView\":0,\"componentType\":5126,\"count\":").append(vC)
          .append(",\"type\":\"VEC3\",\"min\":[").append(bmnX).append(",").append(bmnY).append(",").append(bmnZ)
          .append("],\"max\":[").append(bmxX).append(",").append(bmxY).append(",").append(bmxZ).append("]},");
        sb.append("{\"bufferView\":1,\"componentType\":5126,\"count\":").append(vC).append(",\"type\":\"VEC3\"},");
        sb.append("{\"bufferView\":2,\"componentType\":5125,\"count\":").append(fC*3).append(",\"type\":\"SCALAR\"}");
        for (int i = 0; i < nF; i++) {
            float[] mn=mins.get(i), mx=maxs.get(i);
            sb.append(",{\"bufferView\":").append(3+i).append(",\"componentType\":5126,\"count\":").append(vC)
              .append(",\"type\":\"VEC3\",\"min\":[").append(mn[0]).append(",").append(mn[1]).append(",").append(mn[2])
              .append("],\"max\":[").append(mx[0]).append(",").append(mx[1]).append(",").append(mx[2]).append("]}");
        }
        sb.append("],\"bufferViews\":[");
        int o = 0;
        sb.append("{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(vC*12).append(",\"target\":34962}"); o+=vC*12;
        sb.append(",{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(vC*12).append(",\"target\":34962}"); o+=vC*12;
        sb.append(",{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(fC*12).append(",\"target\":34963}"); o+=fC*12;
        for (int i = 0; i < nF; i++) {
            sb.append(",{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(vC*12).append("}");
            o += vC*12;
        }
        sb.append("],\"buffers\":[{\"byteLength\":").append(o)
          .append(",\"uri\":\"data:application/octet-stream;base64,").append(b64).append("\"}]}");

        Files.write(out.toPath(), sb.toString().getBytes());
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

    private static ArchiveFiles loadArchiveFiles(byte[] data, ArchiveData ad) throws Exception {
        byte[] decomp = decompress(data);
        ArchiveFiles files = new ArchiveFiles();
        for (FileData fd : ad.getFiles()) files.addFile(new FSFile(fd.getId()));
        files.loadContents(decomp);
        return files;
    }

    private static ArchiveData findArchive(IndexData index, int id) {
        for (ArchiveData ad : index.getArchives()) if (ad.getId() == id) return ad;
        return null;
    }

    private static byte[] decompress(byte[] data) throws IOException {
        if (data.length < 5) return data;
        ByteBuffer b = ByteBuffer.wrap(data);
        int c = b.get() & 0xFF, cl = b.getInt();
        if (c == 0) { byte[] o = new byte[cl]; b.get(o); return o; }
        int dl = b.getInt();
        byte[] cd = new byte[data.length - 9];
        System.arraycopy(data, 9, cd, 0, cd.length);
        if (c == 1) return BZip2.decompress(cd, cd.length);
        if (c == 2) return GZip.decompress(cd, dl);
        return data;
    }

    private static void writeLEFloats(DataOutputStream d, float[] fs) throws IOException {
        for (float f : fs) {
            int i = Float.floatToRawIntBits(f);
            d.write(i&0xFF); d.write((i>>8)&0xFF); d.write((i>>16)&0xFF); d.write((i>>24)&0xFF);
        }
    }

    private static void writeLEInt(DataOutputStream d, int v) throws IOException {
        d.write(v&0xFF); d.write((v>>8)&0xFF); d.write((v>>16)&0xFF); d.write((v>>24)&0xFF);
    }

    /**
     * Removes all faces that use vertices in Group 0 (the static root bone) 
     * if they are near the floor and centered.
     */
    private static void removeArrowFace(int[] vX, int[] vY, int[] vZ,
                                         int[] vGrp,
                                         int[] fI1, int[] fI2, int[] fI3,
                                         int[] fCol, int totalFaces) {
        int removedCount = 0;

        for (int f = 0; f < totalFaces; f++) {
            int a = fI1[f], b = fI2[f], c = fI3[f];
            if (a >= vX.length || b >= vX.length || c >= vX.length) continue;

            // Check if any vertex in the face belongs to Group 0
            // AND the face is near the floor / centered
            boolean hasGroup0 = (vGrp[a] == 0 || vGrp[b] == 0 || vGrp[c] == 0);
            
            int mnY = Math.min(vY[a], Math.min(vY[b], vY[c]));
            int mxY = Math.max(vY[a], Math.max(vY[b], vY[c]));
            int mnX = Math.min(vX[a], Math.min(vX[b], vX[c]));
            int mxX = Math.max(vX[a], Math.max(vX[b], vX[c]));

            boolean nearFloor = (mnY > -50 && mxY < 50);
            boolean straddles = (mnX < -2 && mxX > 2);
            boolean isGrey = ((fCol[f] & 0xFFFF) == 61);

            if (hasGroup0 && (nearFloor || straddles || isGrey)) {
                System.out.printf("  Nuked Group-0 face %d (color=%d, X=[%d,%d], Y=[%d,%d])%n",
                    f, fCol[f] & 0xFFFF, mnX, mxX, mnY, mxY);
                fI2[f] = fI1[f];
                fI3[f] = fI1[f];
                removedCount++;
            }
        }

        if (removedCount > 0) {
            System.out.println("  Total artifact faces removed: " + removedCount);
        } else {
            System.out.println("  WARNING: No Group-0 artifacts found.");
        }
    }

    private static void debugFloorFaces(int[] vX, int[] vY, int[] vZ,
                                         int[] fI1, int[] fI2, int[] fI3,
                                         int totalFaces) {
        System.out.println("  Floor-level faces (|y|<50 for all verts):");
        for (int f = 0; f < totalFaces; f++) {
            int a=fI1[f], b=fI2[f], c=fI3[f];
            if (a>=vX.length||b>=vX.length||c>=vX.length) continue;
            if (Math.abs(vY[a])>50||Math.abs(vY[b])>50||Math.abs(vY[c])>50) continue;
            int spanX=Math.max(vX[a],Math.max(vX[b],vX[c]))-Math.min(vX[a],Math.min(vX[b],vX[c]));
            int spanZ=Math.max(vZ[a],Math.max(vZ[b],vZ[c]))-Math.min(vZ[a],Math.min(vZ[b],vZ[c]));
            System.out.printf("    face %4d spanXZ=%4d A=(%4d,%3d,%4d) B=(%4d,%3d,%4d) C=(%4d,%3d,%4d)%n",
                f,spanX+spanZ,vX[a],vY[a],vZ[a],vX[b],vY[b],vZ[b],vX[c],vY[c],vZ[c]);
        }
    }
}