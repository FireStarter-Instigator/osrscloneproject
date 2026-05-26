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
 * Uses a custom index loader to handle newer OSRS cache formats that
 * the stock RuneLite IndexData.load() rejects due to "Unknown flags".
 * 
 * The fix: simply skip the extra flag bits instead of throwing.
 * 
 * Usage: java NpcModelFinder <cache-dir> <search-term>
 * Example: java NpcModelFinder /path/to/cache cow
 */
public class NpcModelFinder {

    public static void main(String[] args) throws Exception {
        File cacheDir = new File(args.length > 0 ? args[0] : "/home/ubuntu/Music/osrscloneproject/.archive/newest_cache/cache");
        String search = args.length > 1 ? args[1].toLowerCase() : null;

        System.out.println("=== NPC Model Finder (Patched Index Loader) ===");
        System.out.println("Cache: " + cacheDir.getAbsolutePath());
        System.out.println("Search: " + (search != null ? search : "ALL (first 200)"));
        System.out.println();

        // Load index 2 with our patched loader that tolerates extra flags
        byte[] indexRaw = decompress(Files.readAllBytes(new File(cacheDir, "255/2.dat").toPath()));
        PatchedIndex index2 = PatchedIndex.load(indexRaw);
        System.out.println("Index 2 loaded: " + index2.archives.length + " archives");

        // Find NPC archive (archive 9)
        PatchedIndex.PatchedArchive npcArch = null;
        for (PatchedIndex.PatchedArchive a : index2.archives) {
            if (a.id == 9) { npcArch = a; break; }
        }
        if (npcArch == null) {
            System.out.println("ERROR: NPC archive (9) not found in index");
            return;
        }
        System.out.println("NPC archive has " + npcArch.fileIds.length + " files");

        // Decompress archive 9
        byte[] decompressed = decompress(Files.readAllBytes(new File(cacheDir, "2/9.dat").toPath()));
        
        // Split archive into individual files using RuneLite's ArchiveFiles
        ArchiveFiles files = new ArchiveFiles();
        for (int fileId : npcArch.fileIds) {
            files.addFile(new FSFile(fileId));
        }
        files.loadContents(decompressed);
        System.out.println("Split into " + files.getFiles().size() + " NPC definition files\n");

        NpcLoader loader = new NpcLoader();
        int found = 0;
        int total = 0;

        for (FSFile file : files.getFiles()) {
            byte[] data = file.getContents();
            int fileId = file.getFileId();
            if (data == null || data.length == 0) continue;
            try {
                NpcDefinition def = loader.load(fileId, data);
                total++;
                if (def.name == null || def.name.equals("null") || def.name.isEmpty()) continue;

                if (search == null || def.name.toLowerCase().contains(search)) {
                    found++;
                    System.out.printf("NPC %5d | %-30s | Lvl %3d | Models: %s%n",
                        def.id, def.name, def.combatLevel,
                        def.models != null ? Arrays.toString(def.models) : "null");
                    if (def.configs != null) {
                        System.out.printf("           | Configs: %s | Varbit: %d | Varp: %d%n",
                            Arrays.toString(def.configs), def.varbitId, def.varpIndex);
                    }
                    if (def.standingAnimation > 0 || def.walkingAnimation > 0) {
                        System.out.printf("           | Stand: %d | Walk: %d | Run: %d%n",
                            def.standingAnimation, def.walkingAnimation, def.runAnimation);
                    }
                    if (def.recolorToFind != null) {
                        System.out.printf("           | RecolorFind: %s | RecolorRepl: %s%n",
                            Arrays.toString(def.recolorToFind), Arrays.toString(def.recolorToReplace));
                    }
                    if (def.actions != null) {
                        List<String> acts = new ArrayList<>();
                        for (String a : def.actions) if (a != null) acts.add(a);
                        if (!acts.isEmpty()) System.out.printf("           | Actions: %s%n", acts);
                    }
                    System.out.println();
                    if (search == null && found >= 200) {
                        System.out.println("... (showing first 200 only, use search filter)");
                        break;
                    }
                }
            } catch (Exception e) {
                // Skip
            }
        }
        System.out.println("=== Found " + found + " NPCs" + (search != null ? " matching '" + search + "'" : "") 
            + " (out of " + total + " total) ===");
    }



    /**
     * Patched index loader that tolerates newer cache flags.
     */
    static class PatchedIndex {
        PatchedArchive[] archives;

        static class PatchedArchive {
            int id;
            int nameHash;
            int crc;
            int revision;
            int[] fileIds;
        }

        static PatchedIndex load(byte[] data) {
            PatchedIndex idx = new PatchedIndex();
            ByteBuffer buf = ByteBuffer.wrap(data);
            int protocol = buf.get() & 0xFF;
            if (protocol < 5 || protocol > 7) throw new IllegalArgumentException("Unsupported protocol: " + protocol);
            
            int revision = 0;
            if (protocol >= 6) revision = buf.getInt();
            
            int flags = buf.get() & 0xFF;
            boolean named = (flags & 1) != 0;
            boolean hasWhirlpool = (flags & 2) != 0;
            boolean hasSizes = (flags & 4) != 0;
            // Tolerate any other flags

            int archiveCount;
            if (protocol >= 7) {
                archiveCount = readBigSmart(buf);
            } else {
                archiveCount = buf.getShort() & 0xFFFF;
            }

            int[] archiveIds = new int[archiveCount];
            int lastId = 0;
            for (int i = 0; i < archiveCount; i++) {
                if (protocol >= 7) {
                    lastId += readBigSmart(buf);
                } else {
                    lastId += buf.getShort() & 0xFFFF;
                }
                archiveIds[i] = lastId;
            }

            // Name hashes (if named)
            int[] nameHashes = new int[archiveCount];
            if (named) {
                for (int i = 0; i < archiveCount; i++) nameHashes[i] = buf.getInt();
            }

            // CRCs
            int[] crcs = new int[archiveCount];
            for (int i = 0; i < archiveCount; i++) crcs[i] = buf.getInt();

            // Whirlpool digests (64 bytes each, if flag bit 1 set)
            if (hasWhirlpool) {
                for (int i = 0; i < archiveCount; i++) {
                    byte[] digest = new byte[64];
                    buf.get(digest);
                }
            }

            // Sizes (if flag bit 2 set) - compressed + decompressed size
            if (hasSizes) {
                for (int i = 0; i < archiveCount; i++) {
                    buf.getInt(); // compressed size
                    buf.getInt(); // decompressed size
                }
            }

            // Revisions
            int[] revisions = new int[archiveCount];
            for (int i = 0; i < archiveCount; i++) revisions[i] = buf.getInt();

            // File counts per archive
            int[] fileCounts = new int[archiveCount];
            for (int i = 0; i < archiveCount; i++) {
                if (protocol >= 7) {
                    fileCounts[i] = readBigSmart(buf);
                } else {
                    fileCounts[i] = buf.getShort() & 0xFFFF;
                }
            }

            // File IDs per archive
            idx.archives = new PatchedArchive[archiveCount];
            for (int i = 0; i < archiveCount; i++) {
                PatchedArchive a = new PatchedArchive();
                a.id = archiveIds[i];
                a.nameHash = nameHashes[i];
                a.crc = crcs[i];
                a.revision = revisions[i];
                a.fileIds = new int[fileCounts[i]];
                lastId = 0;
                for (int j = 0; j < fileCounts[i]; j++) {
                    if (protocol >= 7) {
                        lastId += readBigSmart(buf);
                    } else {
                        lastId += buf.getShort() & 0xFFFF;
                    }
                    a.fileIds[j] = lastId;
                }
                idx.archives[i] = a;
            }
            return idx;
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
    }

    static byte[] decompress(byte[] data) throws IOException {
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
