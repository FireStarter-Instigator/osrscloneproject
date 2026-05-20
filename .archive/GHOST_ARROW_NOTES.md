# Ghost Arrow Investigation

## Observation
A grey/silver directional arrow appears embedded in the floor beneath the character models. During the "AI Skeletal" procedural animations, this arrow stretches and deforms because its vertices are being caught by the leg/foot rotation logic.

## Failed Attempts to Remove It

1. **Procedural Exclusion (JavaScript):**
   - *Attempt:* Wrote a rule in `osrs_3d.html` to skip animation logic for vertices where `y < 0.05` AND they spread wide horizontally (`|x| > 0.15` or `|z| > 0.15`). 
   - *Result:* Failed. The arrow still stretched. Later realized this logic actually caught the edge of the boot instead, pinning the foot to the floor.

2. **Java Exporter Removal (Model 215):**
   - *Hypothesis:* Model `215` in the OSRS cache is traditionally the direction arrow. 
   - *Attempt:* Commented out `loadModelWithGroups(parts, modelLoader, cacheDir, 215);` in `FrameExtractor.java` and re-compiled/re-exported all GLTFs. Added a cache-buster to the browser to ensure new models loaded.
   - *Result:* Failed. The arrow remained in the exported geometry. This implies the arrow is *not* Model 215 in this specific cache, or it is baked directly into the base player model or another equipped item.

3. **Surgical Vertex Destruction (JavaScript):**
   - *Attempt:* Added debug code to paint all vertices below `y=0.0` red. This successfully highlighted the soles of the feet *and* the arrow. We then wrote a script to collapse any vertex below `y=0.0` that extended wider than the boot footprint (`|x| > 0.07` or `|z| > 0.1`) to `(0,0,0)`.
   - *Result:* Failed. Unexpectedly, this deleted the feet but left the arrow completely intact.

## Conclusion & Next Steps
The arrow defies spatial logic in the raw vertex array. It is possible the arrow is a separate mesh within the GLTF that is not being traversed the way we expect, or its vertices are stored in a different coordinate space (e.g., heavily scaled or translated by a parent node).

We have reverted all arrow-removal attempts to keep the codebase clean. For future attempts, we should inspect the raw GLTF node structure to see if the arrow is an isolated sub-mesh that can simply be hidden via `mesh.visible = false`.