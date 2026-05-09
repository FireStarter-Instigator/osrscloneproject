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

    // -----------------------------------------------------------------------
    // OSRS sine / cosine lookup table.
    // 2048 steps per full revolution; values scaled to 65536 (fixed-point 16).
    // -----------------------------------------------------------------------
    private static final int[] SIN = new int[2048];
    private static final int[] COS = new int[2048];
    static {
        for (int i = 0; i < 2048; i++) {
            SIN[i] = (int)(65536.0 * Math.sin(i * Math.PI * 2.0 / 2048.0));
            COS[i] = (int)(65536.0 * Math.cos(i * Math.PI * 2.0 / 2048.0));
        }
    }

    // Male kit IDs for the 2013-02-22 cache.
    private static final int[] MALE_KIT_IDS = {0, 10, 18, 26, 33, 36, 42};

    // -----------------------------------------------------------------------
    // Entry point
    // -----------------------------------------------------------------------
    public static void main(String[] args) throws Exception {
        File cacheDir = args.length > 0 ? new File(args[0]) : new File("../../../extracted_files/cache");
        File outFile  = args.length > 1 ? new File(args[1]) : new File("../../../player_walk.gltf");
        System.out.println("Cache: " + cacheDir.getAbsolutePath());

        // ── 2013 CACHE INDEX LAYOUT ─────────────────────────────────────────
        //   Index 0  →  Frames  (animation keyframes)
        //   Index 1  →  Skeletons / Framemaps  (bone definitions)
        //   Index 2  →  Configs  (sequences, kit definitions, …)
        // ───────────────────────────────────────────────────────────────────
        IndexData index0 = loadIndex(cacheDir, 0);  // Frames
        IndexData index1 = loadIndex(cacheDir, 1);  // Skeletons
        IndexData index2 = loadIndex(cacheDir, 2);  // Configs

        // ── Build merged player mesh ────────────────────────────────────────
        System.out.println("Building base player mesh...");
        ModelLoader modelLoader = new ModelLoader();
        List<ModelDefinition> parts = new ArrayList<>();

        // Base head (model 215)
        loadModelWithGroups(parts, modelLoader, cacheDir, 215);

        // Kit models: read kit opcodes from Index 2 / archive 3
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
                if      (op == 1)                       { buf.get(); }
                else if (op == 2) {
                    int count = buf.get() & 0xFF;
                    for (int i = 0; i < count; i++) {
                        int mid = buf.getShort() & 0xFFFF;
                        System.out.println("  kit " + kitId + " -> model " + mid);
                        loadModelWithGroups(parts, modelLoader, cacheDir, mid);
                    }
                }
                else if (op == 3)                       { /* no payload */ }
                else if (op >= 40 && op < 60)           { buf.getInt(); }
                else if (op == 60)                      { int n = buf.get() & 0xFF; for (int i = 0; i < n; i++) buf.getShort(); }
            }
        }

        // ── Merge all parts into flat arrays ────────────────────────────────
        int[][] merged   = mergeModels(parts);
        int[] vX  = merged[0], vY  = merged[1], vZ  = merged[2], vGrp = merged[3];
        int[] fI1 = merged[4], fI2 = merged[5], fI3 = merged[6], fCol = merged[7];
        int totalVerts = vX.length;
        int totalFaces = fI1.length;
        System.out.printf("Merged: %d vertices, %d faces%n", totalVerts, totalFaces);

        // ── Build vertex-group lookup: groupId → int[] of vertex indices ─────
        //
        //   packedVertexGroups[vi] = bone group ID that vertex vi belongs to.
        //   All parts share the same skeleton, so their group IDs are global
        //   bone IDs and must NOT be offset when merging.
        int[][] vertexGroups = buildVertexGroups(vGrp, totalVerts);
        System.out.println("Bone groups found: " + vertexGroups.length);
        int nonEmptyGroups = 0;
        for (int[] g : vertexGroups) if (g != null && g.length > 0) nonEmptyGroups++;
        System.out.println("Non-empty groups : " + nonEmptyGroups);
        if (nonEmptyGroups <= 1) {
            System.err.println("WARNING: Only group 0 is populated.  packedVertexGroups may be");
            System.err.println("         missing from the model data.  Rotation will have no effect");
            System.err.println("         on individual limbs; only root translations will be visible.");
        }

        // ── Base pose (T-pose) in GLTF space ───────────────────────────────
        //   OSRS coords: Y is UP in the cache but DOWN in the model (y=0 at head).
        //   Flip Y.  Scale from integer OSRS units to tiles (1 tile = 128 units).
        float[] basePose = new float[totalVerts * 3];
        for (int i = 0; i < totalVerts; i++) {
            basePose[i*3    ] =  vX[i] / 128f;
            basePose[i*3 + 1] = -vY[i] / 128f;
            basePose[i*3 + 2] =  vZ[i] / 128f;
        }

        // ── Load Sequence 819 (male walk) from Index 2 / archive 12 ─────────
        System.out.println("Loading sequence 819 (walk)...");
        ArchiveData ad12 = findArchive(index2, 12);
        byte[] seqData = Files.readAllBytes(new File(cacheDir, "2/12.dat").toPath());
        ArchiveFiles seqFiles = loadArchiveFiles(seqData, ad12);
        FSFile seqFile = seqFiles.findFile(819);
        if (seqFile == null) throw new RuntimeException("Sequence 819 not found in archive 12");
        SequenceDefinition walk = new SequenceLoader().load(819, seqFile.getContents());
        System.out.println("Walk cycle: " + walk.getFrameIDs().length + " frames");

        // ── Animate: produce one morph-target per walk frame ────────────────
        List<float[]> morphTargets = new ArrayList<>();
        FrameLoader     frameLoader = new FrameLoader();
        FramemapLoader  mapLoader   = new FramemapLoader();

        for (int frameId : walk.getFrameIDs()) {
            int archId = frameId >> 16;       // upper 16 bits = archive inside Index 0
            int fileId = frameId & 0xFFFF;    // lower 16 bits = file inside that archive

            // Guard: archive may not exist for every frameId
            ArchiveData frameArch = findArchive(index0, archId);
            if (frameArch == null) {
                System.out.println("  frameId=" + frameId + " -> archive " + archId + " not found, using T-pose");
                morphTargets.add(basePose.clone());
                continue;
            }

            byte[] aData  = Files.readAllBytes(new File(cacheDir, "0/" + archId + ".dat").toPath());
            ArchiveFiles aFiles = loadArchiveFiles(aData, frameArch);
            FSFile fFile = aFiles.findFile(fileId);
            if (fFile == null) {
                System.out.println("  frameId=" + frameId + " -> file " + fileId + " not found, using T-pose");
                morphTargets.add(basePose.clone());
                continue;
            }
            byte[] fData = fFile.getContents();

            // The first two bytes of a frame file are the skeleton (framemap) ID.
            int mapId = ((fData[0] & 0xFF) << 8) | (fData[1] & 0xFF);

            // Load the skeleton from Index 1.
            byte[] mData = Files.readAllBytes(new File(cacheDir, "1/" + mapId + ".dat").toPath());
            FramemapDefinition map   = mapLoader.load(mapId, decompress(mData));
            FrameDefinition    frame = frameLoader.load(map, fileId, fData);

            System.out.printf("  frameId=%d  archId=%d  fileId=%d  mapId=%d  transforms=%d%n",
                    frameId, archId, fileId, mapId, frame.translator_x.length);

            // Start from the T-pose for each frame
            int[] wx = vX.clone(), wy = vY.clone(), wz = vZ.clone();

            for (int i = 0; i < frame.translator_x.length; i++) {
                int label = frame.indexFrameIds[i];
                if (label >= map.types.length || label >= map.frameMaps.length) continue;

                int   type        = map.types[label];
                int[] labelGroups = map.frameMaps[label];
                if (labelGroups == null) continue;

                // Collect ALL vertices for this label across all its bone groups.
                // All of them are transformed together by a single call so that
                // type-2 (scale) computes the correct combined centroid.
                List<Integer> labelVerts = new ArrayList<>();
                for (int grp : labelGroups) {
                    if (grp < vertexGroups.length && vertexGroups[grp] != null)
                        for (int vi : vertexGroups[grp]) labelVerts.add(vi);
                }
                if (labelVerts.isEmpty()) continue;

                animateDirect(wx, wy, wz, labelVerts, type,
                        frame.translator_x[i], frame.translator_y[i], frame.translator_z[i]);
            }

            // Convert working-copy back to GLTF-space floats
            float[] morph = new float[totalVerts * 3];
            for (int i = 0; i < totalVerts; i++) {
                morph[i*3    ] =  wx[i] / 128f;
                morph[i*3 + 1] = -wy[i] / 128f;
                morph[i*3 + 2] =  wz[i] / 128f;
            }
            morphTargets.add(morph);
        }

        System.out.println("Exporting " + morphTargets.size() + " morph targets...");
        exportGltf(basePose, totalVerts, fI1, fI2, fI3, totalFaces, fCol, morphTargets, outFile);
        System.out.println("Done: " + outFile.getAbsolutePath());
    }

    // -----------------------------------------------------------------------
    // loadModelWithGroups
    //
    // Loads a ModelDefinition and guarantees that packedVertexGroups is
    // populated before the model is added to the merge list.
    //
    // The 2013 cache stores bone assignments per-vertex in packedVertexGroups.
    // If the RuneLite loader puts them in the 2-D getVertexGroups() form
    // instead, we invert that here.  If both are absent the model has no
    // skeleton binding and all its vertices will end up in group 0.
    // -----------------------------------------------------------------------
    private static void loadModelWithGroups(List<ModelDefinition> parts,
                                            ModelLoader loader, File cacheDir, int id) throws Exception {
        ModelDefinition m = loadModel(cacheDir, loader, id);
        if (m == null) return;

        if (m.packedVertexGroups == null) {
            int[][] groups = m.getVertexGroups();
            if (groups != null) {
                // Invert the group→vertices map into a vertex→group map.
                int[] packed = new int[m.vertexCount];  // default 0 = "unbound"
                for (int g = 0; g < groups.length; g++) {
                    if (groups[g] == null) continue;
                    for (int vi : groups[g]) {
                        if (vi < packed.length) packed[vi] = g;
                    }
                }
                m.packedVertexGroups = packed;
            } else {
                // No bone data at all – warn once; all vertices end up in group 0.
                System.err.println("WARNING: Model " + id + " has no vertex-group data.");
            }
        }

        parts.add(m);
    }

    // -----------------------------------------------------------------------
    // animateDirect  –  apply a single OSRS transform to a list of vertices
    //
    // Transform types (from the OSRS framemap):
    //   0 = Translation  : add (dx, dy, dz) to each vertex
    //   1 = Rotation     : rotate each vertex around the model ORIGIN (0,0,0)
    //   2 = Scale        : scale each vertex relative to its group's centroid
    //
    // CRITICAL NOTE ON TYPE 1 (Rotation):
    //   The OSRS animation engine rotates vertices around (0,0,0) – the model's
    //   local origin – NOT around the centroid of the affected vertex group.
    //   Using the centroid as the pivot makes each limb rotate around its own
    //   middle, producing almost no visible motion (vertices close to the
    //   centroid barely move).  Rotating around origin produces the full
    //   limb-swing arc because the limb is spatially distant from the character
    //   root.
    //
    //   The rotation angles arrive as OSRS angular units (0–2047 per revolution)
    //   and index directly into the SIN/COS lookup table.  Axes:
    //     dx  = pitch  (rotation around X, acting in the YZ plane)
    //     dy  = yaw    (rotation around Y, acting in the XZ plane)
    //     dz  = roll   (rotation around Z, acting in the XY plane)
    // -----------------------------------------------------------------------
    private static void animateDirect(int[] wx, int[] wy, int[] wz,
                                      List<Integer> verts, int type,
                                      int dx, int dy, int dz) {
        if (type == 0) {
            // ── Translation ─────────────────────────────────────────────────
            for (int vi : verts) {
                wx[vi] += dx;
                wy[vi] += dy;
                wz[vi] += dz;
            }

        } else if (type == 1) {
            // ── Rotation around MODEL ORIGIN (0,0,0) ────────────────────────
            //
            // This exactly mirrors the OSRS client's Model.animate() method.
            // Do NOT subtract/add a centroid here.
            int pitch = dx & 2047;
            int yaw   = dy & 2047;
            int roll  = dz & 2047;

            for (int vi : verts) {
                int x = wx[vi], y = wy[vi], z = wz[vi];

                // Pitch: rotate around the X axis (YZ plane)
                if (pitch != 0) {
                    int ny = (y * COS[pitch] - z * SIN[pitch]) >> 16;
                    int nz = (y * SIN[pitch] + z * COS[pitch]) >> 16;
                    y = ny; z = nz;
                }
                // Yaw: rotate around the Y axis (XZ plane)
                if (yaw != 0) {
                    int nx = ( x * COS[yaw] + z * SIN[yaw]) >> 16;
                    int nz = (-x * SIN[yaw] + z * COS[yaw]) >> 16;
                    x = nx; z = nz;
                }
                // Roll: rotate around the Z axis (XY plane)
                if (roll != 0) {
                    int nx = (x * COS[roll] - y * SIN[roll]) >> 16;
                    int ny = (x * SIN[roll] + y * COS[roll]) >> 16;
                    x = nx; y = ny;
                }

                wx[vi] = x; wy[vi] = y; wz[vi] = z;
            }

        } else if (type == 2) {
            // ── Scale (relative to group centroid) ──────────────────────────
            //
            // dx/dy/dz are scale factors in 128ths (128 = 1.0×).
            // Unlike rotation, scaling naturally uses the group's own centroid
            // as its reference point.
            long cx = 0, cy = 0, cz = 0;
            for (int vi : verts) { cx += wx[vi]; cy += wy[vi]; cz += wz[vi]; }
            cx /= verts.size(); cy /= verts.size(); cz /= verts.size();

            for (int vi : verts) {
                wx[vi] = (int)(cx + (long)(wx[vi] - cx) * dx / 128);
                wy[vi] = (int)(cy + (long)(wy[vi] - cy) * dy / 128);
                wz[vi] = (int)(cz + (long)(wz[vi] - cz) * dz / 128);
            }
        }
        // Unknown types are silently ignored (safe fallback).
    }

    // -----------------------------------------------------------------------
    // buildVertexGroups
    //
    // Converts the flat packed[] array (vertex → group ID) into the inverse:
    //   vertexGroups[groupId] = int[] of vertex indices in that group.
    // -----------------------------------------------------------------------
    private static int[][] buildVertexGroups(int[] packed, int n) {
        int max = -1;
        for (int i = 0; i < n; i++) if (packed[i] > max) max = packed[i];
        if (max < 0) return new int[0][];

        int[] sizes = new int[max + 1];
        for (int i = 0; i < n; i++) sizes[packed[i]]++;

        int[][] g   = new int[max + 1][];
        int[]   pos = new int[max + 1];
        for (int i = 0; i <= max; i++) if (sizes[i] > 0) g[i] = new int[sizes[i]];
        for (int i = 0; i < n; i++) {
            int gi = packed[i];
            if (g[gi] != null) g[gi][pos[gi]++] = i;
        }
        return g;
    }

    // -----------------------------------------------------------------------
    // mergeModels
    //
    // Flattens all model parts into shared vertex / face arrays.
    //
    // Vertex-group IDs are carried over as-is from each part's
    // packedVertexGroups because all parts share the same player skeleton;
    // group 0 in the head model refers to the same bone as group 0 in the
    // torso model.  No offset is applied.
    //
    // Vertex indices in face triples are rebased by the running vertex offset
    // so they remain valid after merging.
    // -----------------------------------------------------------------------
    private static int[][] mergeModels(List<ModelDefinition> models) {
        int vt = 0, ft = 0;
        for (ModelDefinition m : models) {
            if (m == null || m.vertexX == null) continue;
            vt += m.vertexCount;
            if (m.faceIndices1 != null) ft += m.faceCount;  // guard null face arrays
        }

        int[] vX  = new int[vt], vY  = new int[vt], vZ  = new int[vt], vG  = new int[vt];
        int[] fI1 = new int[ft], fI2 = new int[ft], fI3 = new int[ft], fC  = new int[ft];
        int vo = 0, fo = 0;

        for (ModelDefinition m : models) {
            if (m == null || m.vertexX == null) continue;

            for (int i = 0; i < m.vertexCount; i++) {
                vX[vo + i] = m.vertexX[i];
                vY[vo + i] = m.vertexY[i];
                vZ[vo + i] = m.vertexZ[i];
                vG[vo + i] = (m.packedVertexGroups != null) ? m.packedVertexGroups[i] : 0;
            }

            if (m.faceIndices1 != null) {
                for (int i = 0; i < m.faceCount; i++) {
                    fI1[fo + i] = m.faceIndices1[i] + vo;
                    fI2[fo + i] = m.faceIndices2[i] + vo;
                    fI3[fo + i] = m.faceIndices3[i] + vo;
                    fC [fo + i] = (m.faceColors != null && i < m.faceColors.length)
                                ? (m.faceColors[i] & 0xFFFF) : 0;
                }
                fo += m.faceCount;
            }
            vo += m.vertexCount;
        }
        return new int[][]{vX, vY, vZ, vG, fI1, fI2, fI3, fC};
    }

    // -----------------------------------------------------------------------
    // exportGltf
    //
    // Writes a GLTF 2.0 file with morph targets (Little-Endian binary blob).
    // Each morph target is stored as a POSITION displacement (delta from base).
    // -----------------------------------------------------------------------
    private static void exportGltf(float[] base, int vC,
                                   int[] fI1, int[] fI2, int[] fI3, int fC,
                                   int[] fCol, List<float[]> frames, File out) throws Exception {
        int nF = frames.size();

        // Vertex colours (flat HSL → RGB, written per-vertex)
        float[] cols = new float[vC * 3];
        Arrays.fill(cols, 0.7f);
        for (int f = 0; f < fC; f++) {
            float[] rgb = OsrsModelExporter.rsHslToRgb(fCol[f]);
            for (int vi : new int[]{fI1[f], fI2[f], fI3[f]}) {
                if (vi < vC) { cols[vi*3] = rgb[0]; cols[vi*3+1] = rgb[1]; cols[vi*3+2] = rgb[2]; }
            }
        }

        // Base AABB
        float mnX= 1e9f,mnY= 1e9f,mnZ= 1e9f;
        float mxX=-1e9f,mxY=-1e9f,mxZ=-1e9f;
        for (int i = 0; i < vC; i++) {
            mnX=Math.min(mnX,base[i*3]); mxX=Math.max(mxX,base[i*3]);
            mnY=Math.min(mnY,base[i*3+1]); mxY=Math.max(mxY,base[i*3+1]);
            mnZ=Math.min(mnZ,base[i*3+2]); mxZ=Math.max(mxZ,base[i*3+2]);
        }

        // Binary buffer: [positions] [colours] [indices] [delta0] [delta1] …
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);
        writeLEFloats(dos, base);
        writeLEFloats(dos, cols);
        for (int i = 0; i < fC; i++) { writeLEInt(dos, fI1[i]); writeLEInt(dos, fI2[i]); writeLEInt(dos, fI3[i]); }
        for (float[] fr : frames) {
            float[] delta = new float[vC * 3];
            for (int i = 0; i < vC * 3; i++) delta[i] = fr[i] - base[i];
            writeLEFloats(dos, delta);
        }
        String b64 = Base64.getEncoder().encodeToString(baos.toByteArray());

        // JSON
        StringBuilder sb = new StringBuilder();
        sb.append("{\"asset\":{\"version\":\"2.0\"},\"scene\":0,\"scenes\":[{\"nodes\":[0]}],\"nodes\":[{\"mesh\":0}],");
        sb.append("\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"COLOR_0\":1},\"indices\":2,\"targets\":[");
        for (int i = 0; i < nF; i++) sb.append("{\"POSITION\":").append(3+i).append("}").append(i < nF-1 ? "," : "");
        sb.append("]}]}],\"accessors\":[");
        sb.append("{\"bufferView\":0,\"componentType\":5126,\"count\":").append(vC)
          .append(",\"type\":\"VEC3\",\"min\":[").append(mnX).append(",").append(mnY).append(",").append(mnZ)
          .append("],\"max\":[").append(mxX).append(",").append(mxY).append(",").append(mxZ).append("]},");
        sb.append("{\"bufferView\":1,\"componentType\":5126,\"count\":").append(vC).append(",\"type\":\"VEC3\"},");
        sb.append("{\"bufferView\":2,\"componentType\":5125,\"count\":").append(fC*3).append(",\"type\":\"SCALAR\"}");
        for (int i = 0; i < nF; i++) {
            sb.append(",{\"bufferView\":").append(3+i)
              .append(",\"componentType\":5126,\"count\":").append(vC).append(",\"type\":\"VEC3\"}");
        }
        sb.append("],\"bufferViews\":[");
        int o = 0;
        sb.append("{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(vC*12).append(",\"target\":34962}"); o += vC*12;
        sb.append(",{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(vC*12).append(",\"target\":34962}"); o += vC*12;
        sb.append(",{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(fC*12).append(",\"target\":34963}"); o += fC*12;
        for (int i = 0; i < nF; i++) {
            sb.append(",{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(vC*12).append("}"); o += vC*12;
        }
        sb.append("],\"buffers\":[{\"byteLength\":").append(o)
          .append(",\"uri\":\"data:application/octet-stream;base64,").append(b64).append("\"}]}");
        Files.write(out.toPath(), sb.toString().getBytes());
    }

    // ───────────────────────────────────────────────────────────────────────
    // Utility helpers
    // ───────────────────────────────────────────────────────────────────────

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

    /** OSRS cache container decompression: 0=none, 1=BZip2, 2=GZip */
    private static byte[] decompress(byte[] data) throws IOException {
        if (data.length < 5) return data;
        ByteBuffer b = ByteBuffer.wrap(data);
        int compression = b.get() & 0xFF;
        int compressedLen = b.getInt();
        if (compression == 0) {
            byte[] out = new byte[compressedLen]; b.get(out); return out;
        }
        int decompressedLen = b.getInt();
        byte[] cd = new byte[data.length - 9];
        System.arraycopy(data, 9, cd, 0, cd.length);
        if (compression == 1) return BZip2.decompress(cd, cd.length);
        if (compression == 2) return GZip.decompress(cd, decompressedLen);
        return data;
    }

    /** Write float[] in Little-Endian byte order. */
    private static void writeLEFloats(DataOutputStream d, float[] fs) throws IOException {
        for (float f : fs) {
            int i = Float.floatToRawIntBits(f);
            d.write(i & 0xFF); d.write((i >> 8) & 0xFF); d.write((i >> 16) & 0xFF); d.write((i >> 24) & 0xFF);
        }
    }

    /** Write int in Little-Endian byte order. */
    private static void writeLEInt(DataOutputStream d, int v) throws IOException {
        d.write(v & 0xFF); d.write((v >> 8) & 0xFF); d.write((v >> 16) & 0xFF); d.write((v >> 24) & 0xFF);
    }
}
