package osrs;

import net.runelite.cache.definitions.SequenceDefinition;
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

public class SequenceInfo {
    public static void main(String[] args) throws Exception {
        File cacheDir = new File("../../../extracted_files/cache");
        int indexId = args.length > 0 ? Integer.parseInt(args[0]) : 1;
        
        byte[] metaBytes = Files.readAllBytes(new File(cacheDir, "255/" + indexId + ".dat").toPath());
        IndexData index = new IndexData();
        index.load(decompress(metaBytes));
        System.out.println("Index " + indexId + " has " + index.getArchives().length + " archives");
        
        for (ArchiveData ad : index.getArchives()) {
            if (ad.getId() == 207) {
                System.out.println("Arch 207 has " + ad.getFiles().length + " files");
                for (FileData fd : ad.getFiles()) System.out.println("  File " + fd.getId());
            }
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
