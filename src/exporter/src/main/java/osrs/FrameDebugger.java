package osrs;
import net.runelite.cache.definitions.FrameDefinition;
import net.runelite.cache.definitions.FramemapDefinition;
import net.runelite.cache.definitions.loaders.FrameLoader;
import net.runelite.cache.definitions.loaders.FramemapLoader;
import net.runelite.cache.util.GZip;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;

public class FrameDebugger {
    public static void main(String[] args) throws Exception {
        File cacheDir = new File("../../../extracted_files/cache");
        // Sequence 819, Frame 0 (usually archive 207, file 0 in index 0)
        byte[] aData = Files.readAllBytes(new File(cacheDir, "0/207.dat").toPath());
        byte[] fData = GZip.decompress(aData, 10000); // Rough estimate for debug

        int mapId = ((fData[0] & 0xFF) << 8) | (fData[1] & 0xFF);
        byte[] mData = Files.readAllBytes(new File(cacheDir, "1/" + mapId + ".dat").toPath());
        FramemapDefinition map = new FramemapLoader().load(mapId, GZip.decompress(mData, 10000));
        FrameDefinition frame = new FrameLoader().load(map, 0, fData);

        System.out.println("Frame 207:0 Transforms:");
        for (int i=0; i<frame.translator_x.length; i++) {
            int label = frame.indexFrameIds[i];
            int type = map.types[label];
            System.out.println("  Op " + i + ": Label " + label + " (Type " + type + ") -> dx=" + frame.translator_x[i] + ", dy=" + frame.translator_y[i] + ", dz=" + frame.translator_z[i]);
        }
    }
}
