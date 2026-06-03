import json
import base64
import struct
import os

def analyze():
    filepath = 'assets/races/elfs/elf.gltf'
    with open(filepath, 'r') as f:
        data = json.load(f)
    
    def get_data(accessor_idx):
        acc = data['accessors'][accessor_idx]
        count = acc['count']
        bv = data['bufferViews'][acc['bufferView']]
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
    
    # We want to look at the Left side (x > 0) near the chest (y = 0.7 to 0.9)
    # let's print all vertices in this box: x in [0.10, 0.25], y in [0.70, 0.90]
    print("Vertices in Left Chest/Arm region (x in [0.10, 0.25], y in [0.70, 0.90]):")
    matching = []
    for i in range(len(positions)):
        x, y, z = positions[i]
        r, g, b = colors[i]
        if 0.10 <= x <= 0.25 and 0.70 <= y <= 0.90:
            matching.append((i, x, y, z, r, g, b))
            
    # Sort by Y descending
    matching.sort(key=lambda item: item[2], reverse=True)
    for item in matching:
        idx, x, y, z, r, g, b = item
        print(f"  Idx: {idx:3d} | Pos: ({x:6.4f}, {y:6.4f}, {z:6.4f}) | Col: ({r:.3f}, {g:.3f}, {b:.3f})")

if __name__ == '__main__':
    analyze()
