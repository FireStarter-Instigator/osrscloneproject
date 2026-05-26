package osrs;

import net.runelite.cache.fs.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;

public class NpcOpcode61DetailScanner {
    public static void main(String[] args) throws Exception {
        File cacheDir = new File("/home/ubuntu/Music/osrscloneproject/.archive/newest_cache/cache");
        byte[] indexRaw = decompress(Files.readAllBytes(new File(cacheDir, "255/2.dat").toPath()));
        NpcModelFinder.PatchedIndex index2 = NpcModelFinder.PatchedIndex.load(indexRaw);
        
        NpcModelFinder.PatchedIndex.PatchedArchive npcArch = null;
        for (NpcModelFinder.PatchedIndex.PatchedArchive a : index2.archives) {
            if (a.id == 9) { npcArch = a; break; }
        }
        if (npcArch == null) return;
        
        byte[] decompressed = decompress(Files.readAllBytes(new File(cacheDir, "2/9.dat").toPath()));
        ArchiveFiles files = new ArchiveFiles();
        for (int fileId : npcArch.fileIds) {
            files.addFile(new FSFile(fileId));
        }
        files.loadContents(decompressed);
        
        int[] ids = {0, 1, 2, 10, 12, 13};
        for (int id : ids) {
            for (FSFile file : files.getFiles()) {
                if (file.getFileId() == id) {
                    byte[] data = file.getContents();
                    System.out.printf("=== NPC %d Raw Bytes (len=%d) ===%n", id, data.length);
                    for (int i = 0; i < data.length; i++) {
                        System.out.printf("%02X ", data[i] & 0xFF);
                        if ((i + 1) % 16 == 0) System.out.println();
                    }
                    System.out.println("\n");
                }
            }
        }
    }
    
    private static byte[] decompress(byte[] data) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(data);
        int c = b.get() & 0xFF;
        int cl = b.getInt();
        if (c == 0) { byte[] o = new byte[cl]; b.get(o); return o; }
        int dl = b.getInt();
        byte[] cd = new byte[data.length - 9];
        System.arraycopy(data, 9, cd, 0, cd.length);
        if (c == 1) return net.runelite.cache.util.BZip2.decompress(cd, cd.length);
        return net.runelite.cache.util.GZip.decompress(cd, dl);
    }
}
