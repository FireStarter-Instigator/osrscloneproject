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
    
    print("WOOD COLORED VERTICES (R ~ 0.178, G ~ 0.144, B ~ 0.041):")
    for i, (p, c) in enumerate(zip(positions, colors)):
        r, g, b = c
        isWood = abs(r - 0.178) < 0.05 and abs(g - 0.144) < 0.05 and abs(b - 0.041) < 0.05
        if isWood:
            print(f"Idx {i:3d}: Pos ({p[0]:.4f}, {p[1]:.4f}, {p[2]:.4f}) | Col ({r:.3f}, {g:.3f}, {b:.3f})")
            
    print("\nMETAL COLORED VERTICES (R ~ 0.477/0.258, G ~ 0.477/0.258, B ~ 0.477/0.258):")
    for i, (p, c) in enumerate(zip(positions, colors)):
        r, g, b = c
        isMetal = (abs(r - 0.477) < 0.05 and abs(g - 0.477) < 0.05 and abs(b - 0.477) < 0.05) or \
                  (abs(r - 0.258) < 0.05 and abs(g - 0.258) < 0.05 and abs(b - 0.258) < 0.05)
        if isMetal:
            print(f"Idx {i:3d}: Pos ({p[0]:.4f}, {p[1]:.4f}, {p[2]:.4f}) | Col ({r:.3f}, {g:.3f}, {b:.3f})")

if __name__ == '__main__':
    analyze()
