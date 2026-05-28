package osrs;

import net.runelite.cache.fs.*;
import net.runelite.cache.io.InputStream;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.*;

/**
 * Scans NPC definitions from the cache and prints out model IDs for specific NPCs.
 * Uses the same opcode decoding as RuneLite's NpcLoader.
 */
public class NpcModelScanner {
    
    static class NpcInfo {
        int id;
        String name = "";
        int[] modelIds;
        int standAnim = -1, walkAnim = -1;
        int combatLevel = -1;
        int size = 1;
        String[] actions = new String[5];
        int category = -1;
        
        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("NPC %d: \"%s\" (combat=%d, size=%d)\n", id, name, combatLevel, size));
            sb.append("  Models: " + (modelIds != null ? Arrays.toString(modelIds) : "none") + "\n");
            sb.append("  Anims: stand=" + standAnim + " walk=" + walkAnim + "\n");
            sb.append("  Actions: " + Arrays.toString(actions) + "\n");
            return sb.toString();
        }
    }
    
    public static NpcInfo decodeNpc(int id, byte[] data) {
        NpcInfo info = new NpcInfo();
        info.id = id;
        InputStream stream = new InputStream(data);
        
        while (true) {
            int opcode = stream.readUnsignedByte();
            if (opcode == 0) break;
            
            if (opcode == 1) {
                int count = stream.readUnsignedByte();
                info.modelIds = new int[count];
                for (int i = 0; i < count; i++) {
                    info.modelIds[i] = stream.readUnsignedShort();
                }
            } else if (opcode == 2) {
                info.name = stream.readString();
            } else if (opcode == 12) {
                info.size = stream.readUnsignedByte();
            } else if (opcode == 13) {
                info.standAnim = stream.readUnsignedShort();
            } else if (opcode == 14) {
                info.walkAnim = stream.readUnsignedShort();
            } else if (opcode == 15) {
                stream.readUnsignedShort(); // rotateLeft
            } else if (opcode == 16) {
                stream.readUnsignedShort(); // rotateRight
            } else if (opcode == 17) {
                stream.readUnsignedShort(); // walk + 3 rotate anims
                stream.readUnsignedShort();
                stream.readUnsignedShort();
                stream.readUnsignedShort();
            } else if (opcode == 18) {
                info.category = stream.readUnsignedShort();
            } else if (opcode >= 30 && opcode < 35) {
                info.actions[opcode - 30] = stream.readString();
                if ("Hidden".equalsIgnoreCase(info.actions[opcode - 30])) {
                    info.actions[opcode - 30] = null;
                }
            } else if (opcode == 40) {
                int n = stream.readUnsignedByte();
                for (int i = 0; i < n; i++) { stream.readUnsignedShort(); stream.readUnsignedShort(); }
            } else if (opcode == 41) {
                int n = stream.readUnsignedByte();
                for (int i = 0; i < n; i++) { stream.readUnsignedShort(); stream.readUnsignedShort(); }
            } else if (opcode == 60) {
                int n = stream.readUnsignedByte();
                for (int i = 0; i < n; i++) stream.readUnsignedShort();
            } else if (opcode == 61) {
                // Opcode 61 = newer format model IDs (replaces opcode 1, uses 4-byte ints)
                int n = stream.readUnsignedByte();
                info.modelIds = new int[n];
                for (int i = 0; i < n; i++) { info.modelIds[i] = stream.readInt(); }
            } else if (opcode == 62) {
                // Opcode 62 = newer chathead models (replaces opcode 60, uses 4-byte ints)
                int n = stream.readUnsignedByte();
                for (int i = 0; i < n; i++) { stream.readInt(); }
            } else if (opcode == 74) { stream.readUnsignedShort();
            } else if (opcode == 75) { stream.readUnsignedShort();
            } else if (opcode == 76) { stream.readUnsignedShort();
            } else if (opcode == 77) { stream.readUnsignedShort();
            } else if (opcode == 78) { stream.readUnsignedShort();
            } else if (opcode == 79) { stream.readUnsignedShort();
            } else if (opcode == 93) { /* isMinimapVisible = false */
            } else if (opcode == 95) { info.combatLevel = stream.readUnsignedShort();
            } else if (opcode == 97) { stream.readUnsignedShort();
            } else if (opcode == 98) { stream.readUnsignedShort();
            } else if (opcode == 99) { /* hasRenderPriority */
            } else if (opcode == 100) { stream.readByte();
            } else if (opcode == 101) { stream.readByte();
            } else if (opcode == 102) {
                int n = stream.readUnsignedByte();
                for (int i = 0; i < n; i++) { stream.readBigSmart2(); stream.readUnsignedShortSmartMinusOne(); }
            } else if (opcode == 103) { stream.readUnsignedShort();
            } else if (opcode == 106 || opcode == 118) {
                stream.readUnsignedShort(); stream.readUnsignedShort();
                if (opcode == 118) stream.readUnsignedShort();
                int n = stream.readUnsignedByte();
                for (int i = 0; i <= n; i++) stream.readUnsignedShort();
            } else if (opcode == 107) { /* interactable false */
            } else if (opcode == 109) { /* rotationFlag false */
            } else if (opcode == 111) { /* isPet */
            } else if (opcode == 114) { stream.readUnsignedShort();
            } else if (opcode == 115) {
                stream.readUnsignedShort(); stream.readUnsignedShort();
                stream.readUnsignedShort(); stream.readUnsignedShort();
            } else if (opcode == 116) {
                stream.readUnsignedShort(); stream.readUnsignedShort();
                stream.readUnsignedShort(); stream.readUnsignedShort();
            } else if (opcode == 117) {
                stream.readUnsignedShort(); stream.readUnsignedShort();
                stream.readUnsignedShort(); stream.readUnsignedShort();
            } else if (opcode == 119) { stream.readByte(); // ambient2
            } else if (opcode == 121) {
                int n = stream.readUnsignedByte();
                for (int i = 0; i < n; i++) { stream.readUnsignedByte(); stream.readUnsignedByte(); }
            } else if (opcode == 122) { stream.readUnsignedShort();
            } else if (opcode == 123) { stream.readUnsignedShort();
            } else if (opcode == 124) { stream.readUnsignedShort();
            } else if (opcode == 125) { stream.readByte(); // direction
            } else if (opcode == 128) { stream.readUnsignedByte(); // movementType
            } else if (opcode == 249) {
                int n = stream.readUnsignedByte();
                for (int i = 0; i < n; i++) {
                    boolean isStr = stream.readUnsignedByte() == 1;
                    stream.read24BitInt();
                    if (isStr) stream.readString(); else stream.readInt();
                }
            } else {
                // Unknown opcode - can't continue parsing reliably
                break;
            }
        }
        return info;
    }
    
    public static void main(String[] args) throws Exception {
        File cacheDir = new File("/home/ubuntu/Music/osrscloneproject/.archive/newest_cache/cache");
        byte[] indexRaw = decompress(Files.readAllBytes(new File(cacheDir, "255/2.dat").toPath()));
        NpcModelFinder.PatchedIndex index2 = NpcModelFinder.PatchedIndex.load(indexRaw);
        
        NpcModelFinder.PatchedIndex.PatchedArchive npcArch = null;
        for (NpcModelFinder.PatchedIndex.PatchedArchive a : index2.archives) {
            if (a.id == 9) { npcArch = a; break; }
        }
        if (npcArch == null) { System.out.println("No NPC archive found"); return; }
        
        byte[] decompressed = decompress(Files.readAllBytes(new File(cacheDir, "2/9.dat").toPath()));
        ArchiveFiles files = new ArchiveFiles();
        for (int fileId : npcArch.fileIds) {
            files.addFile(new FSFile(fileId));
        }
        files.loadContents(decompressed);
        
        // Target NPC IDs
        int[] targets = {
            291,   // Dwarf
            2364,  // Elf warrior
            3029,  // Goblin
            2790,  // Cow
            2791,  // Cow variant?
            2792,  // Cow variant?
            0,     // NPC 0 for reference (Tool Leprechaun)
            1,     // NPC 1 (Molanisk)
        };
        
        // Also search by name for common races
        String[] searchNames = {"dwarf", "elf", "goblin", "cow", "gnome", "giant", "hobgoblin", "hill giant", "moss giant", "fire giant"};
        Map<String, List<NpcInfo>> nameMatches = new LinkedHashMap<>();
        for (String s : searchNames) nameMatches.put(s, new ArrayList<>());
        
        System.out.println("=== Targeted NPC Lookups ===\n");
        
        for (int targetId : targets) {
            for (FSFile file : files.getFiles()) {
                if (file.getFileId() == targetId) {
                    byte[] data = file.getContents();
                    if (data != null && data.length > 0) {
                        NpcInfo info = decodeNpc(targetId, data);
                        System.out.println(info);
                    }
                    break;
                }
            }
        }
        
        System.out.println("\n=== Name Search Results ===\n");
        
        for (FSFile file : files.getFiles()) {
            byte[] data = file.getContents();
            if (data == null || data.length == 0) continue;
            try {
                NpcInfo info = decodeNpc(file.getFileId(), data);
                for (String search : searchNames) {
                    if (info.name.toLowerCase().contains(search)) {
                        List<NpcInfo> list = nameMatches.get(search);
                        if (list.size() < 100) { // Limit to 100 per name
                            list.add(info);
                        }
                    }
                }
            } catch (Exception e) {
                // skip
            }
        }
        
        for (Map.Entry<String, List<NpcInfo>> entry : nameMatches.entrySet()) {
            System.out.println("--- " + entry.getKey().toUpperCase() + " matches ---");
            for (NpcInfo info : entry.getValue()) {
                System.out.println(info);
            }
        }
        
        // Verify model files exist
        System.out.println("\n=== Model File Verification ===");
        int[] modelIdsToCheck = {};
        // We'll check them after seeing the output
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
