import json
import base64
import struct
import os

def analyze():
    filepath = 'assets/races/hobgoblins/hobgoblin.gltf'
    with open(filepath, 'r') as f:
        data = json.load(f)
    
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
    
    print("RIGHT-SIDE SKIN VERTICES NOT CLASSIFIED AS ARMS/WEAPONS:")
    for i, (p, c) in enumerate(zip(positions, colors)):
        x, y, z = p
        r, g, b = c
        isSkin = abs(r - 0.439) < 0.05 and abs(g - 0.222) < 0.05 and abs(b - 0.029) < 0.05
        if isSkin and x > 0:
            # Check if classified as arm in our new logic
            isWood = abs(r - 0.178) < 0.02 and abs(g - 0.144) < 0.02 and abs(b - 0.041) < 0.02
            isMetal = abs(r - 0.258) < 0.02 and abs(g - 0.258) < 0.02 and abs(b - 0.258) < 0.02
            isWeaponOrShield = isWood or isMetal
            isArmSkin = isSkin and abs(x) >= 0.22 * scaleFactor and y >= 0.35 * scaleFactor and y < armMaxHeight
            isArm = isWeaponOrShield or isArmSkin
            
            if not isArm:
                print(f"Idx {i:3d}: Pos ({x:.4f}, {y:.4f}, {z:.4f}) | abs(x): {abs(x):.4f}")

if __name__ == '__main__':
    analyze()
