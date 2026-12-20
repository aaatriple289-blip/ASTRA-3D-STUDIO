# ASTRA 3D STUDIO

Android-first 3D creation studio. This repository starts with a functional V1 foundation: an interactive OpenGL ES viewport, primitive mesh creation, selection, transforms, material presets, project save/open, and GLB export.

## Current renderer
The V1 viewport uses OpenGL ES 2.0 directly so the first editor is genuinely interactive on Android devices. It is not yet a full Blender replacement and does not claim to include the planned sculpting, retopology, UV painting, character rigging, simulation, or production rendering systems.

## Build
GitHub Actions builds app/build/outputs/apk/debug/app-debug.apk on pushes to main and manual workflow dispatch. Successful builds are attached to a versioned GitHub Release.

Requirements: JDK 17, Android SDK Platform 35, Gradle 8.9.

Run: gradle assembleDebug

## V1 features
- Real-time 3D viewport with orbit and pinch zoom
- Cube, UV sphere, plane, and cylinder primitives
- Scene object list and active-object selection
- Move, rotate, and scale editing
- Material color presets
- Save/open native .astra JSON projects
- Export scene geometry as binary glTF (.glb)

## Asset-size policy
No empty files, random padding, duplicate assets, or fake datasets are included. The current source foundation is intentionally lightweight. The requested 300 MB+ download and 1 GB+ installed footprint are not yet achieved; they require a curated, licensed asset library that is actually usable in the editor. CI reports the real APK size rather than pretending this target has been met.

## License
Application source: Apache-2.0. Third-party components retain their own licenses.
