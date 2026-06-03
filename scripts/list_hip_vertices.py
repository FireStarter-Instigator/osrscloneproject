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

    mesh = data['meshes'][0]
    prim = mesh['primitives'][0]
    positions = get_data(prim['attributes']['POSITION'])
    colors = get_data(prim['attributes']['COLOR_0'])
    
    indices = []
    acc = data['accessors'][prim['indices']]
    count = acc['count']
    bv = data['bufferViews'][acc['bufferView']]
    start = bv.get('byteOffset', 0) + acc.get('byteOffset', 0)
    buffer_data = data['buffers'][bv['buffer']]
    if buffer_data['uri'].startswith('data:'):
        binary_data = base64.b64decode(buffer_data['uri'].split(',', 1)[1])
    else:
        with open(os.path.join(os.path.dirname(filepath), buffer_data['uri']), 'rb') as bf:
            binary_data = bf.read()
            
    comp_type = acc['componentType']
    if comp_type == 5123:
        for idx in range(count):
            indices.append(struct.unpack_from('<H', binary_data, start + idx * 2)[0])
    elif comp_type == 5125:
        for idx in range(count):
            indices.append(struct.unpack_from('<I', binary_data, start + idx * 4)[0])

    adj = {i: set() for i in range(len(positions))}
    for i in range(0, len(indices), 3):
        a, b, c = indices[i], indices[i+1], indices[i+2]
        adj[a].add(b)
        adj[a].add(c)
        adj[b].add(a)
        adj[b].add(c)
        adj[c].add(a)
        adj[c].add(b)
        
    visited = set()
    components = []
    for i in range(len(positions)):
        if i not in visited:
            comp = set()
            queue = [i]
            visited.add(i)
            while queue:
                curr = queue.pop(0)
                comp.add(curr)
                for neighbor in adj[curr]:
                    if neighbor not in visited:
                        visited.add(neighbor)
                        queue.append(neighbor)
            components.append(comp)
    components.sort(key=len, reverse=True)
    comp0 = components[0]

    print("HIP/WAIST/CROTCH VERTICES IN COMPONENT 0:")
    # Filter by Y range around the hips (0.45 to 0.88)
    for idx in sorted(list(comp0)):
        x, y, z = positions[idx]
        r, g, b = colors[idx]
        if 0.45 <= y <= 0.88:
            # Let's print all of them in this Y band. Z > 0 is forward-facing, Z < 0 is backward-facing.
            facing = "Forward" if z >= 0 else "Backward"
            print(f"Index: {idx:3d} | X: {x:6.4f} | Y: {y:6.4f} | Z: {z:6.4f} | Col: ({r:.3f},{g:.3f},{b:.3f}) | {facing}")

if __name__ == '__main__':
    analyze()
