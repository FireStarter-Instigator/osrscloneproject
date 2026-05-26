package osrs;

import net.runelite.cache.fs.*;
import net.runelite.cache.io.InputStream;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;

public class NpcOpcodeDebugger {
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
        
        // Let's decode Cow (2790) using net.runelite.cache.io.InputStream and our custom loop
        for (FSFile file : files.getFiles()) {
            if (file.getFileId() == 2790) {
                byte[] data = file.getContents();
                System.out.println("=== NPC 2790 Custom Decode ===");
                InputStream stream = new InputStream(data);
                
                while (true) {
                    int opcode = stream.readUnsignedByte();
                    if (opcode == 0) {
                        System.out.println("Opcode 0: End");
                        break;
                    }
                    
                    System.out.print("Opcode " + opcode + ": ");
                    if (opcode == 1) {
                        int count = stream.readUnsignedByte();
                        System.out.print("Models count " + count + " -> ");
                        for (int i = 0; i < count; i++) {
                            System.out.print(stream.readUnsignedShort() + " ");
                        }
                        System.out.println();
                    } else if (opcode == 2) {
                        System.out.println("Name: \"" + stream.readString() + "\"");
                    } else if (opcode == 12) {
                        System.out.println("Size: " + stream.readUnsignedByte());
                    } else if (opcode == 13) {
                        System.out.println("StandingAnim: " + stream.readUnsignedShort());
                    } else if (opcode == 14) {
                        System.out.println("WalkingAnim: " + stream.readUnsignedShort());
                    } else if (opcode == 15) {
                        System.out.println("RotateLeftAnim: " + stream.readUnsignedShort());
                    } else if (opcode == 16) {
                        System.out.println("RotateRightAnim: " + stream.readUnsignedShort());
                    } else if (opcode == 17) {
                        System.out.println("Walk/RotateAnims: " 
                            + stream.readUnsignedShort() + " " 
                            + stream.readUnsignedShort() + " " 
                            + stream.readUnsignedShort() + " " 
                            + stream.readUnsignedShort());
                    } else if (opcode == 18) {
                        System.out.println("Category: " + stream.readUnsignedShort());
                    } else if (opcode >= 30 && opcode < 35) {
                        System.out.println("Action " + (opcode - 30) + ": \"" + stream.readString() + "\"");
                    } else if (opcode == 40) {
                        int n = stream.readUnsignedByte();
                        System.out.print("Recolors count " + n + " -> ");
                        for (int i = 0; i < n; i++) {
                            System.out.print(stream.readUnsignedShort() + "=>" + stream.readUnsignedShort() + " ");
                        }
                        System.out.println();
                    } else if (opcode == 41) {
                        int n = stream.readUnsignedByte();
                        System.out.print("Retextures count " + n + " -> ");
                        for (int i = 0; i < n; i++) {
                            System.out.print(stream.readUnsignedShort() + "=>" + stream.readUnsignedShort() + " ");
                        }
                        System.out.println();
                    } else if (opcode == 60) {
                        int count = stream.readUnsignedByte();
                        System.out.print("HeadModels count " + count + " -> ");
                        for (int i = 0; i < count; i++) {
                            System.out.print(stream.readUnsignedShort() + " ");
                        }
                        System.out.println();
                    } else if (opcode == 61) {
                        int count = stream.readUnsignedByte();
                        System.out.print("Opcode 61 count " + count + " -> ");
                        for (int i = 0; i < count; i++) {
                            System.out.print("(" + stream.readUnsignedShort() + "," + stream.readUnsignedShort() + ") ");
                        }
                        System.out.println();
                    } else if (opcode == 62) {
                        int count = stream.readUnsignedByte();
                        System.out.print("Opcode 62 count " + count + " -> ");
                        for (int i = 0; i < count; i++) {
                            System.out.print("(" + stream.readUnsignedShort() + "," + stream.readUnsignedShort() + ") ");
                        }
                        System.out.println();
                    } else if (opcode == 74) {
                        System.out.println("Stat0: " + stream.readUnsignedShort());
                    } else if (opcode == 75) {
                        System.out.println("Stat1: " + stream.readUnsignedShort());
                    } else if (opcode == 76) {
                        System.out.println("Stat2: " + stream.readUnsignedShort());
                    } else if (opcode == 77) {
                        System.out.println("Stat3: " + stream.readUnsignedShort());
                    } else if (opcode == 78) {
                        System.out.println("Stat4: " + stream.readUnsignedShort());
                    } else if (opcode == 79) {
                        System.out.println("Stat5: " + stream.readUnsignedShort());
                    } else if (opcode == 93) {
                        System.out.println("MinimapVisible: false");
                    } else if (opcode == 95) {
                        System.out.println("CombatLevel: " + stream.readUnsignedShort());
                    } else if (opcode == 97) {
                        System.out.println("WidthScale: " + stream.readUnsignedShort());
                    } else if (opcode == 98) {
                        System.out.println("HeightScale: " + stream.readUnsignedShort());
                    } else if (opcode == 99) {
                        System.out.println("HasRenderPriority: true");
                    } else if (opcode == 100) {
                        System.out.println("Ambient: " + stream.readByte());
                    } else if (opcode == 101) {
                        System.out.println("Contrast: " + stream.readByte());
                    } else if (opcode == 102) {
                        // We will handle 102 as in bytecode
                        // For simplicity, we check rev210HeadIcons. Since we don't know it, let's look at standard:
                        // In standard, it does:
                        int count = stream.readUnsignedByte();
                        System.out.print("HeadIcons count " + count + " -> ");
                        for (int i = 0; i < count; i++) {
                            System.out.print(stream.readBigSmart2() + "=>" + stream.readUnsignedShortSmartMinusOne() + " ");
                        }
                        System.out.println();
                    } else if (opcode == 103) {
                        System.out.println("RotationSpeed: " + stream.readUnsignedShort());
                    } else if (opcode == 106 || opcode == 118) {
                        int varbit = stream.readUnsignedShort();
                        int varp = stream.readUnsignedShort();
                        int sentinel = (opcode == 118) ? stream.readUnsignedShort() : -1;
                        int n = stream.readUnsignedByte();
                        System.out.print("Configs (varbit=" + varbit + ", varp=" + varp + ", sentinel=" + sentinel + ") count " + n + " -> ");
                        for (int i = 0; i <= n; i++) {
                            System.out.print(stream.readUnsignedShort() + " ");
                        }
                        System.out.println();
                    } else if (opcode == 107) {
                        System.out.println("Interactable: false");
                    } else if (opcode == 109) {
                        System.out.println("RotationFlag: false");
                    } else if (opcode == 111) {
                        System.out.println("IsPet: true");
                    } else if (opcode == 114) {
                        System.out.println("RunSeq: " + stream.readUnsignedShort());
                    } else if (opcode == 115) {
                        System.out.println("Opcode 115: " + stream.readUnsignedShort() + " " + stream.readUnsignedShort() + " " + stream.readUnsignedShort() + " " + stream.readUnsignedShort());
                    } else if (opcode == 121) {
                        int n = stream.readUnsignedByte();
                        System.out.print("Opcode 121 count " + n + " -> ");
                        for (int i = 0; i < n; i++) {
                            System.out.printf("[%d,%d] ", stream.readUnsignedByte(), stream.readUnsignedByte());
                        }
                        System.out.println();
                    } else if (opcode == 122) {
                        System.out.println("FollowerPriority: " + stream.readUnsignedShort());
                    } else if (opcode == 123) {
                        System.out.println("Opcode 123: " + stream.readUnsignedShort());
                    } else if (opcode == 124) {
                        System.out.println("Height: " + stream.readUnsignedShort());
                    } else if (opcode == 249) {
                        int n = stream.readUnsignedByte();
                        System.out.println("Params count " + n + ":");
                        for (int i = 0; i < n; i++) {
                            boolean isStr = stream.readUnsignedByte() == 1;
                            int key = stream.read24BitInt();
                            if (isStr) {
                                System.out.println("  Key " + key + " = \"" + stream.readString() + "\"");
                            } else {
                                System.out.println("  Key " + key + " = " + stream.readInt());
                            }
                        }
                    } else {
                        System.out.println("UNKNOWN OPCODE " + opcode);
                        break;
                    }
                }
                break;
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
