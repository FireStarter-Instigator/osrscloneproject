# OSRS Export: The Golden Standard Baseline

This document distills the "Skeletal Baseline" fixes required to export OSRS assets (Human, Dwarf, Goblin, etc.) from the cache to GLTF with perfect skinning and orientation.

## 1. Pivot Unification (Fixes Limb Tearing)
**Problem:** OSRS models are multi-part. Calculating pivots per sub-group causes limbs to rotate around multiple centers, tearing joints apart (especially shoulders).
**Solution:**
- Collect **ALL** vertices for a specific `Label` (e.g., Left Arm) across **ALL** kit pieces first.
- Calculate a **single centroid pivot** for that combined vertex list.
- Apply the rotation transform exactly **once per label** using that unified pivot.
- *Reference Code:* `animateDirect()` in `FrameExtractor.java`.

## 2. The Group 0 Nuke (Fixes Stretching Arrows/Spikes)
**Problem:** "Origin Spikes" occur when a face has vertices assigned to **Group 0 (Root Bone)** while other vertices are on moving legs. This causes the polygon to stretch from $(0,0,0)$ to the foot.
**Solution:**
- During the `mergeModels` or post-processing phase, scan every face.
- If a face uses **any** vertex assigned to `Group 0` AND meets any of these criteria, **collapse it** (set all indices to the first vertex):
    - Vertices are near floor level ($|Y| < 50$ OSRS units).
    - Face straddles the center line ($X_{min} < -2$ and $X_{max} > 2$).
    - Color is neutral grey (Color 61 / Saturation 0).
- *Reasoning:* Legitimate body parts like boots never straddle the exact center or pin to the origin.

## 3. Native Orientation (Fixes Backward Facing)
**Problem:** OSRS forward is natively **+Z**. Attempting to bake a $180^\circ$ rotation into the mesh leads to "nose-out" movement errors in Three.js.
**Solution:**
- Export raw coordinates as `(X, -Y, Z)`. Only flip the Y-axis to match engine conventions (Up is positive Y).
- **Three.js Adjustment:** When calculating movement rotation, use `Math.atan2(dir.x, dir.z) + Math.PI`. This aligns the character's native +Z "nose" with the click target.

## 4. Vertex Group Reconstruction
**Problem:** `model.packedVertexGroups` is often `null` in the cache, especially for non-human races, leading to static, unmoving models.
**Solution:**
- Always attempt to fallback to `model.getVertexGroups()`.
- This is a 2D array: `groups[groupId][vertexIndices]`.
- Iterate this array to manually reconstruct a per-vertex `packedGroups` array during export.

## 5. Model Merge Protocol
- Ensure `ModelLoader` is used to load every part of the kit (Head, Torso, Legs, Feet, etc.).
- The `mergeModels` function must preserve the `packedVertexGroups` index for every vertex to ensure the animation logic in the viewer can identify body parts by X/Y/Z and Group ID.

---
**Status:** These rules have been validated on the Human models in branch `development`. Porting these to `RaceAndNpcExporter.java` will fix the remaining race assets.
