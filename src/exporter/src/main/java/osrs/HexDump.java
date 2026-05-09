package osrs;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.*;

public class HexDump {
    public static void main(String[] args) throws Exception {
        File f = new File("../../../extracted_files/cache/2/12.dat");
        byte[] data = Files.readAllBytes(f.toPath());
        byte[] decompressed = decompress(data);
        
        System.out.println("Size: " + decompressed.length);
        System.out.print("First 40: ");
        for (int i=0; i<40 && i<decompressed.length; i++) System.out.printf("%02X ", decompressed[i] & 0xFF);
        System.out.println();
        
        System.out.print("Last 40:  ");
        for (int i=Math.max(0, decompressed.length-40); i<decompressed.length; i++) System.out.printf("%02X ", decompressed[i] & 0xFF);
        System.out.println();
    }

    private static byte[] decompress(byte[] data) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(data);
        buf.get(); // compression
        buf.getInt(); // comp size
        int decompLen = buf.getInt();
        byte[] comp = new byte[data.length - 9];
        System.arraycopy(data, 9, comp, 0, comp.length);
        return net.runelite.cache.util.BZip2.decompress(comp, comp.length); // FIXED: pass comp.length
    }
}
