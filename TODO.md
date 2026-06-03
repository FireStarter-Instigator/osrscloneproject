# OSRS Clone Project Roadmap

## 1. Animations & Interactions
- [ ] **Expand Animation Library:** Add Attack, Defend, and Interaction (gathering, using items) sequences.
- [ ] **Combat Logic Baseline:** Implement simple state transitions between Walk, Idle, and Combat.
- [ ] **Interaction Framework:** Basic point-and-click logic for interacting with static world objects.

## 2. Equipment & Customization
- [ ] **Equipment System:** Logic to swap kit models (head, torso, legs, feet) based on "items."
- [ ] **Clothing Changes:** Implement color palette swapping for kit models.
- [ ] **Weapon/Shield Anchors:** Add logic to attach weapon/shield meshes to the hand bones.

## 3. Visual Optimization & Polish
- [ ] **Eye Restoration:** Investigate missing eye geometry in certain kit models.
- [ ] **Shadow/Lighting Cleanup:** Refine Three.js lighting and material settings to fix "weird shadows."
- [ ] **Coordinate Precision:** Further audit of vertex skinning to prevent edge artifacts.

## 4. Architectural Visions (HD vs. SD)
- [ ] **Multi-Engine Postulation:**
    - **SD Version:** Strict OSRS-style rendering (vertex colors, low-poly, pixelated textures) for that authentic 2007 feel.
    - **HD Version:** Modern PBR materials, dynamic shadows, and potentially a different engine (or advanced Three.js) for cinematic/storytelling use cases.
- [ ] **Universe/Dimension Lore:** Explore storytelling through dimension-swapping mechanics (visual shifts between HD/SD).

## 5. Playability & Feel
- [ ] **Navigation Refinement:** Find the "perfect point" between WoW-style free movement and OSRS point-and-click simplicity.
- [ ] **Exploration Mode:** Implement a larger world-tiler or map loading system for a playable environment.
- [ ] **RL Applications:** Prepare the engine for reinforcement learning agents (standardized state/action space).
- [ ] **OSRS Multi-Level Height System:**
    - Practice leveling using separate coordinate height planes (e.g. plane 0 for Ground, plane 1 for Second Floor).
    - Implement clickable stairs actions ("Climb-up", "Climb-down") that play climbing animations and teleport/transition the player between planes.
    - Implement dynamic roof-hiding (making upper floor decks/ceilings and railings disappear when the player enters the ground floor of a building, so inside movements are visible from above).
