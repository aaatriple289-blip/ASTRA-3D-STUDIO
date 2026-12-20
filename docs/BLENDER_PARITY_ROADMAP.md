# ASTRA 3D STUDIO — Blender capability roadmap

ASTRA is being built as an Android-first 3D creation environment. The goal is comparable breadth for mobile workflows, not a claim that the current build is already feature-equivalent to desktop Blender.

## Product rules

- Phone-first touch workflows; no desktop-only control dependency.
- Adaptive viewport quality and geometry budgets for low-memory Android devices.
- Native project format keeps editable scene data.
- glTF 2.0/GLB is the primary interchange path.
- No artificial size padding, duplicate assets, empty files, or unlicensed content.
- Internal CI artifacts are for development only. Public Releases stay disabled until a release candidate passes the full acceptance checklist.

## Capability comparison

| Blender capability | ASTRA implementation | Status |
|---|---|---|
| Scene objects and transforms | Primitive scene graph, selection, transforms | Implemented baseline |
| Procedural base character | 17-joint hierarchy, separate body segments | Development milestone |
| Basic skeletal posing | Local bone rotation controls and hierarchical transforms | Development milestone |
| Basic animation | Idle/Walk/Run clips, timeline scrubbing, playback, user keyframes | Development milestone |
| Smooth skin weights | Multi-joint vertex weights and deformation across joints | Not implemented |
| Sculpt mode | Surface brush, symmetry, remesh, multiresolution | Not implemented |
| Edit mode | Vertex/edge/face selection and topology editing | Not implemented |
| Subdivision / modifiers | Non-destructive modifier stack | Not implemented |
| UV editor | UV unwrap, islands, packing, pinning | Not implemented |
| Texture painting | PBR texture layers and paint tools | Not implemented |
| PBR materials | Base color, metallic, roughness, normal and AO maps | Not implemented |
| Lighting and rendering | HDR environment, shadows, post-processing, offline render | Not implemented |
| Rigging tools | IK/FK, constraints, weight paint, retargeting | Not implemented |
| Animation tools | Dope sheet, graph editor, NLA, root motion | Basic timeline only |
| Physics / simulation | Rigid body, cloth, particles, fluids | Not implemented |
| Compositing | Node-based render compositing | Not implemented |
| Import / export | Static and skeletal GLB pipeline; other formats planned | In progress |
| Asset library | Curated, licensed, downloadable mobile asset packs | Not implemented |

## Acceptance gates before public release

1. Modeling: create, edit and save an actual mesh; undo/redo and crash-safe project recovery.
2. Character: skeleton hierarchy, smooth skinning, weight editing, IK, and validated deformation poses.
3. Animation: edit keyframes, interpolate curves, play/scrub, retarget, export and re-import animation.
4. Materials: editable PBR properties and texture maps with memory-aware texture streaming.
5. Interchange: round-trip test GLB models, skinning, materials and animation in an independent glTF viewer.
6. Mobile performance: profile on entry-level Android hardware, monitor frame time/RAM/thermal state, and provide quality tiers.
7. Reliability: automated unit tests, device smoke tests, file compatibility tests, and verified release checksums.

This roadmap intentionally marks missing capabilities as not implemented. New features are moved to implemented only after code, tests and a usable workflow exist.
