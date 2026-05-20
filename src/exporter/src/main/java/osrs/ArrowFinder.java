package osrs;
import net.runelite.cache.definitions.ModelDefinition;
import net.runelite.cache.definitions.loaders.ModelLoader;
import net.runelite.cache.util.BZip2;
import net.runelite.cache.util.GZip;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;

public class ArrowFinder {
    public static void main(String[] args) throws Exception {
        File cacheDir = new File("../../cache");
        int[] models = {215, 230, 249, 292, 151, 176, 254, 181};
        ModelLoader loader = new ModelLoader();
        
        for (int id : models) {
            File f = new File(cacheDir, "7/" + id + ".dat");
            if (!f.exists()) continue;
            byte[] data = Files.readAllBytes(f.toPath());
            ModelDefinition m = loader.load(id, decompress(data));

            // Rebuild packed groups from getVertexGroups() if needed
            int[] actualGroups = new int[m.vertexCount];
            int[][] g2d = m.getVertexGroups();
            if (g2d != null) {
                for (int gi = 0; gi < g2d.length; gi++) {
                    if (g2d[gi] != null) for (int vi : g2d[gi]) if (vi < actualGroups.length) actualGroups[vi] = gi;
                }
            } else if (m.packedVertexGroups != null) {
                actualGroups = m.packedVertexGroups;
            }

            System.out.println("Model " + id + " (" + m.faceCount + " faces, " + m.vertexCount + " verts):");
            for (int i = 0; i < m.faceCount; i++) {
                int a = m.faceIndices1[i], b = m.faceIndices2[i], c = m.faceIndices3[i];
                int mnY = Math.min(m.vertexY[a], Math.min(m.vertexY[b], m.vertexY[c]));
                int mxY = Math.max(m.vertexY[a], Math.max(m.vertexY[b], m.vertexY[c]));

                int spanX = Math.max(m.vertexX[a], Math.max(m.vertexX[b], m.vertexX[c]))
                          - Math.min(m.vertexX[a], Math.min(m.vertexX[b], m.vertexX[c]));
                int spanZ = Math.max(m.vertexZ[a], Math.max(m.vertexZ[b], m.vertexZ[c]))
                          - Math.min(m.vertexZ[a], Math.min(m.vertexZ[b], m.vertexZ[c]));
                int spread = spanX + spanZ;

                int color = (m.faceColors != null) ? (m.faceColors[i] & 0xFFFF) : -1;

                if (id == 181 || id == 215 || (mxY < 50 && mnY > -50)) {
                    System.out.printf("  Face %d: spanXZ=%d, Y=[%d,%d], color=%d%n", i, spread, mnY, mxY, color);
                    System.out.printf("    V1:(%d,%d,%d) G:%d%n", m.vertexX[a], m.vertexY[a], m.vertexZ[a], actualGroups[a]);
                    System.out.printf("    V2:(%d,%d,%d) G:%d%n", m.vertexX[b], m.vertexY[b], m.vertexZ[b], actualGroups[b]);
                    System.out.printf("    V3:(%d,%d,%d) G:%d%n", m.vertexX[c], m.vertexY[c], m.vertexZ[c], actualGroups[c]);
                }
            }
        }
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
}
