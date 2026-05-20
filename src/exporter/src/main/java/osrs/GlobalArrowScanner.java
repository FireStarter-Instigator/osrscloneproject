package osrs;
import net.runelite.cache.definitions.ModelDefinition;
import net.runelite.cache.definitions.loaders.ModelLoader;
import net.runelite.cache.util.BZip2;
import net.runelite.cache.util.GZip;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;

public class GlobalArrowScanner {
    public static void main(String[] args) throws Exception {
        File cacheDir = new File("../../cache/7");
        ModelLoader loader = new ModelLoader();
        
        int[] models = {215, 230, 249, 292, 151, 176, 254, 181};
        for (int i : models) {
            File f = new File(cacheDir, i + ".dat");
            if (!f.exists()) continue;
            
            try {
                byte[] data = Files.readAllBytes(f.toPath());
                ModelDefinition m = loader.load(i, decompress(data));
                if (m.faceIndices1 == null) continue;

                for (int j = 0; j < m.faceCount; j++) {
                    int a = m.faceIndices1[j], b = m.faceIndices2[j], c = m.faceIndices3[j];
                    
                    // Origin check
                    boolean v1o = (m.vertexX[a] == 0 && m.vertexY[a] == 0 && m.vertexZ[a] == 0);
                    boolean v2o = (m.vertexX[b] == 0 && m.vertexY[b] == 0 && m.vertexZ[b] == 0);
                    boolean v3o = (m.vertexX[c] == 0 && m.vertexY[c] == 0 && m.vertexZ[c] == 0);
                    
                    if (v1o || v2o || v3o) {
                        int color = (m.faceColors != null) ? (m.faceColors[j] & 0xFFFF) : -1;
                        System.out.printf("Origin Face: Model %d, Face %d, Verts=[%b,%b,%b], color=%d%n", 
                            i, j, v1o, v2o, v3o, color);
                        System.out.printf("    V1:(%d,%d,%d) V2:(%d,%d,%d) V3:(%d,%d,%d)%n",
                            m.vertexX[a], m.vertexY[a], m.vertexZ[a],
                            m.vertexX[b], m.vertexY[b], m.vertexZ[b],
                            m.vertexX[c], m.vertexY[c], m.vertexZ[c]);
                    }
                }
            } catch (Exception e) {}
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
