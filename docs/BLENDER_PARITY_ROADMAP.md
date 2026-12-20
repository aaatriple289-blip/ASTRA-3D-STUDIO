# ASTRA 3D STUDIO — Blender capability roadmap

ASTRA is an Android-first 3D creation environment. The product goal is broad professional 3D capability with phone-first workflows and adaptive quality. This document does not claim that ASTRA is already feature-equivalent to desktop Blender.

## Product rules

- Touch-first workflows; no desktop-only input dependency.
- Quality tiers adapt viewport quality, mesh density, texture resolution and memory budgets to Android hardware.
- Native .astra projects retain editable mesh, rig, keyframe and material values.
- glTF 2.0 / GLB is the primary interchange format.
- No artificial file padding, duplicate assets, empty files or unlicensed content.
- Internal CI builds are development artifacts only. Public Releases stay disabled until the acceptance checklist passes.

## Capability comparison

| Blender capability | ASTRA implementation | Status |
|---|---|---|
| Scene objects and transforms | Scene list, primitive creation, transforms and selection | Implemented baseline |
| Undo / redo | Bounded immutable project snapshots with mesh-memory budget | Basic history implemented; command grouping and persistent history pending |
| Procedural character creation | Stylized human base with face, hair cap, brows, 17-bone rig and denser smooth body-part meshes | Prototype; not photorealistic |
| Skeleton / armature | 17-joint hierarchy with separate rest pose and editable pose rotations | Prototype |
| Basic animation | Idle, Walk, Run, timeline playback/scrub and manual bone keyframes | Prototype |
| Rigid bone attachment | Legacy single-joint mesh attachment | Supported for older project data |
| Smooth skin weights | GPU vertex skinning with up to four influences; current procedural character blends two adjacent bones per vertex | Prototype; first local Add/Subtract/Replace brush on pre-skinned meshes implemented; heatmap, smoothing, auto-weights and device validation pending |
| Sculpt mode | Local Inflate, Deflate, Smooth and Pinch brush dabs from viewport touch, plus mesh-wide operations and triangle subdivision | Basic brush prototype; symmetry, remesh and multiresolution pending |
| Sculpt on rigged characters | Brush hit is mapped from the posed surface back to bind-pose coordinates; sculpt edits preserve existing joint indices and weights | Prototype; deformation/brush alignment needs device validation |
| Edit mode | Vertex/edge/face counts, viewport ray picking, component transforms, triangular face extrude and inset | Prototype; loop/ring selection, edge bevel/loop cut, dissolve and arbitrary topology tools pending |
| UV mapping/editor | Planar, cylindrical and spherical projection, UV wireframe preview, basic UV translate/scale/rotate, GLB TEXCOORD_0 import/export | Prototype; manual seam editing, island unwrap/packing, pins and distortion metrics pending |
| Subdivision / modifiers | Non-destructive modifier stack and modifier evaluation | Not implemented |
| UV editor | UV unwrap, island selection, packing and pinning | Not implemented |
| Texture painting | Editable texture layers and brush painting | Not implemented |
| PBR materials | Metallic and roughness controls with GGX/Cook-Torrance direct-light shading, Fresnel and energy-conserving diffuse/specular split | Prototype; image-based lighting and texture maps pending |
| PBR texture maps | Base color, metallic, roughness, normal, AO and emission textures | Not implemented |
| Lighting / rendering | Real-time two-directional-light viewport shading with per-object normal matrix handling | Prototype; shadow maps, HDR environments and post-processing pending |
| Production renderer | HDR environments, shadow maps, post-processing and offline rendering | Not implemented |
| Rigging tools | IK/FK, constraints, weight-paint visualization, retargeting and bone envelopes | Not implemented; initial local weight editing is tracked in the skin-weights row |
| Animation tools | Basic clips and keyframes, rotation interpolation, root translation tracks, and timeline playback | Prototype; graph editor, NLA, constraints and retargeting pending |
| Physics / simulation | Rigid body, cloth, particles and fluids | Not implemented |
| Compositing | Node-based compositing graph | Not implemented |
| Interchange | GLB import/export for static meshes, weighted skin joints, bone rotation and translation clips | Prototype; arbitrary external inverse-bind transforms, matrix-only nodes and full interoperability tests pending |
| Asset library | Curated licensed models, materials, HDRIs, brushes and animation packs | Not implemented |
| Mobile performance | Cached geometry, on-demand viewport rendering, GLB input limits and subdivision vertex budgets | Initial optimization; device profiling on entry-level phones pending |

## Acceptance gates before public release

1. Modeling: edit real topology with vertex/edge/face tools, brush sculpting, undo/redo and crash-safe project recovery.
2. Character: continuous character surfaces, production-ready weight painting with heatmap/smoothing, IK, constraints and validated deformation poses across Android devices.
3. Animation: graph editing, keyframe interpolation, retargeting, root motion and reliable GLB round trips.
4. Materials: production PBR maps and texture authoring, tested on mobile renderer.
5. Interchange: export/import a character with skinning and animation, then validate in an independent glTF viewer.
6. Performance: profile entry-level Android devices for FPS, frame time, RAM, GPU memory, heat and battery usage. Provide low/balanced/high quality modes.
7. Reliability: automated unit tests, device smoke tests, file compatibility tests, checksums and release checks.
8. Content: only licensed, actually usable assets. The 300 MB+ download and 1 GB+ installed-size goals are not met until real asset packs justify those measured sizes.

Capabilities stay marked as prototype or not implemented until code, tests and a usable end-to-end workflow exist.
