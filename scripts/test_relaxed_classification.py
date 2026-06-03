import json
import base64
import struct
import os

def analyze():
    filepath = 'assets/races/hobgoblins/hobgoblin.gltf'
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
        
        # New proposed logic
        isSkin = abs(r - 0.439) < 0.05 and abs(g - 0.222) < 0.05 and abs(b - 0.029) < 0.05
        isWood = abs(r - 0.178) < 0.02 and abs(g - 0.144) < 0.02 and abs(b - 0.041) < 0.02
        isMetal = abs(r - 0.258) < 0.02 and abs(g - 0.258) < 0.02 and abs(b - 0.258) < 0.02
        
        # Weapon check: wood or metal spear
        isWeaponOrShield = False
        if isWood or isMetal:
            isWeaponOrShield = True
            
        # Relaxed arm skin check: abs(x) >= 0.16 * scaleFactor and y >= 0.2 * scaleFactor
        isArmSkin = isSkin and abs(x) >= 0.16 * scaleFactor and y >= 0.2 * scaleFactor and y < armMaxHeight
        
        isArm = isWeaponOrShield or isArmSkin
        if isArm:
            isLeg = False
            
        classification = "Torso/Head"
        if isLeg:
            classification = "Leg"
        elif isArm:
            classification = "Arm/Weapon"
            
        classified.append({
            'index': i,
            'pos': (x, y, z),
            'color': (r, g, b),
            'class': classification
        })

    legs = [c for c in classified if c['class'] == 'Leg']
    arms = [c for c in classified if c['class'] == 'Arm/Weapon']
    others = [c for c in classified if c['class'] == 'Torso/Head']
    
    print(f"RELAXED BOUNDARIES CLASSIFICATION SUMMARY:")
    print(f"Total vertices: {len(positions)}")
    print(f"Legs: {len(legs)}")
    print(f"Arms/Weapons: {len(arms)}")
    print(f"Torso/Head: {len(others)}")
    
    # Let's see what new vertices were added to Arms/Weapons (compared to our previous 67 count)
    print("\n--- Arms/Weapons Vertices list: ---")
    for a in sorted(arms, key=lambda x: x['index']):
        p = a['pos']
        c = a['color']
        print(f"Idx {a['index']:3d}: Pos ({p[0]:.4f}, {p[1]:.4f}, {p[2]:.4f}) | Col ({c[0]:.3f}, {c[1]:.3f}, {c[2]:.3f})")

if __name__ == '__main__':
    analyze()
