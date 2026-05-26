package osrs;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;

public class IndexDiagnostics {
    public static void main(String[] args) throws Exception {
        File cacheDir = new File("/home/ubuntu/Music/osrscloneproject/.archive/newest_cache/cache");
        byte[] container = Files.readAllBytes(new File(cacheDir, "255/2.dat").toPath());
        System.out.println("Container size: " + container.length);
        
        byte[] data = decompress(container);
        System.out.println("Decompressed size: " + data.length);
        
        ByteBuffer buf = ByteBuffer.wrap(data);
        int protocol = buf.get() & 0xFF;
        System.out.println("Protocol: " + protocol);
        
        int revision = 0;
        if (protocol >= 6) {
            revision = buf.getInt();
            System.out.println("Revision: " + revision);
        }
        
        int flags = buf.get() & 0xFF;
        System.out.println("Flags: " + flags);
        System.out.println("  Named: " + ((flags & 1) != 0));
        System.out.println("  Has Whirlpool: " + ((flags & 2) != 0));
        System.out.println("  Has Sizes: " + ((flags & 4) != 0));
        System.out.println("  Has Unknown 8: " + ((flags & 8) != 0));
        
        int archiveCount = 0;
        if (protocol >= 7) {
            archiveCount = readBigSmart(buf);
        } else {
            archiveCount = buf.getShort() & 0xFFFF;
        }
        System.out.println("Archive Count: " + archiveCount);
        System.out.println("Remaining bytes: " + buf.remaining());
    }
    
    static int readBigSmart(ByteBuffer buf) {
        int peek = buf.get(buf.position()) & 0xFF;
        if (peek >= 128) {
            return (buf.getInt() & 0x7FFFFFFF);
        } else {
            int val = buf.getShort() & 0xFFFF;
            return val == 0x7FFF ? -1 : val;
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
