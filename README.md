# ASTRA 3D STUDIO

ASTRA is an Android-first 3D creation studio under active development. Internal builds are not final releases.

## Current development capabilities
- OpenGL ES 3D viewport with orbit and pinch zoom.
- Cube, smooth sphere, plane and cylinder primitives.
- Scene hierarchy, selection, object transforms and color presets.
- Editable custom mesh data with Inflate, Deflate, Smooth and Subdivide operations.
- Prototype local Sculpt Mode brush with Inflate, Deflate, Smooth and Pinch, radius and strength controls, direct viewport touch/drag on unrigged meshes.
- Prototype Edit Mode with vertex/edge/face component counts, direct viewport ray-picking, component transforms, triangle-face extrude and inset.
- Metallic and roughness material controls with lightweight viewport specular lighting.
- Native editable .astra projects storing scene, rig, clips, keyframes, custom mesh data and UV coordinates.
- Bounded Undo/Redo snapshots with a geometry-memory budget.
- Procedural stylized humanoid base with a 17-joint rig and separate rest/pose rotations.
- GPU vertex skinning with up to four influences; the generated base character blends two adjacent bones per vertex.
- Prototype viewport Weight Paint brush with Add, Subtract and Replace operations, four-influence limit and per-vertex normalization on meshes that already contain skin data.
- Idle, Walk and Run clips, timeline scrubbing, playback and manual bone keyframes.
- UV editor with planar/cylindrical/spherical projection, wireframe preview and basic coordinate transforms.
- GLB import/export for triangle meshes, UV TEXCOORD_0 data, base PBR values, ASTRA-style weighted joints and bone rotation clips.
- Basic UV editor with planar/cylindrical/spherical projection, UV wireframe preview and coordinate transforms.

## Important limitations
The character is a stylized procedural blockout, not a photorealistic model. Edit Mode supports direct viewport ray-picking and transforms the linked mesh vertices for a selected component; edge loops and topology create/delete tools are still pending. Its generated base character uses GPU smooth vertex skinning with two adjacent bone influences per vertex, and now includes an initial local Weight Paint brush (Add/Subtract/Replace) for meshes that already have skin data; the brush has no color heatmap yet. IK, constraints, automatic rigging for arbitrary imported meshes and production weight-editing workflows remain unimplemented. GLB import is intended for ASTRA-style skin coordinates and simple GLB assets; arbitrary inverse-bind transforms and all external skinning layouts are not yet supported. Sculpt Mode now has a basic localized viewport brush for unrigged meshes; symmetry, remesh, multiresolution and skin-aware sculpting remain unimplemented. UV seam editing, island unwrap/packing, texture painting, full PBR maps, broad external GLB round-trip coverage, simulation and production rendering are still pending.

ASTRA is not yet equivalent to Blender. See docs/BLENDER_PARITY_ROADMAP.md for the feature-by-feature gap list and release acceptance gates.

## Build
GitHub Actions runs unit tests, creates an internal debug APK and stores it as a workflow artifact. Public Releases are deliberately disabled during development.

Requirements: JDK 17, Android SDK Platform 35 and Gradle 8.9.

## Asset size
The 300 MB+ download and 1 GB+ installed-size goals are not met. Future size must come from licensed, useful assets and real editor functionality. No padding, empty files or duplicate content will be used.
