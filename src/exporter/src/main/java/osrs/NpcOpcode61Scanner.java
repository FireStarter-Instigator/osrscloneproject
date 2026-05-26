package osrs;

import net.runelite.cache.fs.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.*;

public class NpcOpcode61Scanner {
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
        
        System.out.println("Scanning for Opcode 61...");
        int count = 0;
        for (FSFile file : files.getFiles()) {
            byte[] data = file.getContents();
            if (data == null) continue;
            
            // Search for 0x3D
            for (int i = 0; i < data.length - 4; i++) {
                if ((data[i] & 0xFF) == 61) {
                    count++;
                    System.out.printf("NPC %5d | Pos %d | Bytes: %02X %02X %02X %02X %02X %02X%n",
                        file.getFileId(), i,
                        data[i] & 0xFF,
                        data[i+1] & 0xFF,
                        data[i+2] & 0xFF,
                        data[i+3] & 0xFF,
                        data[i+4] & 0xFF,
                        (i+5 < data.length) ? (data[i+5] & 0xFF) : 0
                    );
                    if (count >= 15) {
                        return;
                    }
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
