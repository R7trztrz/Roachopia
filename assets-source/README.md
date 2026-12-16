# Roach artwork

The common set uses the V2 artwork and V5.1 animation geometry. Keep the full
512 × 512 viewBox on every SVG. Do not trim transparent margins.

## Rig version 1

The runtime manifest lives in
`roachopia-desktop/src/main/resources/assets/roaches/common/rig.json`.
All points are absolute [x, y] pairs in design units, measured from the upper
left, with positive Y downward. Angles increase clockwise from the right.
Subtract the estimated forwardAngle from the desired heading. Scale by
defaultSize / designSize around origin. The default size is in logical pixels.

- Use the same pose for the outline pass and the subsequent color pass.
  Add extraStrokeWidth to the full stroke width, with round caps and joins.
- Paint legs, body, membranes (far then near), covers (far then near),
  antennae, head, eyes and mouth in that order. Faces have no outline pass.
- Hide membranes at rest. Each side has a separate transform around the
  shared wing pivot and reuses the same membrane artwork.
- Rotate antennae and expressions with the head. Scale the startled eyes
  around eyesPivot. One control point means quadratic, two mean cubic.
- Draw legs through root, joint and tip. Phase groups 0 and 1 alternate
  half a gait cycle apart.

## Texture mapping

PNG paths are relative to the manifest. Each color texture maps to the
same relative SVG under `roaches/common/`. The planned 256 × 256 exports
include separate `-outline.png` variants only where requested by the rig.
The two SVGs under `paths/` are editable references for procedural strokes.
Keep their coordinates in sync with the rig. They do not produce PNGs.

