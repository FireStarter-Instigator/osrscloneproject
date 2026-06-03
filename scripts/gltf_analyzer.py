import json
import base64
import struct
import os

def analyze(filepath):
    if not os.path.exists(filepath):
        print(f"File {filepath} not found.")
        return
    with open(filepath, 'r') as f:
        data = json.load(f)
    
    # Find the position accessor referenced by meshes
    position_accessor_idx = None
    for mesh in data.get('meshes', []):
        for prim in mesh.get('primitives', []):
            pos_idx = prim.get('attributes', {}).get('POSITION')
            if pos_idx is not None:
                position_accessor_idx = pos_idx
                break
        if position_accessor_idx is not None:
            break
            
    if position_accessor_idx is None:
        print("No POSITION accessor found.")
        return
        
    acc = data['accessors'][position_accessor_idx]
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
            
    positions = []
    accessor_offset = acc.get('byteOffset', 0)
    start = byte_offset + accessor_offset
    for idx in range(count):
        offset = start + idx * 12
        x, y, z = struct.unpack_from('<fff', binary_data, offset)
        positions.append((x, y, z))
        
    print(f"\n==================================================")
    print(f"Analysis for: {filepath}")
    print(f"Vertex Count: {count}")
    ys = [p[1] for p in positions]
    xs = [p[0] for p in positions]
    zs = [p[2] for p in positions]
    print(f"X range: {min(xs):.4f} to {max(xs):.4f}")
    print(f"Y range: {min(ys):.4f} to {max(ys):.4f}")
    print(f"Z range: {min(zs):.4f} to {max(zs):.4f}")
    
    print("Height distribution:")
    ys_sorted = sorted(ys)
    for pct in [0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100]:
        idx = min(count - 1, int(count * pct / 100))
        print(f"  {pct}%: {ys_sorted[idx]:.4f}")

    # Let's inspect vertices with their coordinates to find weapons or stretched parts.
    # For instance, print some vertices at the extremes
    print("Vertices at min/max X:")
    sorted_by_x = sorted(positions, key=lambda p: p[0])
    print(f"  Min X: {sorted_by_x[0]} and next: {sorted_by_x[1]} ... {sorted_by_x[5]}")
    print(f"  Max X: {sorted_by_x[-1]} and previous: {sorted_by_x[-2]} ... {sorted_by_x[-6]}")
    
    # Also print vertices at max Z / min Z
    print("Vertices at min/max Z:")
    sorted_by_z = sorted(positions, key=lambda p: p[2])
    print(f"  Min Z: {sorted_by_z[0]} ... {sorted_by_z[5]}")
    print(f"  Max Z: {sorted_by_z[-1]} ... {sorted_by_z[-5]}")

races = {
    'human': 'assets/races/humans/anim_819.gltf',
    'dwarf': 'assets/races/dwarfs/dwarf.gltf',
    'elf':   'assets/races/elfs/elf.gltf',
    'goblin':'assets/races/goblins/goblin.gltf',
    'giant': 'assets/races/giants/giant.gltf',
    'hobgoblin': 'assets/races/hobgoblins/hobgoblin.gltf'
}

for name, path in races.items():
    analyze(path)
