# OSRS Jukebox Animation Handover (Help 2)

## 🎯 The Current Problem
We have successfully implemented an "Animation Jukebox" that batch-exports several OSRS animations (Idle, Walk, Run, Attack, Dance, etc.) and allows swapping them dynamically in Three.js.

The previous AI correctly identified an **Opcode Misalignment** (OSRS uses 0=Pivot, 1=Translate, 2=Rotate, 3=Scale), which fixed the "Singularity/Shrinking Torso" bug. 

However, the animations are still **"VERY GLITCHY"**.
- Max displacement has dropped significantly.
- Limbs are not swinging properly; they seem to twitch or distort.
- The rotation math in `animateDirect()` is suspect.

## 🛠️ Technical Context
- **Cache:** OSRS 2013-02-22 (OpenRS2 ID 241).
- **Code:** Java (`FrameExtractor.java`) reads `FrameDefinitions` and outputs `GLTF` morph targets.
- **Pivot Logic:** OSRS explicitly provides joint pivots via `Type 0` opcodes. Our code extracts these and uses them for the subsequent Rotate/Scale operations.

## 🔍 Investigation Targets for the next AI
1. **The Rotation Math (`animateDirect`):**
   - Currently, we subtract the `pivotX/Y/Z`, apply standard Euler rotations (Pitch, Yaw, Roll via 2048-unit SIN/COS tables), and add the pivot back. 
   - Is OSRS rotation supposed to be hierarchical? We are currently applying all vertex transforms globally.
   - Are the angles right? Does OSRS require a bit-shift or negation on the Pitch/Yaw/Roll values before rotation?
2. **Cumulative vs Base Vertices:**
   - We are currently rotating the `baseVX/Y/Z` around the pivot, then applying that delta to the cumulative `wx/wy/wz` array. Is this mathematically sound for OSRS rigid-skinning?
3. **Missing Opcodes:**
   - Are we missing a step? Does OSRS require interpolating between frames, or are these absolute morph targets per keyframe?

## 📂 Files in this Archive
- `FrameExtractor.java`: The core extraction and animation logic.
- `osrs_3d.html`: The Three.js viewer with the Jukebox UI.
- `player_walk.gltf` (or similar `anim_819.gltf`): The glitchy GLTF output for binary inspection.

## 🚀 Prompt for Claude / GPT
"I have a screen recording of an OSRS character using multiple animations (Walk, Run, Dance, etc.) via an Animation Jukebox. The previous 'shrinking torso' bug is fixed, but the animations are still very glitchy and twitchy. 

Please analyze the **`animateDirect`** method and the `Type 0/1/2/3` loop in the attached **`FrameExtractor.java`**. 
1. Fix the Rotation Math: Are the OSRS Pitch/Yaw/Roll values being applied correctly? 
2. Fix the Pivot Math: Is the way we apply the `Type 0` pivot to the `baseVX/Y/Z` coordinates accurate to the OSRS engine?
3. Look at how we accumulate transformations onto `wx, wy, wz`. Is this causing the distortion?

I've attached the Java source, the viewer, and an example output GLTF."