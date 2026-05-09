package osrs;
import net.runelite.cache.definitions.FramemapDefinition;
import net.runelite.cache.definitions.loaders.FramemapLoader;
import net.runelite.cache.util.BZip2;
import net.runelite.cache.util.GZip;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Arrays;

public class SkeletonInspector {
    public static void main(String[] args) throws Exception {
        File cacheDir = new File("../../../extracted_files/cache");
        byte[] mData = Files.readAllBytes(new File(cacheDir, "1/0.dat").toPath());
        FramemapDefinition map = new FramemapLoader().load(0, decompress(mData));
        
        System.out.println("Skeleton (Map 0) Types:");
        for (int i=0; i<map.types.length; i++) {
            System.out.println("  Label " + i + ": type " + map.types[i] + " groups: " + Arrays.toString(map.frameMaps[i]));
        }
    }

    private static byte[] decompress(byte[] data) throws IOException {
        if (data.length < 9) return data;
        ByteBuffer buf = ByteBuffer.wrap(data);
        int compression = buf.get() & 0xFF;
        int compressedLen = buf.getInt();
        int decompressedLen = buf.getInt();
        byte[] compData = new byte[data.length - 9];
        System.arraycopy(data, 9, compData, 0, data.length - 9);
        if (compression == 1) return BZip2.decompress(compData, compData.length);
        else if (compression == 2) return GZip.decompress(compData, decompressedLen);
        return data;
    }
}
