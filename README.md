# ASTRA 3D STUDIO

ASTRA is an Android-first 3D creation studio under active development. Internal builds are not final releases.

## Current development capabilities
- OpenGL ES 3D viewport with orbit and pinch zoom.
- Cube, smooth sphere, plane and cylinder primitives.
- Scene hierarchy, selection, object transforms and color presets.
- Editable custom mesh data with Inflate, Deflate, Smooth and Subdivide operations.
- Metallic and roughness material controls with lightweight viewport specular lighting.
- Native editable .astra projects storing scene, rig, clips, keyframes and custom mesh data.
- Procedural stylized humanoid base with a 17-joint rig.
- Idle, Walk and Run clips, timeline scrubbing, playback and manual bone keyframes.
- GLB import/export for triangle meshes, base PBR material values, ASTRA rigid bone attachments and bone rotation clips.

## Important limitations
The character is a stylized procedural blockout, not a photorealistic model. The first rig binds separate body-part meshes rigidly to individual bones; smooth multi-joint skin weights, weight painting and IK are not yet implemented. GLB import currently handles static geometry and ASTRA-compatible rigid bone attachments, not every skinning layout used by other 3D tools. Sculpt tools are basic mesh operations, not a full Blender sculpt brush system. UV editing, texture painting, full PBR maps, import/round-trip support, simulation and production rendering are still pending.

ASTRA is not yet equivalent to Blender. See docs/BLENDER_PARITY_ROADMAP.md for the feature-by-feature gap list and release acceptance gates.

## Build
GitHub Actions runs unit tests, creates an internal debug APK and stores it as a workflow artifact. Public Releases are deliberately disabled during development.

Requirements: JDK 17, Android SDK Platform 35 and Gradle 8.9.

## Asset size
The 300 MB+ download and 1 GB+ installed-size goals are not met. Future size must come from licensed, useful assets and real editor functionality. No padding, empty files or duplicate content will be used.
