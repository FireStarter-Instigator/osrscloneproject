import json
import base64
import struct
import os

def analyze():
    filepath = 'assets/races/hobgoblins/hobgoblin.gltf'
    if not os.path.exists(filepath):
        print(f"File {filepath} not found.")
        return
    with open(filepath, 'r') as f:
        data = json.load(f)
    
    # Decoders
    def get_data(accessor_idx):
        acc = data['accessors'][accessor_idx]
        count = acc['count']
        buffer_view_idx = acc['bufferView']
        bv = data['bufferViews'][buffer_view_idx]
        buffer_idx = bv['buffer']
        byte_offset = bv.get('byteOffset', 0)
        buffer_data = data['buffers'][buffer_idx]
        uri = buffer_data['uri']
        if uri.startswith('data:'):
            header, encoded = uri.split(',', 1)
            binary_data = base64.b64decode(encoded)
        else:
            dir_path = os.path.dirname(filepath)
            with open(os.path.join(dir_path, uri), 'rb') as bf:
                binary_data = bf.read()
        accessor_offset = acc.get('byteOffset', 0)
        start = byte_offset + accessor_offset
        elements = []
        for idx in range(count):
            offset = start + idx * 12
            x, y, z = struct.unpack_from('<fff', binary_data, offset)
            elements.append((x, y, z))
        return elements

    positions = get_data(0)
    colors = get_data(1)
    
    scaleFactor = 0.8345
    legWidthLimit = 0.28 * scaleFactor
    legHeightLimit = 0.8 * scaleFactor
    armMinHeight = 0.8 * scaleFactor
    armMaxHeight = 1.05 * scaleFactor
    
    classified = []
    
    for i in range(len(positions)):
        x, y, z = positions[i]
        r, g, b = colors[i]
        
        isLeg = y < legHeightLimit and abs(x) < legWidthLimit
        tLim = (0.13 + max(0.0, (y - armMinHeight) * 0.1)) * scaleFactor
        isArm = (not isLeg) and abs(x) >= tLim and y < armMaxHeight
        
        # Block 1 in HTML
        isSkin = abs(r - 0.439) < 0.05 and abs(g - 0.222) < 0.05 and abs(b - 0.029) < 0.05
        isSkinArm = (not isLeg) and isSkin and y >= 0.35 * scaleFactor and y < armMaxHeight
        # Wait, the code in HTML has:
        # if (currentRace === 'hobgoblin' && colors) { isArm = ... }
        isArm_after_block1 = (not isLeg) and isSkin and y >= 0.35 * scaleFactor and y < armMaxHeight
        
        # Weapon check
        isWeaponOrShield = abs(z) > 0.22 * scaleFactor
        isWood = abs(r - 0.178) < 0.05 and abs(g - 0.144) < 0.05 and abs(b - 0.041) < 0.05
        isMetal = (abs(r - 0.477) < 0.05 and abs(g - 0.477) < 0.05 and abs(b - 0.477) < 0.05) or \
                  (abs(r - 0.258) < 0.05 and abs(g - 0.258) < 0.05 and abs(b - 0.258) < 0.05)
        if isWood or isMetal:
            isWeaponOrShield = True
            
        isLeg_after_w = isLeg
        isArm_after_w = isArm_after_block1
        if isWeaponOrShield:
            isLeg_after_w = False
            isArm_after_w = True
            
        # Block 2 check (hobgoblin block 2)
        isLeg_final = isLeg_after_w
        isArm_final = isArm_after_w
        if y >= 0.35 * scaleFactor and y < 0.85 * scaleFactor and (isSkin or isWood or isMetal):
            isLeg_final = False
            isArm_final = True
            
        classification = "Torso/Head"
        if isLeg_final:
            classification = "Leg"
        elif isArm_final:
            classification = "Arm/Weapon"
            
        classified.append({
            'index': i,
            'pos': (x, y, z),
            'color': (r, g, b),
            'isSkin': isSkin,
            'isWood': isWood,
            'isMetal': isMetal,
            'isWeaponOrShield': isWeaponOrShield,
            'class': classification
        })

    legs = [c for c in classified if c['class'] == 'Leg']
    arms = [c for c in classified if c['class'] == 'Arm/Weapon']
    others = [c for c in classified if c['class'] == 'Torso/Head']
    
    print(f"SUMMARY:")
    print(f"Total vertices: {len(positions)}")
    print(f"Legs: {len(legs)}")
    print(f"Arms/Weapons: {len(arms)}")
    print(f"Torso/Head: {len(others)}")
    
    # Detail on Arms/Weapons with small abs(x)
    print("\n--- Arm/Weapon Vertices with abs(X) < 0.18 (Should likely be Torso!) ---")
    arms_center = [c for c in arms if abs(c['pos'][0]) < 0.18]
    arms_center_sorted = sorted(arms_center, key=lambda a: abs(a['pos'][0]))
    for a in arms_center_sorted:
        p = a['pos']
        c = a['color']
        typ = "Skin" if a['isSkin'] else ("Wood" if a['isWood'] else ("Metal" if a['isMetal'] else "Other"))
        print(f"Idx: {a['index']}: Pos: ({p[0]:.4f}, {p[1]:.4f}, {p[2]:.4f}), Col: ({c[0]:.3f}, {c[1]:.3f}, {c[2]:.3f}), Type: {typ}, abs(x): {abs(p[0]):.4f}, z: {p[2]:.4f}")

if __name__ == '__main__':
    analyze()
