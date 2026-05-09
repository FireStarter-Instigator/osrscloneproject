package osrs;
import net.runelite.cache.definitions.ModelDefinition;
import net.runelite.cache.definitions.loaders.ModelLoader;
import net.runelite.cache.util.GZip;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;

public class ModelInspector {
    public static void main(String[] args) throws Exception {
        byte[] data = Files.readAllBytes(new File("../../../extracted_files/cache/7/292.dat").toPath());
        ByteBuffer b = ByteBuffer.wrap(data);
        b.get(); int cl = b.getInt(); int dl = b.getInt();
        byte[] cd = new byte[data.length - 9];
        System.arraycopy(data, 9, cd, 0, cd.length);
        byte[] raw = GZip.decompress(cd, dl);
        
        ModelDefinition m = new ModelLoader().load(292, raw);
        System.out.println("Model 292:");
        System.out.println("  Vertices: " + m.vertexCount);
        System.out.println("  Faces: " + m.faceCount);
        System.out.println("  packedVertexGroups: " + (m.packedVertexGroups == null ? "null" : m.packedVertexGroups.length));
        if (m.packedVertexGroups != null) {
            int nz = 0; for (int g : m.packedVertexGroups) if (g != 0) nz++;
            System.out.println("  packedVertexGroups non-zero: " + nz);
        }
        System.out.println("  vertexGroups: " + (m.getVertexGroups() == null ? "null" : m.getVertexGroups().length));
        System.out.println("  faceRenderTypes: " + (m.faceRenderTypes == null ? "null" : m.faceRenderTypes.length));
    }
}
