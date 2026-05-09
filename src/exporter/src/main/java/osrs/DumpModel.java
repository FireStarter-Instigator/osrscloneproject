package osrs;
import java.io.*;
import java.nio.file.Files;
import net.runelite.cache.util.GZip;
import java.nio.ByteBuffer;

public class DumpModel {
    public static void main(String[] args) throws Exception {
        byte[] data = Files.readAllBytes(new File("../../../extracted_files/cache/7/292.dat").toPath());
        ByteBuffer b = ByteBuffer.wrap(data);
        int c = b.get() & 0xFF;
        int cl = b.getInt();
        int dl = b.getInt();
        byte[] cd = new byte[data.length - 9];
        System.arraycopy(data, 9, cd, 0, cd.length);
        byte[] decomp = GZip.decompress(cd, dl);
        Files.write(new File("292_decomp.bin").toPath(), decomp);
        System.out.println("Dumped 292_decomp.bin, size: " + decomp.length);
    }
}
