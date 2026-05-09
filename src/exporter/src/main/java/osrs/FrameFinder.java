package osrs;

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

public class FrameFinder {
    public static void main(String[] args) throws Exception {
        File cacheDir = new File("../../../extracted_files/cache");
        for (int i=0; i<3; i++) {
            File f = new File(cacheDir, "255/" + i + ".dat");
            if (!f.exists()) continue;
            byte[] metaBytes = Files.readAllBytes(f.toPath());
            IndexData index = new IndexData();
            index.load(decompress(metaBytes));
            System.out.println("Index " + i + " has " + index.getArchives().length + " archives");
            for (ArchiveData ad : index.getArchives()) {
                if (ad.getId() == 207) {
                    System.out.println("  Index " + i + " Arch 207 has " + ad.getFiles().length + " files");
                    for (FileData fd : ad.getFiles()) {
                        if (fd.getId() == 357) System.out.println("    FOUND FILE 357 IN INDEX " + i + " ARCH 207");
                    }
                }
            }
        }
    }

    private static byte[] decompress(byte[] data) throws IOException {
        if (data.length < 9) return data;
        ByteBuffer buf = ByteBuffer.wrap(data);
        int compression = buf.get() & 0xFF;
        buf.getInt(); int decompressedLen = buf.getInt();
        byte[] compData = new byte[data.length - 9];
        System.arraycopy(data, 9, compData, 0, data.length - 9);
        if (compression == 1) return BZip2.decompress(compData, compData.length);
        else if (compression == 2) return GZip.decompress(compData, decompressedLen);
        return data;
    }
}
