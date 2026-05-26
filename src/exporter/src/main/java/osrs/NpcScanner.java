package osrs;

import net.runelite.cache.definitions.NpcDefinition;
import net.runelite.cache.definitions.loaders.NpcLoader;
import net.runelite.cache.fs.*;
import net.runelite.cache.index.ArchiveData;
import net.runelite.cache.index.FileData;
import net.runelite.cache.index.IndexData;
import net.runelite.cache.util.BZip2;
import net.runelite.cache.util.GZip;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;

/**
 * Scans NPC definitions from the OSRS cache and prints their model IDs.
 * Usage: java NpcScanner <cache-dir> [search-term]
 * 
 * Examples:
 *   java NpcScanner /path/to/cache cow          -> finds all NPCs with "cow" in name
 *   java NpcScanner /path/to/cache dwarf        -> finds all NPCs with "dwarf" in name
 *   java NpcScanner /path/to/cache              -> dumps ALL NPCs (huge output)
 */
public class NpcScanner {

    public static void main(String[] args) throws Exception {
        File cacheDir = new File(args.length > 0 ? args[0] : "/home/ubuntu/Music/osrscloneproject/.archive/newest_cache/cache");
        String search = args.length > 1 ? args[1].toLowerCase() : null;

        System.out.println("=== NPC Scanner ===");
        System.out.println("Cache: " + cacheDir.getAbsolutePath());
        System.out.println("Search: " + (search != null ? search : "ALL"));
        System.out.println();

        // Try the RuneLite index loader first, fall back to brute-force
        try {
            scanViaIndex(cacheDir, search);
        } catch (Exception e) {
            System.out.println("RuneLite index loader failed: " + e.getMessage());
            System.out.println("Falling back to direct NPC definition parsing...\n");
            scanBruteForce(cacheDir, search);
        }
    }

    private static void scanViaIndex(File cacheDir, String search) throws Exception {
        IndexData index2 = loadIndex(cacheDir, 2);
        ArchiveData npcArchive = findArchive(index2, 9);
        if (npcArchive == null) throw new Exception("No NPC archive found");

        byte[] npcData = Files.readAllBytes(new File(cacheDir, "2/9.dat").toPath());
        ArchiveFiles npcFiles = loadArchiveFiles(npcData, npcArchive);

        NpcLoader loader = new NpcLoader();
        int found = 0;

        for (FSFile file : npcFiles.getFiles()) {
            try {
                NpcDefinition def = loader.load(file.getFileId(), file.getContents());
                if (def.name == null || def.name.equals("null")) continue;
                if (search == null || def.name.toLowerCase().contains(search)) {
                    found++;
                    printNpc(def);
                }
            } catch (Exception e) { }
        }
        System.out.println("Found " + found + " NPCs" + (search != null ? " matching '" + search + "'" : ""));
    }

    /**
     * Brute-force: decompress the NPC archive and parse NPC definitions
     * opcode-by-opcode, since the RuneLite IndexData loader may not support
     * newer cache format flags.
     */
    private static void scanBruteForce(File cacheDir, String search) throws Exception {
        byte[] raw = decompress(Files.readAllBytes(new File(cacheDir, "2/9.dat").toPath()));
        System.out.println("Decompressed NPC archive: " + raw.length + " bytes");

        // The archive contains multiple files packed together.
        // We need to try parsing NPC defs directly from the raw data.
        // Each NPC def is a sequence of opcodes terminated by opcode 0.
        // Let's use the NpcLoader on chunks of the data.
        NpcLoader loader = new NpcLoader();
        int found = 0;
        int npcId = 0;

        // Try to parse the archive as a flat sequence of NPC definitions
        // This works for single-file archives
        int pos = 0;
        while (pos < raw.length - 1) {
            int start = pos;
            // Scan for end of NPC def (opcode 0)
            try {
                // Extract one NPC definition by reading opcodes
                NpcDefRaw npc = parseNpcDef(raw, pos, npcId);
                if (npc != null && npc.endPos > pos) {
                    pos = npc.endPos;
                    if (npc.name != null && !npc.name.equals("null") && !npc.name.isEmpty()) {
                        if (search == null || npc.name.toLowerCase().contains(search)) {
                            found++;
                            System.out.printf("NPC %5d | %-30s | Models: %s%n", npcId, npc.name,
                                npc.models != null ? Arrays.toString(npc.models) : "[]");
                            if (npc.standAnim > 0 || npc.walkAnim > 0) {
                                System.out.printf("           | Stand Anim: %d | Walk Anim: %d%n", npc.standAnim, npc.walkAnim);
                            }
                            System.out.println();
                        }
                    }
                    npcId++;
                } else {
                    pos++;
                    npcId++;
                }
            } catch (Exception e) {
                pos++;
                npcId++;
            }
        }
        System.out.println("Found " + found + " NPCs" + (search != null ? " matching '" + search + "'" : ""));
    }

    static class NpcDefRaw {
        String name;
        int[] models;
        int standAnim = -1, walkAnim = -1;
        int combatLevel = 0;
        int endPos;
    }

    /**
     * Parse a single NPC definition from raw bytes using OSRS opcodes.
     * Reference: RuneLite NpcLoader source
     */
    private static NpcDefRaw parseNpcDef(byte[] data, int pos, int id) {
        NpcDefRaw npc = new NpcDefRaw();
        ByteBuffer buf = ByteBuffer.wrap(data);
        buf.position(pos);

        while (buf.hasRemaining()) {
            int opcode = buf.get() & 0xFF;
            if (opcode == 0) { npc.endPos = buf.position(); return npc; }

            if (opcode == 1) { // Models
                int count = buf.get() & 0xFF;
                npc.models = new int[count];
                for (int i = 0; i < count; i++) npc.models[i] = buf.getShort() & 0xFFFF;
            } else if (opcode == 2) { // Name
                npc.name = readString(buf);
            } else if (opcode == 12) { // Size
                buf.get();
            } else if (opcode == 13) { // Standing anim
                npc.standAnim = buf.getShort() & 0xFFFF;
            } else if (opcode == 14) { // Walk anim
                npc.walkAnim = buf.getShort() & 0xFFFF;
            } else if (opcode == 15 || opcode == 16) { // rotate anims
                buf.getShort();
            } else if (opcode == 17) { // walk anims set
                npc.walkAnim = buf.getShort() & 0xFFFF;
                buf.getShort(); buf.getShort(); buf.getShort();
            } else if (opcode == 18) { // category
                buf.getShort();
            } else if (opcode >= 30 && opcode < 35) { // Actions
                readString(buf);
            } else if (opcode == 40) { // Recolor find/replace
                int n = buf.get() & 0xFF;
                for (int i = 0; i < n; i++) { buf.getShort(); buf.getShort(); }
            } else if (opcode == 41) { // Retexture find/replace
                int n = buf.get() & 0xFF;
                for (int i = 0; i < n; i++) { buf.getShort(); buf.getShort(); }
            } else if (opcode == 60) { // Head models
                int n = buf.get() & 0xFF;
                for (int i = 0; i < n; i++) buf.getShort();
            } else if (opcode == 93 || opcode == 95) { // minimap visible, combat level
                if (opcode == 95) npc.combatLevel = buf.getShort() & 0xFFFF;
            } else if (opcode == 97) { buf.getShort(); } // widthScale
            else if (opcode == 98) { buf.getShort(); } // heightScale
            else if (opcode == 99) {} // hasRenderPriority
            else if (opcode == 100) { buf.get(); } // ambient
            else if (opcode == 101) { buf.get(); } // contrast
            else if (opcode == 102) {  // head icon
                int n = buf.get() & 0xFF;
                for (int i = 0; i < n; i++) { buf.getShort(); buf.getShort(); }
            } else if (opcode == 103) { buf.getShort(); } // rotationSpeed
            else if (opcode == 106 || opcode == 118) { // varbit/varp + configs
                buf.getShort(); buf.getShort();
                int sentinel = opcode == 118 ? buf.getShort() & 0xFFFF : -1;
                int n = buf.get() & 0xFF;
                for (int i = 0; i <= n; i++) buf.getShort();
            } else if (opcode == 107) {} // isInteractable
            else if (opcode == 109) {} // rotationFlag
            else if (opcode == 111) {} // isPet
            else if (opcode == 114) { buf.getShort(); } // runSeq
            else if (opcode == 115) { buf.getShort(); buf.getShort(); buf.getShort(); buf.getShort(); }
            else if (opcode == 116) { buf.getShort(); buf.getShort(); buf.getShort(); buf.getShort(); }
            else if (opcode == 119) { buf.get(); }
            else if (opcode == 121) { // lowPriorityFollowerOps
                int n = buf.get() & 0xFF;
                for (int i = 0; i < n; i++) { buf.get(); buf.get(); }
            } else if (opcode == 122) { buf.getShort(); } // followerPriority
            else if (opcode == 123) { buf.getShort(); }
            else if (opcode == 124) { buf.getShort(); }
            else if (opcode == 249) { // params
                int n = buf.get() & 0xFF;
                for (int i = 0; i < n; i++) {
                    boolean isString = (buf.get() & 0xFF) == 1;
                    buf.get(); buf.get(); buf.get(); // key (3 bytes)
                    if (isString) readString(buf); else buf.getInt();
                }
            } else {
                // Unknown opcode - we can't continue reliably
                npc.endPos = buf.position();
                return npc;
            }
        }
        npc.endPos = buf.position();
        return npc;
    }

    private static String readString(ByteBuffer buf) {
        StringBuilder sb = new StringBuilder();
        while (buf.hasRemaining()) {
            int c = buf.get() & 0xFF;
            if (c == 0) break;
            sb.append((char) c);
        }
        return sb.toString();
    }

    private static void printNpc(NpcDefinition def) {
        System.out.printf("NPC %5d | %-30s | Combat Lvl: %3d | Models: %s%n",
            def.id, def.name, def.combatLevel,
            Arrays.toString(def.models));
        if (def.standingAnimation > 0 || def.walkingAnimation > 0) {
            System.out.printf("           | Stand Anim: %d | Walk Anim: %d | Run Anim: %d%n",
                def.standingAnimation, def.walkingAnimation, def.runAnimation);
        }
        if (def.actions != null) {
            List<String> acts = new ArrayList<>();
            for (String a : def.actions) if (a != null) acts.add(a);
            if (!acts.isEmpty()) System.out.printf("           | Actions: %s%n", acts);
        }
        System.out.println();
    }

    private static IndexData loadIndex(File dir, int id) throws Exception {
        IndexData d = new IndexData();
        d.load(decompress(Files.readAllBytes(new File(dir, "255/" + id + ".dat").toPath())));
        return d;
    }

    private static ArchiveData findArchive(IndexData d, int id) {
        for (ArchiveData a : d.getArchives()) if (a.getId() == id) return a;
        return null;
    }

    private static ArchiveFiles loadArchiveFiles(byte[] data, ArchiveData ad) throws Exception {
        byte[] decomp = decompress(data);
        ArchiveFiles files = new ArchiveFiles();
        for (FileData fd : ad.getFiles()) files.addFile(new FSFile(fd.getId()));
        files.loadContents(decomp);
        return files;
    }

    private static byte[] decompress(byte[] data) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(data);
        int c = b.get() & 0xFF;
        int cl = b.getInt();
        if (c == 0) { byte[] o = new byte[cl]; b.get(o); return o; }
        int dl = b.getInt();
        byte[] cd = new byte[data.length - 9];
        System.arraycopy(data, 9, cd, 0, cd.length);
        if (c == 1) return BZip2.decompress(cd, cd.length);
        return GZip.decompress(cd, dl);
    }
}
