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

    scaleFactor = 1.0
    legWidthLimit = 0.2 * scaleFactor
    legHeightLimit = 0.88 * scaleFactor
    armMinHeight = 0.8 * scaleFactor
    armMaxHeight = 1.4 * scaleFactor

    # Group original arm vertices by component index
    arm_by_comp = {}
    for i in range(len(positions)):
        x, y, z = positions[i]
        r, g, b = colors[i]
        
        isLeg = y < legHeightLimit and abs(x) < legWidthLimit
        tLim = (0.13 + max(0.0, (y - armMinHeight) * 0.1)) * scaleFactor
        isArm = (not isLeg) and abs(x) >= tLim and y < armMaxHeight
        isWeaponOrShield = abs(z) > 0.22 * scaleFactor
        if isWeaponOrShield:
            isLeg = False
            isArm = True
            
        isSleeve = abs(r - 0.236) < 0.05 and abs(g - 0.132) < 0.05 and abs(b - 0.107) < 0.05
        isSkin = (abs(r - 0.754) < 0.05 and abs(g - 0.710) < 0.05 and abs(b - 0.684) < 0.05) or \
                 (abs(r - 0.699) < 0.05 and abs(g - 0.646) < 0.05 and abs(b - 0.613) < 0.05)
        isShieldOrHilt = (abs(r - 0.156) < 0.05 and abs(g - 0.156) < 0.05 and abs(b - 0.156) < 0.05) or \
                         (abs(r - 0.188) < 0.05 and abs(g - 0.188) < 0.05 and abs(b - 0.188) < 0.05) or \
                         (abs(r - 0.219) < 0.05 and abs(g - 0.219) < 0.05 and abs(b - 0.219) < 0.05)
        isEnergy = (abs(r - 0.484) < 0.05 and abs(g - 0.766) < 0.05 and abs(b - 0.713) < 0.05) or \
                   (abs(r - 0.648) < 0.05 and abs(g - 0.789) < 0.05 and abs(b - 0.763) < 0.05) or \
                   (abs(r - 0.398) < 0.05 and abs(g - 0.727) < 0.05 and abs(b - 0.696) < 0.05) or \
                   (abs(r - 0.289) < 0.05) or (abs(r - 0.238) < 0.05)
        isLeather = (abs(r - 0.480) < 0.05 and abs(g - 0.310) < 0.05 and abs(b - 0.160) < 0.05) or \
                    (abs(r - 0.419) < 0.05 and abs(g - 0.248) < 0.05 and abs(b - 0.097) < 0.05)
        isElfColor = (isSleeve or isSkin or isShieldOrHilt or isEnergy or isLeather)
        
        # Original logic check
        if y >= 0.4 * scaleFactor and y < 0.9 * scaleFactor and abs(x) >= 0.15 * scaleFactor and isElfColor:
            isLeg = False
            isArm = True
            
        if isArm:
            # Find component
            comp_idx = -1
            for idx, comp in enumerate(components):
                if i in comp:
                    comp_idx = idx
                    break
            if comp_idx not in arm_by_comp:
                arm_by_comp[comp_idx] = []
            arm_by_comp[comp_idx].append((i, x, y, z, r, g, b))
            
    print("ARM VERTICES UNDER ORIGINAL LOGIC BY COMPONENT:")
    for comp_idx in sorted(arm_by_comp.keys()):
        vertices = arm_by_comp[comp_idx]
        print(f"\nComponent {comp_idx} (Size {len(components[comp_idx])}) - {len(vertices)} vertices classified as arm:")
        # Sort vertices by absolute X ascending
        vertices.sort(key=lambda item: abs(item[1]))
        for item in vertices[:10]: # Print top 10 closest to center
            idx, x, y, z, r, g, b = item
            print(f"  Idx {idx:3d} | Pos: ({x:6.4f}, {y:6.4f}, {z:6.4f}) | Col: ({r:.3f}, {g:.3f}, {b:.3f})")
        if len(vertices) > 10:
            print(f"  ... and {len(vertices)-10} more vertices")

if __name__ == '__main__':
    analyze()
