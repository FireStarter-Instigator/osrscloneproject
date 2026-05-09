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
        ModelDefinition head = loadModel(cacheDir, modelLoader, 215);
        if (head != null) parts.add(head);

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
                        System.out.println("  kit " + kitId + " -> model " + mid);
                        ModelDefinition m = loadModel(cacheDir, modelLoader, mid);
                        if (m != null) parts.add(m);
                    }
                } else if (op == 3) {
                } else if ((op >= 40 && op < 60)) { buf.getInt(); }
                else if (op == 60) { int n = buf.get() & 0xFF; for (int i=0;i<n;i++) buf.getShort(); }
            }
        }

        int[][] merged = mergeModels(parts);
        int[] vX=merged[0], vY=merged[1], vZ=merged[2], vGrp=merged[3];
        int[] fI1=merged[4], fI2=merged[5], fI3=merged[6], fCol=merged[7];
        int totalVerts=vX.length, totalFaces=fI1.length;
        System.out.println("Merged: " + totalVerts + " verts, " + totalFaces + " faces");

        int[][] vertexGroups = buildVertexGroups(vGrp, totalVerts);
        System.out.println("Vertex groups: " + vertexGroups.length);

        float[] basePose = new float[totalVerts * 3];
        for (int i = 0; i < totalVerts; i++) {
            basePose[i*3]   =  vX[i] / 128f;
            basePose[i*3+1] = -vY[i] / 128f;
            basePose[i*3+2] =  vZ[i] / 128f;
        }

        System.out.println("Loading sequence 819...");
        ArchiveData ad12 = findArchive(index2, 12);
        byte[] seqData = Files.readAllBytes(new File(cacheDir, "2/12.dat").toPath());
        ArchiveFiles seqFiles = loadArchiveFiles(seqData, ad12);
        FSFile seqFile = seqFiles.findFile(819);
        if (seqFile == null) throw new RuntimeException("Sequence 819 not found");
        SequenceDefinition walk = new SequenceLoader().load(819, seqFile.getContents());
        System.out.println("Walk: " + walk.getFrameIDs().length + " frames");

        List<float[]> morphTargets = new ArrayList<>();
        FrameLoader frameLoader = new FrameLoader();
        FramemapLoader mapLoader = new FramemapLoader();

        for (int frameId : walk.getFrameIDs()) {
            int archId = frameId >> 16;
            int fileId = frameId & 0xFFFF;
            byte[] aData = Files.readAllBytes(new File(cacheDir, "0/" + archId + ".dat").toPath());
            ArchiveFiles aFiles = loadArchiveFiles(aData, findArchive(index0, archId));
            FSFile fFile = aFiles.findFile(fileId);
            if (fFile == null) { morphTargets.add(basePose.clone()); continue; }
            byte[] fData = fFile.getContents();

            int mapId = ((fData[0] & 0xFF) << 8) | (fData[1] & 0xFF);
            byte[] mData = Files.readAllBytes(new File(cacheDir, "1/" + mapId + ".dat").toPath());
            FramemapDefinition map = mapLoader.load(mapId, decompress(mData));
            FrameDefinition frame = frameLoader.load(map, fileId, fData);
            System.out.println("  frameId=" + frameId + " mapId=" + mapId + " transforms=" + frame.translator_x.length);

            int[] wx = vX.clone(), wy = vY.clone(), wz = vZ.clone();

            for (int i = 0; i < frame.translator_x.length; i++) {
                int label = frame.indexFrameIds[i];
                if (label >= map.types.length || label >= map.frameMaps.length) continue;
                int type = map.types[label];
                int[] labelGroups = map.frameMaps[label];
                if (labelGroups == null) continue;

                List<Integer> labelVerts = new ArrayList<>();
                for (int grp : labelGroups) {
                    if (grp < vertexGroups.length && vertexGroups[grp] != null)
                        for (int vi : vertexGroups[grp]) labelVerts.add(vi);
                }
                if (labelVerts.isEmpty()) continue;
                animateDirect(wx, wy, wz, labelVerts, type,
                    frame.translator_x[i], frame.translator_y[i], frame.translator_z[i]);
            }

            float[] morph = new float[totalVerts * 3];
            for (int i = 0; i < totalVerts; i++) {
                morph[i*3]   =  wx[i] / 128f;
                morph[i*3+1] = -wy[i] / 128f;
                morph[i*3+2] =  wz[i] / 128f;
            }
            morphTargets.add(morph);
        }

        System.out.println("Exporting...");
        exportGltf(basePose, totalVerts, fI1, fI2, fI3, totalFaces, fCol, morphTargets, outFile);
        System.out.println("Done: " + morphTargets.size() + " frames -> " + outFile.getAbsolutePath());
    }

    private static void animateDirect(int[] wx, int[] wy, int[] wz,
                                       List<Integer> verts, int type, int dx, int dy, int dz) {
        if (type == 0) {
            for (int vi : verts) { wx[vi] += dx; wy[vi] += dy; wz[vi] += dz; }
        } else if (type == 1) {
            long cx=0, cy=0, cz=0;
            for (int vi : verts) { cx+=wx[vi]; cy+=wy[vi]; cz+=wz[vi]; }
            cx/=verts.size(); cy/=verts.size(); cz/=verts.size();
            int pitch=dx&2047, yaw=dy&2047, roll=dz&2047;
            for (int vi : verts) {
                int x=wx[vi]-(int)cx, y=wy[vi]-(int)cy, z=wz[vi]-(int)cz;
                if (pitch!=0) {
                    int ny=(y*COS[pitch]-z*SIN[pitch])>>16;
                    int nz=(y*SIN[pitch]+z*COS[pitch])>>16;
                    y=ny; z=nz;
                }
                if (yaw!=0) {
                    int nx=(x*COS[yaw]+z*SIN[yaw])>>16;
                    int nz=(-x*SIN[yaw]+z*COS[yaw])>>16;
                    x=nx; z=nz;
                }
                if (roll!=0) {
                    int nx=(x*COS[roll]-y*SIN[roll])>>16;
                    int ny=(x*SIN[roll]+y*COS[roll])>>16;
                    x=nx; y=ny;
                }
                wx[vi]=x+(int)cx; wy[vi]=y+(int)cy; wz[vi]=z+(int)cz;
            }
        } else if (type == 2) {
            long cx=0, cy=0, cz=0;
            for (int vi : verts) { cx+=wx[vi]; cy+=wy[vi]; cz+=wz[vi]; }
            cx/=verts.size(); cy/=verts.size(); cz/=verts.size();
            for (int vi : verts) {
                wx[vi]=(int)(cx+(wx[vi]-cx)*dx/128);
                wy[vi]=(int)(cy+(wy[vi]-cy)*dy/128);
                wz[vi]=(int)(cz+(wz[vi]-cz)*dz/128);
            }
        }
    }

    private static int[][] buildVertexGroups(int[] packed, int n) {
        int max=-1;
        for (int i=0;i<n;i++) if (packed[i]>max) max=packed[i];
        if (max<0) return new int[0][];
        int[] sizes=new int[max+1];
        for (int i=0;i<n;i++) sizes[packed[i]]++;
        int[][] g=new int[max+1][];
        int[] pos=new int[max+1];
        for (int i=0;i<=max;i++) if (sizes[i]>0) g[i]=new int[sizes[i]];
        for (int i=0;i<n;i++) { int gi=packed[i]; if (g[gi]!=null) g[gi][pos[gi]++]=i; }
        return g;
    }

    private static int[][] mergeModels(List<ModelDefinition> models) {
        int vt=0, ft=0;
        for (ModelDefinition m : models) { if (m==null||m.vertexX==null) continue; vt+=m.vertexCount; if (m.faceIndices1!=null) ft+=m.faceCount; }
        int[] vX=new int[vt],vY=new int[vt],vZ=new int[vt],vG=new int[vt];
        int[] fI1=new int[ft],fI2=new int[ft],fI3=new int[ft],fC=new int[ft];
        int vo=0,fo=0;
        for (ModelDefinition m : models) {
            if (m==null||m.vertexX==null) continue;
            for (int i=0;i<m.vertexCount;i++) {
                vX[vo+i]=m.vertexX[i]; vY[vo+i]=m.vertexY[i]; vZ[vo+i]=m.vertexZ[i];
                vG[vo+i]=(m.packedVertexGroups!=null)?m.packedVertexGroups[i]:0;
            }
            if (m.faceIndices1!=null) {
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

    private static void exportGltf(float[] base, int vC, int[] fI1, int[] fI2, int[] fI3, int fC,
                                    int[] fCol, List<float[]> frames, File out) throws Exception {
        int nF = frames.size();
        float[] cols = new float[vC*3]; Arrays.fill(cols, 0.7f);
        for (int f=0;f<fC;f++) {
            float[] rgb = OsrsModelExporter.rsHslToRgb(fCol[f]);
            for (int vi : new int[]{fI1[f],fI2[f],fI3[f]}) { if(vi<vC){cols[vi*3]=rgb[0];cols[vi*3+1]=rgb[1];cols[vi*3+2]=rgb[2];} }
        }
        float mnX=1e9f,mnY=1e9f,mnZ=1e9f,mxX=-1e9f,mxY=-1e9f,mxZ=-1e9f;
        for (int i=0;i<vC;i++) {
            mnX=Math.min(mnX,base[i*3]);mxX=Math.max(mxX,base[i*3]);
            mnY=Math.min(mnY,base[i*3+1]);mxY=Math.max(mxY,base[i*3+1]);
            mnZ=Math.min(mnZ,base[i*3+2]);mxZ=Math.max(mxZ,base[i*3+2]);
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);
        writeLEFloats(dos, base); writeLEFloats(dos, cols);
        for (int i=0;i<fC;i++) { writeLEInt(dos,fI1[i]); writeLEInt(dos,fI2[i]); writeLEInt(dos,fI3[i]); }
        for (float[] fr : frames) { float[] d=new float[vC*3]; for(int i=0;i<vC*3;i++)d[i]=fr[i]-base[i]; writeLEFloats(dos,d); }
        String b64 = Base64.getEncoder().encodeToString(baos.toByteArray());
        StringBuilder sb = new StringBuilder();
        sb.append("{\"asset\":{\"version\":\"2.0\"},\"scene\":0,\"scenes\":[{\"nodes\":[0]}],\"nodes\":[{\"mesh\":0}],");
        sb.append("\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"COLOR_0\":1},\"indices\":2,\"targets\":[");
        for (int i=0;i<nF;i++) sb.append("{\"POSITION\":").append(3+i).append("}").append(i<nF-1?",":"");
        sb.append("]}]}],\"accessors\":[");
        sb.append("{\"bufferView\":0,\"componentType\":5126,\"count\":").append(vC).append(",\"type\":\"VEC3\",\"min\":[").append(mnX).append(",").append(mnY).append(",").append(mnZ).append("],\"max\":[").append(mxX).append(",").append(mxY).append(",").append(mxZ).append("]},");
        sb.append("{\"bufferView\":1,\"componentType\":5126,\"count\":").append(vC).append(",\"type\":\"VEC3\"},");
        sb.append("{\"bufferView\":2,\"componentType\":5125,\"count\":").append(fC*3).append(",\"type\":\"SCALAR\"}");
        for (int i=0;i<nF;i++) sb.append(",{\"bufferView\":").append(3+i).append(",\"componentType\":5126,\"count\":").append(vC).append(",\"type\":\"VEC3\"}");
        sb.append("],\"bufferViews\":[");
        int o=0;
        sb.append("{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(vC*12).append(",\"target\":34962}"); o+=vC*12;
        sb.append(",{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(vC*12).append(",\"target\":34962}"); o+=vC*12;
        sb.append(",{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(fC*12).append(",\"target\":34963}"); o+=fC*12;
        for (int i=0;i<nF;i++) { sb.append(",{\"buffer\":0,\"byteOffset\":").append(o).append(",\"byteLength\":").append(vC*12).append("}"); o+=vC*12; }
        sb.append("],\"buffers\":[{\"byteLength\":").append(o).append(",\"uri\":\"data:application/octet-stream;base64,").append(b64).append("\"}]}");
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
        for (ArchiveData ad : index.getArchives()) if (ad.getId()==id) return ad;
        return null;
    }
    private static byte[] decompress(byte[] data) throws IOException {
        if (data.length<5) return data;
        ByteBuffer b=ByteBuffer.wrap(data); int c=b.get()&0xFF; int cl=b.getInt();
        if (c==0) { byte[] o=new byte[cl]; b.get(o); return o; }
        int dl=b.getInt(); byte[] cd=new byte[data.length-9]; System.arraycopy(data,9,cd,0,cd.length);
        if (c==1) return BZip2.decompress(cd,cd.length);
        if (c==2) return GZip.decompress(cd,dl);
        return data;
    }
    private static void writeLEFloats(DataOutputStream d, float[] fs) throws IOException {
        for (float f : fs) { int i=Float.floatToRawIntBits(f); d.write(i&0xFF);d.write((i>>8)&0xFF);d.write((i>>16)&0xFF);d.write((i>>24)&0xFF); }
    }
    private static void writeLEInt(DataOutputStream d, int v) throws IOException {
        d.write(v&0xFF);d.write((v>>8)&0xFF);d.write((v>>16)&0xFF);d.write((v>>24)&0xFF);
    }
}
