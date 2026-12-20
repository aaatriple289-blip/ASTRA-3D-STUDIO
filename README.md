# ASTRA 3D STUDIO

ASTRA is an Android-first 3D creation studio under active development.

## Current internal milestone
- OpenGL ES real-time viewport with orbit and zoom.
- Cube, sphere, plane and cylinder primitives.
- Scene list, object transforms and material color presets.
- Native editable .astra project save/open.
- Procedural humanoid base made from separate smooth mesh parts.
- 17-joint hierarchical rig with bone posing.
- Idle, Walk and Run clips, playback, timeline scrubbing and manual bone keyframes.
- GLB export is being extended for skinning and animation; verify each export in an independent glTF viewer before production use.

## Build
GitHub Actions runs unit tests and creates an internal debug APK artifact. Development builds are not published as public Releases.

Requirements: JDK 17, Android SDK Platform 35, Gradle 8.9.

## Important limitations
This is not yet equivalent to Blender. The current human is a procedural blockout, not a photorealistic character. The rig attaches separate body parts rigidly to bones; smooth multi-bone skin weights, IK, weight painting, sculpting, vertex/edge/face editing, UV tools, texture painting, full PBR maps, and simulation are still on the roadmap.

The 300 MB+ download and 1 GB+ installed-size goals are not met. Future size must come from licensed, useful assets and real engine capabilities, never padding or duplicate data.

See docs/BLENDER_PARITY_ROADMAP.md for the feature-by-feature implementation and acceptance gates.
